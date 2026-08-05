package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

/**
 * 资讯选题后台非定时采集触发聚合行。
 */
@Data
public class InspirationAdminOverviewTriggerRow {

    private String triggerType;
    private Long runCount;
    private Long successfulRunCount;
    private Long failedRunCount;
    private Long validItemCount;
}
