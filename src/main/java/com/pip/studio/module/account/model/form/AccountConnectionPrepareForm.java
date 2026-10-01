package com.pip.studio.module.account.model.form;

import com.pip.studio.common.enums.AccountConnectionOperationEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 冻结已保存账号的连接动作，不接收秘密、平台 Token 或用户填写的验证结果。 */
public record AccountConnectionPrepareForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "明确账号 ID") Long accountId,
        @NotNull @Positive @Schema(description = "读取时的身份版本") Integer expectedIdentityVersion,
        @NotNull @Positive @Schema(description = "读取时的授权版本") Integer expectedAuthVersion,
        @PositiveOrZero @Schema(description = "读取时的凭据版本；无凭据时为空") Long expectedCredentialVersion,
        @NotNull @Schema(description = "verify/refresh/disconnect，disconnect 仅在 Pip Studio 断开") AccountConnectionOperationEnum operation,
        @NotBlank @Size(max = 100) @Schema(description = "空间内本次意图的幂等键") String idempotencyKey,
        @Size(max = 128) @Schema(description = "精确场景，与规则 ID/Hash 成组提交") String sceneKey,
        @Positive @Schema(description = "精确规则版本 ID") Long ruleBundleId,
        @Size(max = 64) @Schema(description = "用户审阅的原规则摘要") String expectedRuleHash) {
    public AccountConnectionPrepareForm(Long workspaceId, Long accountId, Integer identityVersion,
            Integer authVersion, Long credentialVersion, AccountConnectionOperationEnum operation, String idempotencyKey) {
        this(workspaceId, accountId, identityVersion, authVersion, credentialVersion, operation, idempotencyKey, null, null, null);
    }
}
