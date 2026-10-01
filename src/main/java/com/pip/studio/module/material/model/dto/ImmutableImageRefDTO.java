package com.pip.studio.module.material.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 媒体 Owner 提供的不可变图片证据，不含对象 Key、URL、用户私有路径或平台媒体 ID。 */
public record ImmutableImageRefDTO(
        @Schema(description = "图片证据契约版本，本版为 1") int schemaVersion,
        @Schema(description = "素材 ID；只在当前 Workspace 有效") Long assetId,
        @Schema(description = "所属 Workspace ID") Long workspaceId,
        @Schema(description = "原文件名，未作为对象路径使用") String fileName,
        @Schema(description = "实际图片 MIME") String contentType,
        @Schema(description = "原始文件真实字节数") long sizeBytes,
        @Schema(description = "首帧宽度，单位像素") int width,
        @Schema(description = "首帧高度，单位像素") int height,
        @Schema(description = "原始文件字节 SHA-256，与短期展示 URL 无关") String checksum) {
}
