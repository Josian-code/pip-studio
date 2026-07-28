package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 首次激活计划聚合查询行。
 */
@Data
public class InspirationActivationPlanRow {

    private Long followId;
    private Long channelId;
    private String followStatus;
    private LocalDateTime followedTime;
    private String channelKey;
    private Boolean manualRequired;
    private String channelMetaJson;
    private Long collectRecordId;
    private String collectStatus;
    private LocalDateTime collectFinishedTime;
}
