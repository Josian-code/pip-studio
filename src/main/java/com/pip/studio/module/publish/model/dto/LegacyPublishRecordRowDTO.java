package com.pip.studio.module.publish.model.dto;

import java.time.LocalDateTime;
import lombok.Data;

/** 历史发布记录分页投影，永不读取完整载荷或凭据。 */
@Data
public class LegacyPublishRecordRowDTO {
    private Long id;
    private Long packageId;
    private Long contentItemId;
    private Long accountId;
    private Long commandId;
    private Long jobId;
    private String platformKey;
    private String title;
    private String status;
    private Integer deleted;
    private LocalDateTime updatedAt;
    private LocalDateTime dispatchStartedAt;
    private String externalRefId;
    private boolean attemptPresent;
    private boolean draftPresent;
    private boolean receiptPresent;
}
