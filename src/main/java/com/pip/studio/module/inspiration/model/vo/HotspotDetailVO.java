package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Value;

import java.util.List;

/**
 * 热点详情。
 */
@Value
@Schema(name = "HotspotDetailVO", description = "热点详情")
public class HotspotDetailVO {

    @Schema(description = "热点主体信息")
    HotspotItemVO item;

    @Schema(description = "行业分类结果")
    List<HotspotDetailIndustryVO> industries;

    @Schema(description = "渠道命中列表")
    List<HotspotDetailChannelOccurrenceVO> channelOccurrences;

    /**
     * 创建热点详情。
     *
     * @param item 热点主体信息
     * @param industries 行业分类结果
     * @param channelOccurrences 渠道命中列表
     * @return 热点详情
     */
    public static HotspotDetailVO of(
            HotspotItemVO item,
            List<HotspotDetailIndustryVO> industries,
            List<HotspotDetailChannelOccurrenceVO> channelOccurrences
    ) {
        return new HotspotDetailVO(item, industries, channelOccurrences);
    }

}
