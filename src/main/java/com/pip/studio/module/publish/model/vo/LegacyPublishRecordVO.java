package com.pip.studio.module.publish.model.vo;

import java.time.LocalDateTime;

/** 旧状态与可观测证据分开，草稿或回执不证明公开发布。 */
public record LegacyPublishRecordVO(
        String recordId, String recordKind, String packageId, String contentItemId, String accountId,
        String commandId, String jobId, String platformKey, String title, String originalStatus,
        boolean deleted, LocalDateTime updatedAt, LocalDateTime dispatchStartedAt, String externalRefId,
        boolean attemptPresent, boolean draftPresent, boolean receiptPresent
) {
}
