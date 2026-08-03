package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 资讯选题后台渠道订阅摘要。
 */
@Value
@Builder
public class InspirationAdminSubscriptionSummaryVO {

    Long channelId;
    Long subscriptionCount;
    Long workspaceCount;
    Map<String, Long> inspirationTypeCounts;
    String webSubStatus;
    String webSubVerificationStatus;
    LocalDateTime webSubLeaseExpiresTime;
    LocalDateTime webSubRenewTime;
    LocalDateTime webSubLastSuccessTime;
    Integer webSubFailureCount;
    String webSubLastErrorCode;
    String webSubLastErrorMessage;
    LocalDateTime asOfTime;
}
