package com.pip.studio.module.publish.model.vo;

/** 无原始输入/输出的旧任务核对视图；停用资格不代表无平台效果。 */
public record LegacyPublishJobVO(
        String jobId, String accountId, String operatorUserId, String commandId, String articleId,
        String contentItemId, String packageId, String jobType, String originalStatus,
        String version, boolean deleted, Integer attempts, String startedAt,
        boolean leasePresent, boolean resultPresent, String linkageStatus, String inspectionHash,
        boolean retirementAvailable, String retirementCommandId
) {
}
