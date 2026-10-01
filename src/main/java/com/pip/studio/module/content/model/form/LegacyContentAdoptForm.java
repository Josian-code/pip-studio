package com.pip.studio.module.content.model.form;

import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** 用户审阅历史内容的转换稿后采用；不自动冻结、确认费用或投递。 */
public record LegacyContentAdoptForm(
        @NotNull @Positive @Schema(description = "明确空间") Long workspaceId,
        @NotNull @Positive @Schema(description = "原历史作品 ID") Long sourceContentItemId,
        @NotNull @Positive @Schema(description = "用户查看的原历史正文 ID") Long sourceBodyId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "历史正文快照摘要") String expectedSourceHash,
        @NotNull @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}")
        @Schema(description = "永久采用请求键，响应不明时保持原值") String requestId,
        @NotNull @Valid @Schema(description = "用户明确审阅的中立转换稿，不是旧平台 payload") ContentDocumentDTO document) {
}
