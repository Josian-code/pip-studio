package com.pip.studio.module.account.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 查询尚未观察到不证明原请求未执行。 */
public record AccountCredentialRecoveryVO(
        @Schema(description = "是否观察到本人原凭据意图") boolean observed,
        @Schema(description = "原无秘密确认，尚未观察到为空") AccountCredentialConfirmationVO credential) {}
