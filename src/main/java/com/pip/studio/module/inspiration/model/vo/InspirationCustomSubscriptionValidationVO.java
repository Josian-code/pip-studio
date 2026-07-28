package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 自定义 RSS 校验结果。
 */
@Value
@Builder
@Schema(name = "InspirationCustomSubscriptionValidationVO", description = "自定义 RSS 校验结果")
public class InspirationCustomSubscriptionValidationVO {

    Boolean valid;
    String normalizedUrl;
    String suggestedName;
    Integer sampleCount;
    String message;
}
