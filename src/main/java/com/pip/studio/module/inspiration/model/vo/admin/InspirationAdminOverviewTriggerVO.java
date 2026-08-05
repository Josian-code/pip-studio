package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;

/**
 * 资讯选题后台非定时采集触发摘要。
 */
@Value
@Builder
public class InspirationAdminOverviewTriggerVO {

    String triggerType;
    Long runCount;
    Long successfulRunCount;
    Long failedRunCount;
    Long validItemCount;
    BigDecimal successRate;
}
