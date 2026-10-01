package com.pip.studio.module.publish.model.dto;

import com.pip.studio.common.enums.PublishPlanStatusEnum;

/**
 * 发布 Owner 在计划锁内计算的执行摘要，不含正文、凭据或第三方响应。
 * unknown 代表本次执行已经结束但外部效果未核实；unresolved 代表缺少可归属的目标事实。
 */
public record PublishPlanExecutionSummaryDTO(
        Long workspaceId,
        Long planId,
        Long planVersion,
        PublishPlanStatusEnum status,
        int targetCount,
        int completedCount,
        int failedCount,
        int unknownCount,
        int pendingCount,
        int unresolvedCount
) {
    /** 仅在全部目标有本次执行终态时结束 Command，不把结果未知当作成功。 */
    public boolean executionSettled() {
        return targetCount > 0 && pendingCount == 0 && unresolvedCount == 0
                && completedCount >= 0 && failedCount >= 0 && unknownCount >= 0
                && (long) completedCount + failedCount + unknownCount == targetCount;
    }

    /** 全部目标有已记录外部效果；不表达公开发布或审核通过。 */
    public boolean allSucceeded() {
        return executionSettled() && completedCount == targetCount;
    }
}
