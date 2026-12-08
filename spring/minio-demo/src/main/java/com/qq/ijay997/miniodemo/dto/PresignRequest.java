package com.qq.ijay997.miniodemo.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 签发预签名 URL 请求。
 */
@Data
public class PresignRequest {

    /** 原始文件名（用于推断扩展名） */
    @NotBlank(message = "fileName 不能为空")
    private String fileName;

    /** 可选，文件内容类型 */
    private String contentType;
}
