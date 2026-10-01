package com.pip.studio.module.content.model.form;

import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 创建中立作品，不需要调用模型或为手工草稿冻结模型策略。 */
public record ContentRevisionCreateForm(
        @NotNull @Positive @Schema(description = "明确空间") Long workspaceId,
        @NotNull @Positive @Schema(description = "原已保存 Brief") Long briefId,
        @NotNull @PositiveOrZero @Schema(description = "用户正在编辑的 Brief 头 CAS") Long expectedBriefVersion,
        @NotNull @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}") @Schema(description = "永久创建幂等键") String requestId,
        @NotNull @Valid @Schema(description = "初始正文；目标形式和子型必须与 Brief 一致") ContentDocumentDTO document) {
}
