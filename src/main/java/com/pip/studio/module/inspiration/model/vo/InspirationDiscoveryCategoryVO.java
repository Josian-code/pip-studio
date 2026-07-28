package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * RSS 发现订阅类型。
 */
@Value
@Builder
@Schema(name = "InspirationDiscoveryCategoryVO", description = "RSS 发现订阅类型")
public class InspirationDiscoveryCategoryVO {

    String key;
    String label;
    Long platformCount;
}
