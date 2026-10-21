package com.pip.studio.module.account.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 未观察到不证明原请求未执行；查询不创建或再次执行。 */
public record AccountParametersRecoveryVO(
        @Schema(description = "是否观察到本人原意图") boolean observed,
        @Schema(description = "原确认；未观察到为 null") AccountParametersConfirmationVO parameters) {}
