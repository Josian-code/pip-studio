package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 新增来源识别样例。
 */
@Value
@Builder
@Schema(name = "InspirationSourceSampleVO", description = "新增来源识别样例")
public class InspirationSourceSampleVO {

    String title;
    String url;
    String publishedAt;
}
