package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 客户端只提交已保存的草稿版本，不能自报来源正文或读取完成证据。 */
public record CreativeSourceResolveForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "已保存 Brief ID") Long briefId,
        @NotNull @PositiveOrZero @Schema(description = "原 Brief 头 CAS 版本") Long briefVersion,
        @NotNull @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}")
        @Schema(description = "原操作者范围的提交幂等键，失败后显式重读使用新键") String requestId) {
}
