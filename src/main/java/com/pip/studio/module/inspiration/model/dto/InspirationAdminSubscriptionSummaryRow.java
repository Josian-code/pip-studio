package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 资讯选题后台渠道订阅聚合行。
 */
@Data
public class InspirationAdminSubscriptionSummaryRow {

    private Long channelId;
    private Long subscriptionCount;
    private Long workspaceCount;
    private String inspirationTypeCountsJson;
    private String webSubStatus;
    private String webSubVerificationStatus;
    private LocalDateTime webSubLeaseExpiresTime;
    private LocalDateTime webSubRenewTime;
    private LocalDateTime webSubLastSuccessTime;
    private Integer webSubFailureCount;
    private String webSubLastErrorCode;
    private String webSubLastErrorMessage;
}
