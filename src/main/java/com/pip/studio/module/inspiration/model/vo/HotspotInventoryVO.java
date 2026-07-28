package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 热点库存状态。
 */
@Value
@Builder
@Schema(name = "HotspotInventoryVO", description = "热点库存状态")
public class HotspotInventoryVO {

    @Schema(description = "当前数量")
    Long currentCount;

    @Schema(description = "是否后台补充中")
    Boolean filling;

    @Schema(description = "来源筛选")
    String source;

    @Schema(description = "目标数量")
    Integer targetCount;
}
