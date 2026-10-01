package com.pip.studio.module.publish.model.vo;

import java.time.LocalDateTime;

/** 本次确认的不可变原意图；恢复不自动写结论。 */
public record LegacyPublishResolveConfirmationVO(String commandId, String recordKind, String recordId,
        String accountId, String platformKey, String status, String sourceHash,
        String previousResolutionId, String outcome, String evidenceSource,
        String evidenceReference, String note, LocalDateTime expiresAt) { }
