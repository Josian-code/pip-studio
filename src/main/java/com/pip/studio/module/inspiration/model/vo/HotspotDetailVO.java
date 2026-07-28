package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 热点详情。
 */
@Value
@Builder
@Schema(name = "HotspotDetailVO", description = "热点详情")
public class HotspotDetailVO {

    @Schema(description = "热点主体信息")
    HotspotItemVO item;

    @Schema(description = "行业分类结果")
    List<HotspotDetailIndustryVO> industries;

    @Schema(description = "渠道命中列表")
    List<HotspotDetailChannelOccurrenceVO> channelOccurrences;

}
