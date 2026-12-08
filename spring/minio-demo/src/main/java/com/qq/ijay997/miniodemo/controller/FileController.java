package com.qq.ijay997.miniodemo.controller;

import com.qq.ijay997.miniodemo.dto.PresignRequest;
import com.qq.ijay997.miniodemo.dto.PresignResponse;
import com.qq.ijay997.miniodemo.dto.Result;
import com.qq.ijay997.miniodemo.dto.UploadMetadataRequest;
import com.qq.ijay997.miniodemo.service.MinioService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * MinIO 文件操作接口：仅签发预签名 URL 与记录元数据，不接触文件流。
 */
@RestController
@RequestMapping("/api/minio")
@RequiredArgsConstructor
public class FileController {

    private final MinioService minioService;

    /**
     * 签发上传/下载预签名 URL。前端拿 uploadUrl 直接 PUT 到 MinIO。
     */
    @PostMapping("/presign")
    public Result<PresignResponse> presign(@Valid @RequestBody PresignRequest request) {
        return Result.ok(minioService.presign(request.getFileName(), request.getContentType()));
    }

    /**
     * 记录文件元数据。
     */
    @PostMapping("/metadata")
    public Result<Map<String, Object>> recordMetadata(@Valid @RequestBody UploadMetadataRequest request) {
        return Result.ok(minioService.recordMetadata(request));
    }

    /**
     * 查询元数据。
     */
    @GetMapping("/metadata/{objectName}")
    public Result<Map<String, Object>> getMetadata(@PathVariable String objectName) {
        return Result.ok(minioService.getMetadata(objectName));
    }
}
