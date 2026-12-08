package com.qq.ijay997.miniodemo.exception;

import com.qq.ijay997.miniodemo.dto.Result;
import io.minio.errors.MinioException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.io.IOException;

/**
 * 全局异常处理：统一捕获 MinIO 异常、文件读写异常及参数校验异常。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final int CODE_MINIO = 5001;
    private static final int CODE_IO = 5002;
    private static final int CODE_PARAM = 4001;
    private static final int CODE_UNKNOWN = 5000;

    @ExceptionHandler(MinioException.class)
    public Result<Void> handleMinioException(MinioException e) {
        log.error("MinIO 操作异常", e);
        return Result.error(CODE_MINIO, "MinIO 操作失败: " + e.getMessage());
    }

    @ExceptionHandler(IOException.class)
    public Result<Void> handleIOException(IOException e) {
        log.error("文件读写异常", e);
        return Result.error(CODE_IO, "文件读写失败: " + e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result<Void> handleMethodArgumentNotValid(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .findFirst()
                .orElse("参数校验失败");
        return Result.error(CODE_PARAM, msg);
    }

    @ExceptionHandler(BindException.class)
    public Result<Void> handleBindException(BindException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .findFirst()
                .orElse("参数校验失败");
        return Result.error(CODE_PARAM, msg);
    }

    @ExceptionHandler(Exception.class)
    public Result<Void> handleException(Exception e) {
        log.error("系统异常", e);
        return Result.error(CODE_UNKNOWN, "系统异常: " + e.getMessage());
    }
}
