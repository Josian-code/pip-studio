package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 资讯选题后台平台运行摘要。
 */
@Value
@Builder
public class InspirationAdminPlatformRunSummaryVO {

    Long platformId;
    String platformKey;
    String collectionStatus;
    String healthStatus;
    Integer channelCount;
    Integer collectableChannelCount;
    Integer abnormalChannelCount;
    String lastRunStatus;
    LocalDateTime lastRunFinishedTime;
    LocalDateTime lastSuccessTime;
    LocalDateTime nextCollectTime;
    String latestErrorCode;
    String latestErrorMessage;
    LocalDateTime asOfTime;
}
