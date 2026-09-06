package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 资讯选题后台不可变影响预览。
 */
@Value
@Builder
public class InspirationAdminChangePreviewVO {

    String previewToken;
    String objectType;
    Long objectId;
    Long objectVersion;
    String riskLevel;
    Integer affectedChannelCount;
    Long affectedSubscriptionCount;
    Long affectedWorkspaceCount;
    Boolean rebuildRequired;
    Boolean reasonRequired;
    List<String> blockingReasonCodes;
    List<InspirationAdminFieldChangeVO> changes;
    List<InspirationAdminFieldChangeVO> serviceChanges;
    Boolean cursorReset;
    Boolean reschedule;
    Boolean historyPreserved;
    Long affectedInstanceCount;
    LocalDateTime asOfTime;
    LocalDateTime expiresTime;
}
