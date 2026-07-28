package com.pip.studio.module.operation.model.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 增长目标响应。
 */
@Value
@Builder
@Schema(name = "GrowthGoalVO", description = "增长目标响应")
public class GrowthGoalVO {

    Long growthGoalId;
    Long workspaceId;
    Long platformAccountId;
    String goalType;
    String title;
    String description;
    String targetMetric;
    BigDecimal targetValue;
    BigDecimal currentValue;
    LocalDate startDate;
    LocalDate endDate;
    String status;
    String traceId;
    String metaJson;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime updateTime;
}
