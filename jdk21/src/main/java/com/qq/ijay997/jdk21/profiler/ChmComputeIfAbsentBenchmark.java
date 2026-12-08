package com.qq.ijay997.jdk21.profiler;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public class ChmComputeIfAbsentBenchmark {

    private static final int KEY_COUNT      = 10_000;
    private static final int THREADS        = 16;
    private static final int OPS_PER_THREAD = 200_000;

    private static volatile Object sink;

    /** 函数式接口：参数用具体实现类，避免泛型推断失败 */
    private interface Op {
        void run(ConcurrentHashMap<Integer, String> map, int key);
    }

    public static void main(String[] args) throws Exception {
        System.out.println("JDK: " + System.getProperty("java.version"));

        ConcurrentHashMap<Integer, String> map = new ConcurrentHashMap<>(KEY_COUNT);
        for (int i = 0; i < KEY_COUNT; i++) {
            map.put(i, "value-" + i);
        }

        // JIT 预热
        for (int w = 0; w < 5; w++) {
            runGet(map, THREADS, 20_000);
            runComputeIfAbsent(map, THREADS, 20_000);
        }

        for (int round = 1; round <= 3; round++) {
            long getCost = runGet(map, THREADS, OPS_PER_THREAD);
            long ciaCost = runComputeIfAbsent(map, THREADS, OPS_PER_THREAD);
            long total = (long) THREADS * OPS_PER_THREAD;

            System.out.printf(
                "第%d轮 | get: %6d ms (%.1f ns/op) | computeIfAbsent: %6d ms (%.1f ns/op) | 慢 %.2f 倍%n",
                round, getCost, getCost * 1_000_000.0 / total,
                ciaCost, ciaCost * 1_000_000.0 / total,
                (double) ciaCost / getCost);
        }
    }

    private static long runGet(ConcurrentHashMap<Integer, String> map, int threads, int ops) throws Exception {
        return execute(map, threads, ops, (m, key) -> sink = m.get(key));
    }

    private static long runComputeIfAbsent(ConcurrentHashMap<Integer, String> map, int threads, int ops) throws Exception {
        return execute(map, threads, ops, (m, key) ->
            sink = m.computeIfAbsent(key, ChmComputeIfAbsentBenchmark::fakeValue));
    }

    /** 提成静态方法，避免 lambda 每次创建对象，对 JIT 更友好 */
    private static String fakeValue(Integer k) {
        return "should-never-be-called-" + k;
    }

    private static long execute(ConcurrentHashMap<Integer, String> map, int threads, int ops, Op op) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch endGate = new CountDownLatch(threads);
        AtomicLong checksum = new AtomicLong();

        for (int t = 0; t < threads; t++) {
            final int threadId = t;
            pool.submit(() -> {
                try {
                    startGate.await();
                    long local = 0;
                    for (int i = 0; i < ops; i++) {
                        int key = (threadId * 7919 + i * 31) % KEY_COUNT;
                        op.run(map, key);
                        local++;
                    }
                    checksum.addAndGet(local);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    endGate.countDown();
                }
            });
        }

        long start = System.nanoTime();
        startGate.countDown();
        endGate.await(60, TimeUnit.SECONDS);
        long cost = (System.nanoTime() - start) / 1_000_000;
        pool.shutdown();
        return cost;
    }
}