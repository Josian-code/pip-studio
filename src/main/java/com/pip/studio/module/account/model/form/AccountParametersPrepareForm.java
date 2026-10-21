package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

import java.util.Map;

/** 冻结所选方式及普通参数；秘密只能在确认后的 execute 中提交。 */
public record AccountParametersPrepareForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "明确账号 ID") Long accountId,
        @NotNull @PositiveOrZero @Schema(description = "账号 CAS 版本") Long expectedAccountVersion,
        @NotNull @Positive @Schema(description = "身份版本") Integer expectedIdentityVersion,
        @NotNull @Positive @Schema(description = "授权版本") Integer expectedAuthVersion,
        @PositiveOrZero @Schema(description = "凭据存储版本，无凭据为 null") Long expectedCredentialVersion,
        @NotNull @PositiveOrZero @Schema(description = "平台参数定义 CAS 版本") Long expectedPlatformVersion,
        @NotBlank @Pattern(regexp = "[a-zA-Z][a-zA-Z0-9_]{0,63}")
        @Schema(description = "所选连接方式稳定键") String methodKey,
        @NotNull @Size(max = 16) @Schema(description = "仅非秘密字段；字段键与长度按定义检查")
        Map<@NotBlank @Size(max = 64) String, @NotNull @Size(max = 4096) String> values,
        @NotBlank @Size(max = 100) @Schema(description = "空间内本次意图的幂等键") String idempotencyKey,
        @Schema(description = "已采用方式发生实质定义变化时，明确同意采用新定义") Boolean adoptDefinitionChanges,
        @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "明确采用时已查看的新方法定义摘要") String expectedMethodDefinitionHash) {
    public AccountParametersPrepareForm(Long workspaceId, Long accountId, Long expectedAccountVersion,
            Integer expectedIdentityVersion, Integer expectedAuthVersion, Long expectedCredentialVersion,
            Long expectedPlatformVersion, String methodKey, Map<String, String> values, String idempotencyKey) {
        this(workspaceId, accountId, expectedAccountVersion, expectedIdentityVersion, expectedAuthVersion,
                expectedCredentialVersion, expectedPlatformVersion, methodKey, values, idempotencyKey, null, null);
    }
}
