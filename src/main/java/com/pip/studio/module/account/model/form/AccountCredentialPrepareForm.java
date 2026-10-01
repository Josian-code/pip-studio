package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 只准备向指定身份配置秘密的意图，不接收或暂存秘密。 */
public record AccountCredentialPrepareForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "明确账号 ID") Long accountId,
        @NotNull @Positive @Schema(description = "读取时身份版本") Integer expectedIdentityVersion,
        @NotNull @Positive @Schema(description = "读取时授权版本") Integer expectedAuthVersion,
        @PositiveOrZero @Schema(description = "读取时存储版本，无存储时为空") Long expectedCredentialVersion,
        @NotBlank @Size(max = 100) @Schema(description = "空间内本次动作唯一幂等键") String idempotencyKey,
        @Size(max = 128) @Schema(description = "精确场景，与规则 ID/Hash 成组提交") String sceneKey,
        @Positive @Schema(description = "精确规则版本 ID") Long ruleBundleId,
        @Size(max = 64) @Schema(description = "用户审阅的原规则摘要") String expectedRuleHash) {
    public AccountCredentialPrepareForm(Long workspaceId, Long accountId, Integer identityVersion,
            Integer authVersion, Long credentialVersion, String idempotencyKey) {
        this(workspaceId, accountId, identityVersion, authVersion, credentialVersion, idempotencyKey, null, null, null);
    }
}
