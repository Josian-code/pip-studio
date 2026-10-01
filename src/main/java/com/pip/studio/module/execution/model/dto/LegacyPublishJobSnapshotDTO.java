package com.pip.studio.module.execution.model.dto;

/** 历史盘点的脱敏任务投影，不提供原 Prompt、正文、Cookie 或供应商原始响应。 */
public record LegacyPublishJobSnapshotDTO(
        Long jobId, Long workspaceId, Long operatorUserId, Long accountId, Long commandId,
        Long articleId, String jobType, String status, Long version, Integer deleted,
        Integer attempts, String startedAt, boolean leasePresent, boolean resultPresent,
        boolean referenceValid, Long packageId, Long contentItemId, String retirementCommandId
) {
}
