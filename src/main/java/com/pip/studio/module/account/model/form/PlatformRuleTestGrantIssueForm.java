package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/** 原操作者本人申请指定账号与草稿规则的短期受限联调资格，不执行平台动作。 */
public record PlatformRuleTestGrantIssueForm(
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
        @Schema(description = "操作者范围内唯一的原请求 UUID") String requestId,
        @NotNull @Positive @Schema(description = "明确测试 Workspace ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "指定测试账号 ID") Long platformAccountId,
        @NotBlank @Size(max = 128) @Schema(description = "已登记场景键") String sceneKey,
        @NotNull @Positive @Schema(description = "要测试的草稿规则版本 ID") Long ruleBundleId,
        @NotNull @Schema(description = "场景 CAS 版本") Long expectedSceneVersion,
        @NotNull @Schema(description = "规则 CAS 版本") Long expectedRuleVersion,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "规则规范化摘要") String expectedRuleHash,
        @NotNull @Schema(description = "UTC 截止时间；服务端限制为未来 5 分钟至 24 小时")
        LocalDateTime validUntil,
        @NotBlank @Size(max = 500) @Schema(description = "受限联调申请原因，不作为平台授权")
        String reason
) {}
