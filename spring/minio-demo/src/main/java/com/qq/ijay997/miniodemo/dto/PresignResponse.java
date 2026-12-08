package com.qq.ijay997.miniodemo.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 预签名 URL 响应：前端拿 uploadUrl 直传 MinIO，拿 downloadUrl 下载验证。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PresignResponse {

    /** 存储桶 */
    private String bucket;

    /** 对象名（对象键），后续元数据与下载均使用它 */
    private String objectName;

    /** PUT 上传预签名 URL */
    private String uploadUrl;

    /** GET 下载预签名 URL */
    private String downloadUrl;

    /** 有效期（秒） */
    private int expiresInSeconds;
}
