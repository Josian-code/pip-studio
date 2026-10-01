package com.pip.studio.module.publish.model.dto;

import java.time.LocalDateTime;

/** 同一投稿 Attempt 的最新已认证审核事实；测试协议只代表模拟审核。 */
public record PublishSubmissionReviewEvidenceDTO(
        Long attemptId, Long acceptedReceiptId, Long providerReceiptId,
        Long providerSequence, String status, LocalDateTime receivedTime
) {}
