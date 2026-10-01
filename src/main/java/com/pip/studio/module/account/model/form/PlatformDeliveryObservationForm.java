package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** 只登记已发生的草稿回执观察；客户端不得自报通过、回执内容或适配器版本。 */
public record PlatformDeliveryObservationForm(
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
        @Schema(description = "同一管理员范围内永久唯一的原请求 UUID") String requestId,
        @NotNull @Positive @Schema(description = "必须具备发布读取权限的测试/观察 Workspace ID")
        Long workspaceId,
        @NotNull @Positive @Schema(description = "publish Owner 已有的正式草稿 Attempt ID")
        Long attemptId,
        @NotBlank @Schema(description = "管理员当前查看的场景稳定键") String sceneKey,
        @NotNull @Positive @Schema(description = "管理员当前查看的规则版本 ID") Long ruleBundleId,
        @NotNull @Schema(description = "当前场景的 CAS 版本") Long expectedSceneVersion,
        @NotNull @Schema(description = "当前规则的 CAS 版本") Long expectedRuleVersion,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "当前规则规范化 SHA-256") String expectedRuleHash
) {}
