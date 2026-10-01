package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** 复制冻结正文或生成候选为新作品工作稿，继承分发身份而不是刷新发布资格。 */
public record ContentRevisionCopyForm(
        @NotNull @Positive @Schema(description = "明确空间") Long workspaceId,
        @NotNull @Positive @Schema(description = "原冻结正文或生成候选 ID") Long sourceBodyId,
        @NotNull @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}") @Schema(description = "永久创建幂等键") String requestId) {
}
