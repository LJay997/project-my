package com.qq.ijay997.asyncController;

import com.qq.ijay997.entity.User;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.context.request.async.WebAsyncTask;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

@RestController
public class AsyncController {

    @GetMapping("/async/callable")
    public Callable<String> callable() {
        return () -> {
            // 模拟耗时操作
            Thread.sleep(3000);
            return "callable result";
        };
    }

    @GetMapping("/async/web-async-task")
    public WebAsyncTask<String> webAsyncTask() {
        return new WebAsyncTask<>(10_000L, () -> {
            Thread.sleep(3000);
            return "web async task result";
        });
    }

    @GetMapping("/async/deferred")
    public DeferredResult<String> deferred() {
        DeferredResult<String> result = new DeferredResult<>(5000L);

        CompletableFuture.runAsync(() -> {
            try {
                Thread.sleep(3000);
                result.setResult("deferred result");
            } catch (Exception e) {
                result.setErrorResult("error");
            }
        });

        return result;
    }

    @GetMapping(value = "/async/sse", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter sse() {
        SseEmitter emitter = new SseEmitter(-1L);

        CompletableFuture.runAsync(() -> {
            try {
                for (int i = 1; i <= 10000; i++) {
                    SseEmitter.SseEventBuilder data = SseEmitter.event()
                            .id(String.valueOf(i))
                            .data(new User((long) i, "username" + i, "email" + i, i));
//                    Set<ResponseBodyEmitter.DataWithMediaType> build = data.build();
                    emitter.send(data);
                    Thread.sleep(1000);
                }
                emitter.complete();
            } catch (Exception e) {
                emitter.completeWithError(e);
            }
        });

        return emitter;
    }

    @GetMapping("/async/emitter")
    public ResponseBodyEmitter emitter() {
        ResponseBodyEmitter emitter = new ResponseBodyEmitter();

        CompletableFuture.runAsync(() -> {
            try {
                for (int i = 1; i <= 5; i++) {
                    emitter.send("chunk-" + i + "\n");
                    Thread.sleep(1000);
                }
                emitter.complete();
            } catch (Exception e) {
                emitter.completeWithError(e);
            }
        });

        return emitter;
    }
}