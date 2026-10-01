package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 把已冻结且有独立建议的草稿提交审核；此动作不批准验证或开放投递。 */
public record PlatformRuleReviewSubmissionForm(
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
        @Schema(description = "发起人范围内永久唯一请求 UUID") String requestId,
        @NotNull @Positive @Schema(description = "受控材料所属 Workspace") Long workspaceId,
        @NotBlank @Size(max = 128) @Schema(description = "规则所属场景") String sceneKey,
        @NotNull @Positive @Schema(description = "待审核规则版本 ID") Long ruleBundleId,
        @NotNull @Schema(description = "期望场景 CAS") Long expectedSceneVersion,
        @NotNull @Schema(description = "期望规则 CAS") Long expectedRuleVersion,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "期望规则摘要") String expectedRuleHash,
        @NotNull @Positive @Schema(description = "当前独立评审建议 ID") Long reviewId,
        @NotBlank @Size(max = 500) @Schema(description = "提交审核原因，不含敏感内容") String reason
) {}
