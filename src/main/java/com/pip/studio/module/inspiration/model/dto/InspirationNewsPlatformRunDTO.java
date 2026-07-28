package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 资讯选题后台平台采集记录行，用于展示渠道级采集运行摘要。
 */
@Value
@Builder
public class InspirationNewsPlatformRunDTO {

    Long runId;
    Long channelId;
    String channelKey;
    String triggerType;
    String batchId;
    String status;
    LocalDateTime startedTime;
    LocalDateTime finishedTime;
    Integer fetchedCount;
    Integer insertedCount;
    Integer updatedCount;
    Integer failedCount;
    String errorCode;
    String errorMessage;
    Long latencyMillis;
    Long operatorUserId;
}
