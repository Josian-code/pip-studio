package com.pip.studio.module.material.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 文件预览响应。
 */
@Value
@Builder
@Schema(name = "FilePreviewVO", description = "文件预览响应")
public class FilePreviewVO {

    @Schema(description = "数据库保存的稳定对象 Key")
    String storageKey;

    @Schema(description = "浏览器可直接访问的完整文件 URL")
    String fileUrl;
}
