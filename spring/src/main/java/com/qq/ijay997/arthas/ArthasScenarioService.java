package com.qq.ijay997.arthas;

import org.springframework.stereotype.Service;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Arthas 实战场景服务：提供 CPU 飙高、接口超时、频繁 GC、线程死锁四类可复现场景。
 *
 * <p>所有后台任务均使用守护线程，且带有持续时间/并发上限，避免误操作拖垮应用。</p>
 *
 * @author ijay997
 */
@Service
public class ArthasScenarioService {

    private static final int MAX_CPU_SECONDS = 300;
    private static final int MAX_CPU_THREADS = 8;
    private static final long MAX_TIMEOUT_MS = 60_000L;
    private static final int MAX_GC_SECONDS = 120;
    private static final int MAX_GC_BATCH_MB = 16;

    private static final AtomicInteger THREAD_SEQ = new AtomicInteger();

    /**
     * 场景后台任务线程池：使用守护线程，不影响应用正常退出。
     */
    private final ExecutorService executor = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "arthas-scenario-" + THREAD_SEQ.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    });

    private final AtomicInteger activeCpuThreads = new AtomicInteger();
    private final AtomicInteger activeGcTasks = new AtomicInteger();

    /**
     * 用于接收计算结果，防止 JIT 将忙循环优化掉。
     */
    private volatile double cpuSink;

    private final ReentrantLock deadlockLockA = new ReentrantLock();
    private final ReentrantLock deadlockLockB = new ReentrantLock();
    private volatile Thread deadlockThreadA;
    private volatile Thread deadlockThreadB;
    private volatile boolean deadlockActive;

    /**
     * 触发 CPU 飙高。
     */
    public Map<String, Object> startCpuLoad(int seconds, int threads) {
        int actualSeconds = clamp(seconds, 1, MAX_CPU_SECONDS);
        int actualThreads = clamp(threads, 1, MAX_CPU_THREADS);

        for (int i = 0; i < actualThreads; i++) {
            activeCpuThreads.incrementAndGet();
            executor.execute(() -> {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(actualSeconds);
                double value = 0;
                try {
                    while (System.nanoTime() < deadline) {
                        for (int j = 0; j < 1_000_000; j++) {
                            value += Math.sqrt(j + value);
                        }
                    }
                    cpuSink = value;
                } finally {
                    activeCpuThreads.decrementAndGet();
                }
            });
        }

        Map<String, Object> result = baseResult("cpu");
        result.put("started", true);
        result.put("seconds", actualSeconds);
        result.put("threads", actualThreads);
        result.put("activeCpuThreads", activeCpuThreads.get());
        return result;
    }

    /**
     * 模拟接口超时：同步阻塞调用线程。
     */
    public Map<String, Object> simulateSlowApi(long delayMs) {
        long actualDelay = clamp(delayMs, 1, MAX_TIMEOUT_MS);
        long start = System.currentTimeMillis();
        slowBusinessMethod(actualDelay);

        Map<String, Object> result = baseResult("timeout");
        result.put("delayMs", actualDelay);
        result.put("elapsedMs", System.currentTimeMillis() - start);
        return result;
    }

    /**
     * 慢业务方法：独立方法便于 Arthas 的 trace / stack / watch 定位。
     */
    public void slowBusinessMethod(long delayMs) {
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 触发频繁 GC：持续分配字节数组并保留少量引用，制造大量可回收对象。
     */
    public Map<String, Object> startGcPressure(int seconds, int batchMb) {
        int actualSeconds = clamp(seconds, 1, MAX_GC_SECONDS);
        int actualBatchMb = clamp(batchMb, 1, MAX_GC_BATCH_MB);

        if (!activeGcTasks.compareAndSet(0, 1)) {
            Map<String, Object> result = baseResult("gc");
            result.put("started", false);
            result.put("reason", "已有 GC 压测任务在运行");
            result.put("activeGcTasks", activeGcTasks.get());
            return result;
        }

        executor.execute(() -> {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(actualSeconds);
            // 保留固定数量的块，其余成为垃圾，既制造分配压力又避免 OOM
            byte[][] retained = new byte[8][];
            int slot = 0;
            try {
                while (System.nanoTime() < deadline) {
                    byte[] chunk = new byte[actualBatchMb * 1024 * 1024];
                    for (int i = 0; i < chunk.length; i += 4096) {
                        chunk[i] = (byte) i;
                    }
                    retained[slot++ % retained.length] = chunk;
                    Thread.sleep(10);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                activeGcTasks.decrementAndGet();
            }
        });

        Map<String, Object> result = baseResult("gc");
        result.put("started", true);
        result.put("seconds", actualSeconds);
        result.put("batchMb", actualBatchMb);
        result.put("activeGcTasks", activeGcTasks.get());
        return result;
    }

    /**
     * 触发死锁：线程 A 先锁 A 再锁 B，线程 B 先锁 B 再锁 A。
     */
    public synchronized Map<String, Object> triggerDeadlock() {
        if (deadlockActive) {
            Map<String, Object> result = deadlockStatus();
            result.put("started", false);
            result.put("reason", "死锁场景已触发");
            return result;
        }

        deadlockActive = true;
        deadlockThreadA = new Thread(() -> deadlockTask(deadlockLockA, deadlockLockB), "arthas-deadlock-A");
        deadlockThreadB = new Thread(() -> deadlockTask(deadlockLockB, deadlockLockA), "arthas-deadlock-B");
        deadlockThreadA.setDaemon(true);
        deadlockThreadB.setDaemon(true);
        deadlockThreadA.start();
        deadlockThreadB.start();

        // 等待两个线程进入相互等待状态
        sleepQuietly(800);

        Map<String, Object> result = deadlockStatus();
        result.put("started", true);
        return result;
    }

    /**
     * 死锁任务：先获取第一把锁，再尝试获取第二把锁。
     *
     * <p>使用 lockInterruptibly 以便通过中断解除死锁。</p>
     */
    private void deadlockTask(ReentrantLock first, ReentrantLock second) {
        boolean firstHeld = false;
        boolean secondHeld = false;
        try {
            first.lockInterruptibly();
            firstHeld = true;
            Thread.sleep(200);
            second.lockInterruptibly();
            secondHeld = true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            if (secondHeld) {
                second.unlock();
            }
            if (firstHeld) {
                first.unlock();
            }
        }
    }

    /**
     * 查看死锁状态：基于 ThreadMXBean 检测 monitor 与 ReentrantLock 死锁。
     */
    public Map<String, Object> deadlockStatus() {
        ThreadMXBean threadMXBean = ManagementFactory.getThreadMXBean();
        long[] deadlockedIds = threadMXBean.findDeadlockedThreads();

        List<Map<String, Object>> threads = new ArrayList<>();
        if (deadlockedIds != null) {
            for (long threadId : deadlockedIds) {
                ThreadInfo threadInfo = threadMXBean.getThreadInfo(threadId, 8);
                if (threadInfo == null) {
                    continue;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("threadId", threadInfo.getThreadId());
                item.put("threadName", threadInfo.getThreadName());
                item.put("threadState", String.valueOf(threadInfo.getThreadState()));
                item.put("lockName", threadInfo.getLockName());
                item.put("lockOwnerName", threadInfo.getLockOwnerName());
                item.put("stackTrace", threadInfo.getStackTrace());
                threads.add(item);
            }
        }

        Map<String, Object> result = baseResult("deadlock");
        result.put("deadlocked", deadlockedIds != null && deadlockedIds.length > 0);
        result.put("deadlockedThreadCount", deadlockedIds == null ? 0 : deadlockedIds.length);
        result.put("threads", threads);
        result.put("deadlockActive", deadlockActive);
        return result;
    }

    /**
     * 解除死锁：中断两个死锁线程，使其从 lockInterruptibly 中退出并释放锁。
     */
    public synchronized Map<String, Object> resolveDeadlock() {
        Thread threadA = deadlockThreadA;
        Thread threadB = deadlockThreadB;
        if (threadA != null) {
            threadA.interrupt();
        }
        if (threadB != null) {
            threadB.interrupt();
        }
        joinQuietly(threadA, 2000);
        joinQuietly(threadB, 2000);

        deadlockThreadA = null;
        deadlockThreadB = null;
        deadlockActive = false;

        Map<String, Object> result = deadlockStatus();
        result.put("resolved", true);
        return result;
    }

    /**
     * 查看当前场景运行状态。
     */
    public Map<String, Object> status() {
        ThreadMXBean threadMXBean = ManagementFactory.getThreadMXBean();
        long[] deadlockedIds = threadMXBean.findDeadlockedThreads();

        Map<String, Object> result = baseResult("status");
        result.put("activeCpuThreads", activeCpuThreads.get());
        result.put("activeGcTasks", activeGcTasks.get());
        result.put("deadlockActive", deadlockActive);
        result.put("deadlockedThreadCount", deadlockedIds == null ? 0 : deadlockedIds.length);
        return result;
    }

    private Map<String, Object> baseResult(String scenario) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("scenario", scenario);
        result.put("timestamp", System.currentTimeMillis());
        return result;
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private long clamp(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void joinQuietly(Thread thread, long millis) {
        if (thread == null) {
            return;
        }
        try {
            thread.join(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}