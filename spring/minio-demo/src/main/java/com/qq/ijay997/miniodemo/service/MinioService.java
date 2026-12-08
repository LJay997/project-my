package com.qq.ijay997.miniodemo.service;

import com.qq.ijay997.miniodemo.config.MinioProperties;
import com.qq.ijay997.miniodemo.dto.PresignResponse;
import com.qq.ijay997.miniodemo.dto.UploadMetadataRequest;
import io.minio.BucketExistsArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.errors.MinioException;
import io.minio.http.Method;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * MinIO 服务：签发预签名 URL、记录元数据。
 * 后端不接触文件流，仅生成签名与维护元数据。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MinioService {

    private final MinioClient minioClient;
    private final MinioProperties properties;

    /** 内存元数据存储（演示用，生产可替换为数据库） */
    private final Map<String, Map<String, Object>> metadataStore = new ConcurrentHashMap<>();

    /**
     * 签发上传（PUT）与下载（GET）预签名 URL。
     */
    public PresignResponse presign(String fileName, String contentType) {
        String bucket = properties.getBucket();
        ensureBucket(bucket);

        String objectName = buildObjectName(fileName);
        int expiry = properties.getPresignExpirySeconds();

        try {
            String uploadUrl = minioClient.getPresignedObjectUrl(
                    GetPresignedObjectUrlArgs.builder()
                            .method(Method.PUT)
                            .bucket(bucket)
                            .object(objectName)
                            .expiry(expiry)
                            .build());

            String downloadUrl = minioClient.getPresignedObjectUrl(
                    GetPresignedObjectUrlArgs.builder()
                            .method(Method.GET)
                            .bucket(bucket)
                            .object(objectName)
                            .expiry(expiry)
                            .build());

            log.info("签发预签名 URL，objectName={}, expiry={}s", objectName, expiry);
            return new PresignResponse(bucket, objectName, uploadUrl, downloadUrl, expiry);
        } catch (MinioException | GeneralSecurityException | IOException e) {
            throw new IllegalStateException("签发预签名 URL 失败: " + e.getMessage(), e);
        }
    }

    /**
     * 记录文件元数据。
     */
    public Map<String, Object> recordMetadata(UploadMetadataRequest request) {
        Map<String, Object> meta = new ConcurrentHashMap<>();
        meta.put("objectName", request.getObjectName());
        meta.put("originalName", request.getOriginalName());
        meta.put("contentType", request.getContentType());
        meta.put("size", request.getSize());
        meta.put("remark", request.getRemark());
        meta.put("recordedAt", LocalDateTime.now().toString());
        metadataStore.put(request.getObjectName(), meta);
        log.info("记录元数据 objectName={}", request.getObjectName());
        return meta;
    }

    /**
     * 查询元数据。
     */
    public Map<String, Object> getMetadata(String objectName) {
        return metadataStore.get(objectName);
    }

    private void ensureBucket(String bucket) {
        try {
            boolean exists = minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
            if (!exists) {
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
                log.info("创建存储桶 bucket={}", bucket);
            }
        } catch (MinioException | GeneralSecurityException | IOException e) {
            throw new IllegalStateException("初始化存储桶失败: " + e.getMessage(), e);
        }
    }

    private String buildObjectName(String fileName) {
        String ext = "";
        if (StringUtils.hasText(fileName) && fileName.contains(".")) {
            ext = fileName.substring(fileName.lastIndexOf('.'));
        }
        String uuid = UUID.randomUUID().toString().replace("-", "");
        String dir = LocalDateTime.now().toLocalDate().toString().replace("-", "/");
        return dir + "/" + uuid + ext;
    }
}
