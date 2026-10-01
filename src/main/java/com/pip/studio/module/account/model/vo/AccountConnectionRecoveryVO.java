package com.pip.studio.module.account.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 原连接确认/任务只读恢复，不触发供应商请求。 */
public record AccountConnectionRecoveryVO(
        @Schema(description = "是否观察到本人原连接意图") boolean observed,
        @Schema(description = "原确认及任务定位，尚未观察到为空") AccountConnectionActionVO connection) {}
