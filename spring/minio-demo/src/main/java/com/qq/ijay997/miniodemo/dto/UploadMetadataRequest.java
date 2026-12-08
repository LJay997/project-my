package com.qq.ijay997.miniodemo.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 记录文件元数据请求。
 */
@Data
public class UploadMetadataRequest {

    /** 对象名（由预签名接口返回） */
    @NotBlank(message = "objectName 不能为空")
    private String objectName;

    /** 原始文件名 */
    private String originalName;

    /** 内容类型 */
    private String contentType;

    /** 文件大小（字节） */
    private Long size;

    /** 备注 */
    private String remark;
}
