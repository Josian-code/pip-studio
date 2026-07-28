package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 取消首次批量激活请求。
 */
@Data
@Schema(name = "InspirationActivationCancelForm", description = "取消首次批量激活请求")
public class InspirationActivationCancelForm {

    @Schema(description = "激活计划 ID")
    private String activationPlanId;
}
