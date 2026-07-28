package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 首次批量激活中未接受的渠道。
 */
@Value
@Builder
@Schema(name = "InspirationActivationFailureVO", description = "首次批量激活失败项")
public class InspirationActivationFailureVO {

    Long channelId;
    String reason;
}
