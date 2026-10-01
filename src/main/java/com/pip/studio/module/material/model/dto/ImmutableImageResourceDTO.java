package com.pip.studio.module.material.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 受控图片的短期字节读取结果，不得持久化或输出到日志。 */
public record ImmutableImageResourceDTO(
        @Schema(description = "已鉴权并核对的图片证据，不包含 URL") ImmutableImageRefDTO image,
        @Schema(description = "已核对原 SHA-256 的字节，最多一千万字节，不可写入日志") byte[] bytes) {
    @Override
    public String toString() {
        return "ImmutableImageResourceDTO[assetId=" + image.assetId() + "]";
    }
}
