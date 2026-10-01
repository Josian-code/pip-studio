package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 撤销明确空间内的测试资格；已发出的平台请求不能因此撤回。 */
public record PlatformRuleTestGrantRevokeForm(
        @NotNull @Positive @Schema(description = "资格所属 Workspace ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "资格记录 ID") Long grantId,
        @NotNull @Schema(description = "记录 CAS 版本") Long expectedVersion,
        @NotBlank @Size(max = 500) @Schema(description = "撤销原因") String reason
) {}
