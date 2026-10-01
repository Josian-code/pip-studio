package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 只引用原受控 Attempt；不接收人工填写的平台结果或通过结论。 */
public record PlatformControlledAttemptOutcomeForm(
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
        @Schema(description = "同一登记管理员范围内永久唯一的原请求 UUID") String requestId,
        @NotNull @Positive @Schema(description = "原受控测试 Workspace ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "已有 failed/unknown Attempt ID") Long attemptId,
        @NotBlank @Size(max = 128) @Schema(description = "原发布场景键") String sceneKey,
        @NotNull @Positive @Schema(description = "原冻结规则包 ID") Long ruleBundleId,
        @NotNull @Schema(description = "当前场景 CAS") Long expectedSceneVersion,
        @NotNull @Schema(description = "当前规则 CAS") Long expectedRuleVersion,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "当前规则规范化 SHA-256") String expectedRuleHash
) {}
