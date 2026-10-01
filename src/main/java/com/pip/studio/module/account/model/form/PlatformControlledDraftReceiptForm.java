package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 只引用既有受控草稿投递，不接收客户端自报的回执、通过结论或执行器版本。 */
public record PlatformControlledDraftReceiptForm(
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
        @Schema(description = "登记者范围内永久唯一的原请求 UUID") String requestId,
        @NotNull @Positive @Schema(description = "原测试 Workspace ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "已有的正式草稿 Attempt ID") Long attemptId,
        @NotNull @Positive @Schema(description = "原短期受控联调资格 ID") Long testGrantId,
        @NotBlank @Size(max = 128) @Schema(description = "原发布场景") String sceneKey,
        @NotNull @Positive @Schema(description = "原草稿规则版本 ID") Long ruleBundleId,
        @NotNull @Schema(description = "当前场景 CAS") Long expectedSceneVersion,
        @NotNull @Schema(description = "当前规则 CAS") Long expectedRuleVersion,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "当前规则规范化摘要") String expectedRuleHash,
        @NotBlank @Size(max = 500) @Schema(description = "登记缘由，仅作审计，不构成平台验证结论")
        String reason
) implements PlatformControlledReceiptRequest {}
