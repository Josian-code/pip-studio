package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 首次批量激活中的一个订阅渠道。
 */
@Data
@Schema(name = "InspirationActivationTargetForm", description = "首次批量激活订阅渠道")
public class InspirationActivationTargetForm {

    @Schema(description = "订阅渠道 ID")
    private Long channelId;

    @Schema(description = "用户灵感类型：article、social、image、video、audio")
    private String inspirationType;
}
