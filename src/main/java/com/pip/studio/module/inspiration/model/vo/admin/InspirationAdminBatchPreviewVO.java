package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 灵感资讯后台批量治理影响预览。
 */
@Value
@Builder
public class InspirationAdminBatchPreviewVO {

    String previewToken;
    String action;
    String snapshotHash;
    Integer matchedCount;
    Integer eligibleCount;
    Integer blockedCount;
    Integer pendingItCount;
    Long affectedSubscriptionCount;
    Long affectedWorkspaceCount;
    String riskLevel;
    Boolean reasonRequired;
    List<String> blockingReasonCodes;
    String impactSummary;
    LocalDateTime asOfTime;
    LocalDateTime expiresTime;
}
