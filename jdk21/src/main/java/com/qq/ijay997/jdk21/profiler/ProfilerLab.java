package com.qq.ijay997.jdk21.profiler;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;
import java.util.regex.Pattern;

/**
 * Profiler 观察样本：用 IDEA 内置的三个分析器观察同一段程序的不同侧面。
 *
 * <h2>怎么运行</h2>
 * 在 IDEA 里对 {@link #main(String[])} 右键，选截图里的任意一项：
 * <ul>
 *   <li>使用 'IntelliJ Profiler' 分析 —— CPU + 内存分配 + 墙钟，最全面</li>
 *   <li>使用 'Async Profiler' 分析 —— 火焰图最漂亮，开销最低</li>
 *   <li>使用 'Java Flight Recorder' 分析 —— 记录到 .jfr，可离线反复分析</li>
 * </ul>
 * 命令行运行：<pre>
 * java -cp target/classes com.qq.ijay997.jdk21.profiler.ProfilerLab cpu 20
 * </pre>
 * 第一个参数是场景，第二个是持续秒数（默认 20 秒）。场景：cpu / alloc / lock / io / mixed。
 *
 * <h2>各场景该看什么</h2>
 * <table border="1">
 *   <tr><th>场景</th><th>推荐分析器</th><th>预期现象</th></tr>
 *   <tr><td>cpu</td><td>CPU 采样</td>
 *       <td>火焰图顶部被 fibRecursive / slowStringConcat / regexCompiledEachRound 占满；
 *           展开可看到 String.concat、Pattern.compile 的内部帧</td></tr>
 *   <tr><td>alloc</td><td>IntelliJ Profiler 的「内存分配」</td>
 *       <td>allocChurn 分配速率极高；建议在 VM options 加 -Xmx96m，能同时看到 GC 压力</td></tr>
 *   <tr><td>lock</td><td>墙钟模式 / Async Profiler 的 lock 事件</td>
 *       <td>8 个线程大量时间处于 BLOCKED，synchronized 临界区是瓶颈；
 *           同场景的 LongAdder 版本吞吐显著更高</td></tr>
 *   <tr><td>io</td><td>墙钟模式（wall clock）</td>
 *       <td>CPU 采样几乎空转，墙钟采样显示阻塞全在 sleepRemoteCall / FileChannel</td></tr>
 * </table>
 *
 * <p>注意：一定要用 <b>Run</b>（或上面三个 Profiler 菜单）启动，不要用 <b>Debug</b>。
 * Debug 会注入 {@code -agentlib:jdwp=...suspend=y}，外部采样器附加不上。
 */
public final class ProfilerLab {

    /** 递归斐波那契，纯 CPU 热点，调用栈深，火焰图很容易定位。 */
    private static long fibRecursive(int n) {
        if (n <= 1) {
            return n;
        }
        return fibRecursive(n - 1) + fibRecursive(n - 2);
    }

    /** 循环里用 += 拼接字符串：每轮都新建 StringBuilder + 新 String，CPU 与分配双热点。 */
    private static int slowStringConcat(int rounds) {
        String s = "";
        for (int i = 0; i < rounds; i++) {
            s += i;
        }
        return s.length();
    }

    /** 每轮都重新编译正则：Pattern.compile 是典型的热点方法。 */
    private static int regexCompiledEachRound(int rounds) {
        int hits = 0;
        for (int i = 0; i < rounds; i++) {
            Pattern p = Pattern.compile("[a-z0-9]+@[a-z0-9]+\\.[a-z]+");
            if (p.matcher("user" + i + "@example.com").matches()) {
                hits++;
            }
        }
        return hits;
    }

    // ---------------------------------------------------------------- 场景 1：CPU

    private static void runCpu(long deadlineNs) {
        long checksum = 0;
        long rounds = 0;
        while (System.nanoTime() < deadlineNs) {
            checksum += fibRecursive(24);
            checksum += slowStringConcat(600);
            checksum += regexCompiledEachRound(300);
            rounds++;
        }
        System.out.println("  轮数=" + rounds + " 校验和=" + checksum);
    }

    // ------------------------------------------------------------ 场景 2：内存分配

    private static void runAlloc(long deadlineNs) {
        long created = 0;
        while (System.nanoTime() < deadlineNs) {
            // 大量短命小对象：重点看分配速率，而不是存活对象
            for (int i = 0; i < 2_000; i++) {
                new Row(i, "row-" + i, i % 7);
            }
            // 少量较大的数组，让分配曲线更容易出现台阶
            byte[] chunk = new byte[16 * 1024];
            chunk[0] = (byte) created;
            created += 2_000;
        }
        System.out.println("  累计分配对象≈" + created + "（建议 -Xmx96m 观察 GC）");
    }

    // -------------------------------------------------------------- 场景 3：锁竞争

    private static void runLock(long deadlineNs) throws InterruptedException {
        long budgetNs = Math.max(deadlineNs - System.nanoTime(), 0);

        System.out.println("  -- synchronized 版本 --");
        long syncOps = runContendedCounter(System.nanoTime() + budgetNs / 2, false);
        System.out.println("  synchronized 自增次数=" + syncOps);

        System.out.println("  -- LongAdder 版本（对照组）--");
        long adderOps = runContendedCounter(deadlineNs, true);
        System.out.println("  LongAdder 自增次数=" + adderOps);
        System.out.printf("  LongAdder / synchronized = %.2fx%n", (double) adderOps / Math.max(syncOps, 1));
    }

