package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 资讯选题后台数据保留口径。
 */
@Value
@Builder
public class InspirationAdminRetentionVO {

    String dataType;
    Integer retentionDays;
    String source;
    Long protectedReferenceCount;
    LocalDateTime lastCleanupTime;
    String lastCleanupStatus;
    String lastCleanupReason;
    Long lastCleanupDeletedCount;
    LocalDateTime nextCleanupTime;
    LocalDateTime asOfTime;
}
