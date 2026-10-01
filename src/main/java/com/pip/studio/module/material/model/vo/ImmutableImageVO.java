package com.pip.studio.module.material.model.vo;

import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 不可变图片的 HTTP 投影；Long ID 转字符串，不返回公开地址。 */
public record ImmutableImageVO(
        @Schema(description = "图片证据版本，本版为 1") int schemaVersion,
        @Schema(description = "素材 ID，十进制字符串") String assetId,
        @Schema(description = "空间 ID，十进制字符串") String workspaceId,
        @Schema(description = "原文件名，不是对象 Key") String fileName,
        @Schema(description = "实际 MIME：image/jpeg 或 image/png") String contentType,
        @Schema(description = "真实字节数，最大一千万") long sizeBytes,
        @Schema(description = "首帧宽度，像素") int width,
        @Schema(description = "首帧高度，像素") int height,
        @Schema(description = "原文件字节 SHA-256") String checksum) {
    /** 只转换公开证据，资产安全边界在 material Service。 */
    public static ImmutableImageVO from(ImmutableImageRefDTO value) {
        return new ImmutableImageVO(value.schemaVersion(), value.assetId().toString(), value.workspaceId().toString(),
                value.fileName(), value.contentType(), value.sizeBytes(), value.width(), value.height(), value.checksum());
    }
}
