package com.pip.studio.module.inspiration.model.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 资讯选题后台影响预览 Redis 快照。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InspirationAdminChangePreviewSnapshot {

    private String previewToken;
    private String objectType;
    private Long objectId;
    private Long objectVersion;
    private String payloadHash;
    private String riskLevel;
    private Integer affectedChannelCount;
    private Long affectedSubscriptionCount;
    private Long affectedWorkspaceCount;
    private Boolean rebuildRequired;
    private Boolean reasonRequired;
    private String changesJson;
    private String batchAction;
    private String batchFilterJson;
    private String batchTargetJson;
    private String snapshotHash;
    private Integer matchedCount;
    private Integer blockedCount;
    private String batchConfigVersion;
    private String batchPolicyJson;
    private LocalDateTime asOfTime;
    private LocalDateTime expiresTime;
}
