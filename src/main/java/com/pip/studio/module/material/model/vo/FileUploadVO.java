package com.pip.studio.module.material.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 文件上传响应。
 */
@Value
@Builder
@Schema(name = "FileUploadVO", description = "文件上传响应")
public class FileUploadVO {

    @Schema(description = "对象存储中生成后的唯一文件名")
    String fileName;

    @Schema(description = "数据库应保存的稳定对象 Key")
    String storageKey;

    @Schema(description = "浏览器可直接访问的完整文件 URL")
    String fileUrl;
}
