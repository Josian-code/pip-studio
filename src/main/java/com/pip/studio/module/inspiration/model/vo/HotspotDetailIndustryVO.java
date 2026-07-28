package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 热点详情行业分类。
 */
@Value
@Builder
@Schema(name = "HotspotDetailIndustryVO", description = "热点详情行业分类")
public class HotspotDetailIndustryVO {

    @Schema(description = "行业 key")
    String key;

    @Schema(description = "行业名称")
    String label;

    @Schema(description = "分类置信度")
    Double confidence;

    @Schema(description = "分类证据")
    String evidence;

    @Schema(description = "分类器版本")
    String classifierVersion;

    @Schema(description = "分类来源")
    String classifiedBy;

    @Schema(description = "是否人工修正")
    Boolean manualCorrected;
}
