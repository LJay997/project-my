package com.qq.ijay997.jdk8;

import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

/**
 * JDK-8161372：JDK 8 的 ConcurrentHashMap.computeIfAbsent 在 key 已存在时仍要加锁。
 *
 * <h2>两个场景</h2>
 * <ol>
 *   <li><b>命中路径加锁</b>：16 个线程反复查 8 个已存在的 key，全部落在同一个桶。
 *       JDK 8 每次命中都要 {@code synchronized (f)}，JDK 9+ 命中时无锁返回。
 *       因为临界区很短，这里两者差距有限——这本身就是个结论。</li>
 *   <li><b>慢计算堵死命中路径</b>：一个线程计算"缺失 key"并在 mapping 函数里睡 300ms，
 *       期间 4 个线程查"已存在 key"。JDK 8 全部被堵在桶锁上；
 *       JDK 9+ 只放行了「命中桶头节点」的那一个，命中桶内更深节点仍会拿锁。
 *       这是线上最容易炸的形态。</li>
 * </ol>
 *
 * <h2>怎么跑</h2>
 * <pre>
 * cd note &amp;&amp; mvn -q compile
 *
 * # 复现：JDK 8
 * /Library/Java/JavaVirtualMachines/jdk-1.8.jdk/Contents/Home/bin/java \
 *   -cp target/classes com.qq.ijay997.jdk8.ChmComputeIfAbsentBugDemo 6
 *
 * # 对照：JDK 21
 * java -cp target/classes com.qq.ijay997.jdk8.ChmComputeIfAbsentBugDemo 6
 * </pre>
 *
 * <h2>用 IDEA Profiler 观察</h2>
 * 给这个 main 建一个 Run Configuration，JRE 选 jdk-1.8，然后「使用 'Async Profiler' 分析」：
 * <ul>
 *   <li>{@code event=lock} —— 锁竞争热点直接落在 computeIfAbsent</li>
 *   <li>{@code event=wall} —— 4 个 reader 线程整段 BLOCKED</li>
 * </ul>
 * 注意 CPU 火焰图里 computeIfAbsent 也很宽，但它不是"在算"，是"在等锁"。
 */
public final class ChmComputeIfAbsentBugDemo {

    private static final int KEY_COUNT = 8;
    private static final int LOOKUP_THREADS = 16;
    private static final int READER_THREADS = 4;
    private static final long SLOW_COMPUTE_MS = 300;

    public static void main(String[] args) throws Exception {
        int seconds = args.length > 0 ? Integer.parseInt(args[0]) : 6;

        System.out.println("==================== JDK-8161372 复现 ====================");
        System.out.println("JVM      : " + System.getProperty("java.version")
                + " / " + System.getProperty("java.vm.name"));
        System.out.println("CPU 核数 : " + Runtime.getRuntime().availableProcessors());
        System.out.println("=========================================================");
        System.out.println();

        scenario1ContendedLookup(seconds);
        scenario2SlowComputeBlocksHit();

        System.out.println();
        System.out.println("结论：JDK 8 的命中路径一律要拿桶锁，所以两个场景都会退化；");
        System.out.println("      JDK 9+ 的快速路径只覆盖桶头节点，场景二会是「一快三慢」的形态。");
    }

    /**
     * 场景一：多线程查已存在的 key，全部落在同一个桶里。
     */
    private static void scenario1ContendedLookup(int seconds) throws Exception {
        System.out.println("【场景一】命中路径仍要加锁 —— 吞吐对比");
        System.out.println("  " + LOOKUP_THREADS + " 个线程 / 同一个桶内 " + KEY_COUNT + " 个已存在的 key");

        ConcurrentHashMap<CollidingKey, String> map = new ConcurrentHashMap<CollidingKey, String>(64);
        CollidingKey[] keys = new CollidingKey[KEY_COUNT];
        for (int i = 0; i < KEY_COUNT; i++) {
            keys[i] = new CollidingKey(i);
            map.put(keys[i], "initial");
        }

        final AtomicLong mappingCalls = new AtomicLong();
        final Function<CollidingKey, String> mappingFunction = new Function<CollidingKey, String>() {
            @Override
            public String apply(CollidingKey key) {
                mappingCalls.incrementAndGet();
                return "computed";
            }
        };

        final long[] counts = new long[LOOKUP_THREADS];
        final CountDownLatch startGate = new CountDownLatch(1);
        final CountDownLatch done = new CountDownLatch(LOOKUP_THREADS);
        final long deadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);

