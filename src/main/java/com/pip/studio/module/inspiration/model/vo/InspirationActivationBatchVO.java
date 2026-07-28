package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 首次批量激活提交结果。
 */
@Value
@Builder
@Schema(name = "InspirationActivationBatchVO", description = "首次批量激活提交结果")
public class InspirationActivationBatchVO {

    String activationPlanId;
    Integer requestedCount;
    Integer acceptedCount;
    Integer failedCount;
    List<InspirationActivationFailureVO> failures;
}
