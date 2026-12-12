package com.qq.ijay997.arthas;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Arthas 实战场景控制器：通过 API 触发 CPU 飙高、接口超时、频繁 GC、线程死锁。
 *
 * @author ijay997
 */
@RestController
@RequestMapping("/api/arthas")
public class ArthasScenarioController {

    private final ArthasScenarioService arthasScenarioService;

    public ArthasScenarioController(ArthasScenarioService arthasScenarioService) {
        this.arthasScenarioService = arthasScenarioService;
    }

    /**
     * 触发 CPU 飙高：在指定秒数内持续进行数学计算。
     *
     * @param seconds 持续时间（秒），默认 30，最大 300
     * @param threads 并发线程数，默认 2，最大 8
     */
    @GetMapping("/cpu")
    public Map<String, Object> cpu(@RequestParam(defaultValue = "30") int seconds,
                                   @RequestParam(defaultValue = "2") int threads) {
        return arthasScenarioService.startCpuLoad(seconds, threads);
    }

    /**
     * 模拟接口超时：同步睡眠指定毫秒数后返回。
     *
     * @param delayMs 延迟毫秒数，默认 5000，最大 60000
     */
    @GetMapping("/timeout")
    public Map<String, Object> timeout(@RequestParam(defaultValue = "5000") long delayMs) {
        return arthasScenarioService.simulateSlowApi(delayMs);
    }

    /**
     * 触发频繁 GC：在指定秒数内持续分配并丢弃对象。
     * -Xmx 128m 		        演示 GC 时可调512m 以上
     * -XX:SurvivorRatio  		默认 8，演示晋升时可调小到 4
     * -XX:MaxTenuringThreshold 默认 15，演示晋升/Full GC 时可调到 3
     *
     * @param seconds 持续时间（秒），默认 30，最大 120
     * @param batchMb 单次分配的 MB 数，默认 2，最大 16
     */
    @GetMapping("/gc")
    public Map<String, Object> gc(@RequestParam(defaultValue = "30") int seconds,
                                  @RequestParam(defaultValue = "2") int batchMb) {
        return arthasScenarioService.startGcPressure(seconds, batchMb);
    }

    /**
     * 触发线程死锁：两个线程以相反顺序竞争两把锁。
     */
    @PostMapping("/deadlock")
    public Map<String, Object> deadlock() {
        return arthasScenarioService.triggerDeadlock();
    }

    /**
     * 查看当前死锁状态。
     */
    @GetMapping("/deadlock/status")
    public Map<String, Object> deadlockStatus() {
        return arthasScenarioService.deadlockStatus();
    }

    /**
     * 解除死锁：中断两个死锁线程，使其释放持有的锁。
     */
    @PostMapping("/deadlock/resolve")
    public Map<String, Object> resolveDeadlock() {
        return arthasScenarioService.resolveDeadlock();
    }

    /**
     * 查看当前场景运行状态。
     */
    @GetMapping("/status")
    public Map<String, Object> status() {
        return arthasScenarioService.status();
    }
}