    private static long runContendedCounter(long deadlineNs, boolean useAdder) throws InterruptedException {
        int threadCount = Math.max(4, Runtime.getRuntime().availableProcessors());
        Object lock = new Object();
        long[] counter = {0};
        LongAdder adder = new LongAdder();
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threadCount);

        Thread[] workers = new Thread[threadCount];
        for (int i = 0; i < threadCount; i++) {
            final int id = i;
            workers[i] = new Thread(() -> {
                try {
                    startGate.await();
                    while (System.nanoTime() < deadlineNs) {
                        if (useAdder) {
                            adder.add(1);
                        } else {
                            synchronized (lock) {
                                counter[0]++;
                                spinInsideLock(id);
                            }
                        }
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            }, "worker-lock-" + id);
            workers[i].setDaemon(true);
            workers[i].start();
        }

        startGate.countDown();
        done.await(60, TimeUnit.SECONDS);
        for (Thread t : workers) {
            t.join(TimeUnit.SECONDS.toMillis(5));
        }
        return useAdder ? adder.sum() : counter[0];
    }

    /** 放大临界区长度，让竞争变得明显——这是实践中"锁里做重活"的反面教材。 */
    private static long spinInsideLock(int seed) {
        long sum = 0;
        for (int i = 0; i < 20_000; i++) {
            sum += (seed ^ i) & 0xFF;
        }
        return sum;
    }

    // -------------------------------------------------------------- 场景 4：IO 等待

    private static void runIo(long deadlineNs) throws IOException, InterruptedException {
        Path tmp = Files.createTempFile("profiler-lab", ".log");
        tmp.toFile().deleteOnExit();
        long calls = 0;
        long bytes = 0;
        try {
            while (System.nanoTime() < deadlineNs) {
                sleepRemoteCall();
                Files.writeString(tmp, "call-" + calls + "\n",
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                bytes += Files.size(tmp);
                calls++;
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
        System.out.println("  模拟远端调用次数=" + calls + " 累计字节=" + bytes);
        System.out.println("  （CPU 几乎空转，只有墙钟模式能看到这段阻塞）");
    }

    /** 模拟一次 15ms 的远端 IO。 */
    private static void sleepRemoteCall() throws InterruptedException {
        Thread.sleep(15);
    }

    // ------------------------------------------------------------------- 主流程

    public static void main(String[] args) throws Exception {
        String scenario = args.length > 0 ? args[0].toLowerCase() : "mixed";
        int seconds = args.length > 1 ? Integer.parseInt(args[1]) : 20;

        System.out.println("==================== ProfilerLab ====================");
        System.out.println("场景     : " + scenario);
        System.out.println("持续     : " + seconds + " 秒");
        System.out.println("CPU 核数 : " + Runtime.getRuntime().availableProcessors());
        System.out.println("最大堆   : " + Runtime.getRuntime().maxMemory() / 1024 / 1024 + " MB");
        System.out.println("=====================================================");

        long deadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);

        switch (scenario) {
            case "cpu" -> {
                banner("CPU 热点：递归斐波那契 / 字符串拼接 / 反复编译正则");
                runCpu(deadlineNs);
            }
            case "alloc" -> {
                banner("内存分配：大量短命对象");
                runAlloc(deadlineNs);
            }
            case "lock" -> {
                banner("锁竞争：synchronized 长临界区 vs LongAdder");
                runLock(deadlineNs);
            }
            case "io" -> {
                banner("IO 等待：模拟远端调用 + 文件写入");
                runIo(deadlineNs);
            }
            case "mixed" -> {
                long sliceNs = TimeUnit.SECONDS.toNanos(Math.max(seconds / 4, 3));
                long stepDeadline = System.nanoTime() + sliceNs;
                banner("1/4 CPU 热点");
                runCpu(stepDeadline);
                stepDeadline = System.nanoTime() + sliceNs;
                banner("2/4 内存分配");
                runAlloc(stepDeadline);
                stepDeadline = System.nanoTime() + sliceNs;
                banner("3/4 锁竞争");
                runLock(stepDeadline);
                stepDeadline = System.nanoTime() + sliceNs;
                banner("4/4 IO 等待");
                runIo(stepDeadline);
            }
            default -> {
                System.err.println("未知场景：" + scenario);
                System.err.println("可选：cpu / alloc / lock / io / mixed");
                return;
            }
        }
        banner("结束");
    }

    private static void banner(String text) {
        System.out.println();
        System.out.println("---------- " + text + " ----------");
    }

    /** 一个普通的 POJO，用来产生可观测的小对象分配。 */
    static final class Row {
        private final int id;
        private final String name;
        private final int bucket;

        Row(int id, String name, int bucket) {
            this.id = id;
            this.name = name;
            this.bucket = bucket;
        }

        @Override
        public String toString() {
            return "Row{" + id + ", " + name + ", " + bucket + '}';
        }
    }

    private ProfilerLab() {
    }
}
