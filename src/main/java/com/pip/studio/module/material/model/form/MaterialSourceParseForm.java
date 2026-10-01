package com.pip.studio.module.material.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 工作空间资料解析请求。assetId 与 uploadKey 必须二选一。
 */
@Schema(name = "MaterialSourceParseForm", description = "工作空间资料解析请求")
public record MaterialSourceParseForm(
        @Positive @Schema(description = "工作空间 ID") Long workspaceId,
        @Positive @Schema(description = "已登记素材 ID，与 uploadKey 二选一") Long assetId,
        @Size(max = 1024) @Schema(description = "当前空间文件上传返回的稳定 Key，与 assetId 二选一") String uploadKey,
        @Schema(description = "是否请求可选图片 OCR；没有受控 OCR 提供方时返回 unavailable") Boolean requestOcr,
        @Schema(description = "是否请求可选音视频转写；没有受控转写提供方时返回 unavailable") Boolean requestTranscript
) {
    @AssertTrue(message = "assetId 与 uploadKey 必须二选一")
    public boolean hasOneSource() {
        return (assetId == null) != (uploadKey == null || uploadKey.isBlank());
    }
}
