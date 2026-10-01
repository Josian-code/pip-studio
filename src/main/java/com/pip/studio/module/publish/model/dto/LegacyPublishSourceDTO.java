package com.pip.studio.module.publish.model.dto;

import java.time.LocalDateTime;
import lombok.Data;

/** 原始历史事实的安全投影；sourceHash 在库内对完整原行计算，不返回载荷。 */
@Data
public class LegacyPublishSourceDTO {
    private Long recordId;
    private Long workspaceId;
    private Long contentItemId;
    private Long accountId;
    private Long packageId;
    private Long jobId;
    private String platformKey;
    private String originalStatus;
    private Integer deleted;
    private String sourceHash;
    private LocalDateTime dispatchStartedAt;
    private boolean attemptPresent;
    private boolean draftPresent;
    private boolean receiptPresent;
}
