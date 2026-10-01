package com.pip.studio.module.material.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 现有媒体素材的最小创作引用，不提供存储路径、下载 URL 或解析成功标志。 */
public record MaterialCreationRefDTO(
        @Schema(description = "素材 ID") Long materialAssetId,
        @Schema(description = "素材当前 CAS 版本，不是冻结文件版本") Long version,
        @Schema(description = "已记录 MIME，不代表文件内容嗅探已验证") String contentType,
        @Schema(description = "已记录文件名") String fileName,
        @Schema(description = "已记录字节数") Long sizeBytes) {
}
