package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 资讯选题后台采集失败证据元数据。
 */
@Value
@Builder
public class InspirationAdminRunEvidenceVO {

    Long recordId;
    Boolean available;
    String contentType;
    Long sizeBytes;
    String payloadHash;
    LocalDateTime expiresTime;
    String unavailableReasonCode;
    String diagnosticSummary;
}