        for (int t = 0; t < LOOKUP_THREADS; t++) {
            final CollidingKey own = keys[t % KEY_COUNT];
            final int slot = t;
            Thread worker = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startGate.await();
                        long local = 0;
                        while (System.nanoTime() < deadlineNs) {
                            for (int i = 0; i < 512; i++) {
                                map.computeIfAbsent(own, mappingFunction);
                                local++;
                            }
                        }
                        counts[slot] = local;
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                }
            }, "lookup-" + t);
            worker.setDaemon(true);
            worker.start();
        }

        long begin = System.nanoTime();
        startGate.countDown();
        done.await(seconds + 30L, TimeUnit.SECONDS);
        double elapsedSec = (System.nanoTime() - begin) / 1e9;

        long total = 0;
        for (long c : counts) {
            total += c;
        }

        System.out.println("  操作总数     : " + total);
        System.out.println("  吞吐         : " + String.format(Locale.ROOT, "%.0f", total / elapsedSec) + " ops/s");
        System.out.println("  平均单次     : " + String.format(Locale.ROOT, "%.0f", 1e9 / (total / elapsedSec)) + " ns");
        System.out.println("  mapping 调用 : " + mappingCalls.get() + " 次（全部命中，本应为 0）");
    }

    /**
     * 场景二：一个线程做缺失 key 的慢计算，期间其他线程查已存在的 key。
     */
    private static void scenario2SlowComputeBlocksHit() throws Exception {
        System.out.println();
        System.out.println("【场景二】缺失 key 的慢计算，会堵住命中路径吗？");
        System.out.println("  1 个线程计算缺失 key（mapping 内 sleep " + SLOW_COMPUTE_MS + " ms）");
        System.out.println("  " + READER_THREADS + " 个线程同时查已存在的 key");

        ConcurrentHashMap<CollidingKey, String> map = new ConcurrentHashMap<CollidingKey, String>(64);
        for (int i = 0; i < READER_THREADS; i++) {
            map.put(new CollidingKey(i), "initial");
        }
        CollidingKey absentKey = new CollidingKey(99);

        final CountDownLatch computeStarted = new CountDownLatch(1);
        Thread slowCompute = new Thread(new Runnable() {
            @Override
            public void run() {
                map.computeIfAbsent(absentKey, new Function<CollidingKey, String>() {
                    @Override
                    public String apply(CollidingKey key) {
                        computeStarted.countDown();
                        sleepQuietly(SLOW_COMPUTE_MS);
                        return "computed";
                    }
                });
            }
        }, "slow-compute");
        slowCompute.setDaemon(true);
        slowCompute.start();
        computeStarted.await();

        final AtomicLong readerMappingCalls = new AtomicLong();
        final Function<CollidingKey, String> readFunction = new Function<CollidingKey, String>() {
            @Override
            public String apply(CollidingKey key) {
                readerMappingCalls.incrementAndGet();
                return "computed";
            }
        };

        final long[] latencyNs = new long[READER_THREADS];
        final CountDownLatch startGate = new CountDownLatch(1);
        final CountDownLatch done = new CountDownLatch(READER_THREADS);

        for (int r = 0; r < READER_THREADS; r++) {
            final CollidingKey key = new CollidingKey(r);
            final int slot = r;
            Thread reader = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startGate.await();
                        long begin = System.nanoTime();
                        map.computeIfAbsent(key, readFunction);
                        latencyNs[slot] = System.nanoTime() - begin;
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                }
            }, "reader-" + r);
            reader.setDaemon(true);
            reader.start();
        }

        startGate.countDown();
        done.await(30L, TimeUnit.SECONDS);
        slowCompute.join(5000L);

        long min = Long.MAX_VALUE;
        long max = 0;
        long sum = 0;
        for (long v : latencyNs) {
            if (v < min) {
                min = v;
            }
            if (v > max) {
                max = v;
            }
            sum += v;
        }

        System.out.println("  命中线程等待 : min " + toMillis(min)
                + " ms / avg " + toMillis(sum / READER_THREADS)
                + " ms / max " + toMillis(max) + " ms");
        for (int r = 0; r < READER_THREADS; r++) {
            System.out.println("    reader-" + r + " 命中 K" + r + " : " + toMillis(latencyNs[r]) + " ms");
        }
        System.out.println("  reader 的 mapping 调用 : " + readerMappingCalls.get() + " 次（本应为 0）");
        System.out.println("  判读：JDK 8 全部接近 " + SLOW_COMPUTE_MS + " ms；");
        System.out.println("        JDK 9+ 只有「命中桶头节点」的那一个能免锁，");
        System.out.println("        命中桶内更深节点仍会拿锁，因为快速路径只检查第一个节点。");
    }

    private static String toMillis(long nanos) {
        return String.format(Locale.ROOT, "%.2f", nanos / 1e6);
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 所有实例返回同一个 hashCode，因此必然落在同一个桶里。
     * 用 id 区分相等性，保证它们是不同的 key。
     */
    static final class CollidingKey {
        private final int id;

        CollidingKey(int id) {
            this.id = id;
        }

        @Override
        public int hashCode() {
            return 12345;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof CollidingKey && ((CollidingKey) other).id == this.id;
        }

        @Override
        public String toString() {
            return "K" + id;
        }
    }

    private ChmComputeIfAbsentBugDemo() {
    }
}
