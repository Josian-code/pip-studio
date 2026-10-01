package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.Map;

/** 独立核对人明确签署原 CAS 的五类材料范围；不能由此直接激活发布场景。 */
public record PlatformRuleVerificationForm(
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
        String requestId,
        @NotNull @Positive Long workspaceId,
        @NotBlank @Size(max = 128) String sceneKey,
        @NotNull @Positive Long ruleBundleId,
        @NotNull Long expectedSceneVersion,
        @NotNull Long expectedRuleVersion,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}") String expectedRuleHash,
        @NotNull @Positive Long transitionId,
        @NotNull @Positive Long officialEvidenceId,
        @NotNull @Schema(description = "五类范围各选一条独立核对意见 ID；键必须精确匹配约定范围")
        Map<String, Long> assessmentIds,
        @Schema(description = "投稿场景必须提供最新已认证 public 审核回执 ID；草稿须为空")
        Long providerStatusReceiptId,
        @NotNull @Schema(description = "独立核对的有效截止时间，UTC") LocalDateTime validUntilUtc,
        @NotBlank @Size(max = 500) @Schema(description = "已人工核对的账号、应用、媒体、失败及 Worker 部署范围")
        String scopeNote,
        @NotBlank @Size(max = 500) @Schema(description = "正式验证理由和局限，不含密钥或用户内容")
        String reason
) {}
