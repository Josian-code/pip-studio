package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 热榜筛选项响应。
 */
@Value
@Builder
@Schema(name = "HotspotFilterVO", description = "热榜渠道和行业筛选项")
public class HotspotFilterVO {

    @Builder.Default
    @Schema(description = "热榜渠道筛选项")
    List<HotspotChannelVO> channels = List.of();

    @Builder.Default
    @Schema(description = "行业筛选项")
    List<HotspotIndustryVO> industries = List.of();
}
