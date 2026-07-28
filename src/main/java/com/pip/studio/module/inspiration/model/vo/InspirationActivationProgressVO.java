package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 首次批量激活聚合进度。
 */
@Value
@Builder
@Schema(name = "InspirationActivationProgressVO", description = "首次批量激活聚合进度")
public class InspirationActivationProgressVO {

    String activationPlanId;
    String status;
    Integer totalCount;
    Integer completedCount;
    Integer failedCount;
    Integer cancelledCount;
    Integer runningCount;
    Integer pendingCount;
    Integer progressPercent;
    Long estimatedRemainingSeconds;
    LocalDateTime startedTime;
    LocalDateTime updatedTime;
    Boolean finished;
}
