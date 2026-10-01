package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 查无记录不自动重发，也不证明原事务已回滚。 */
public record PublishPlanRecoveryVO(
        @Schema(description = "是否观察到原操作者已提交的计划") boolean observed,
        @Schema(description = "原计划；尚未观察到时为空") PublishPlanVO plan) {
}
