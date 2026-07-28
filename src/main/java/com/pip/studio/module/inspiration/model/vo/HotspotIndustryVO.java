package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 热点行业筛选项。
 */
@Value
@Builder
@Schema(name = "HotspotIndustryVO", description = "热点行业筛选项")
public class HotspotIndustryVO {

    @Schema(description = "行业 key")
    String key;

    @Schema(description = "行业名称")
    String label;

    @Schema(description = "当前热点数量")
    Long count;

    @Schema(description = "是否启用")
    Boolean enabled;
}
