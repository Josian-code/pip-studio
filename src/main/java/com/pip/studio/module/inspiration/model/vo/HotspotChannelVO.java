package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 热点来源渠道。
 */
@Value
@Builder
@Schema(name = "HotspotChannelVO", description = "热点来源渠道")
public class HotspotChannelVO {

    @Schema(description = "渠道 ID")
    Long channelId;

    @Schema(description = "平台 ID")
    Long platformId;

    @Schema(description = "渠道 key")
    String key;

    @Schema(description = "展示名称")
    String label;

    @Schema(description = "平台 key")
    String platformKey;

    @Schema(description = "平台名称")
    String platformName;

    @Schema(description = "平台 Logo 地址")
    String platformLogoUrl;

    @Schema(description = "区域")
    String region;

    @Schema(description = "语言")
    String language;

    @Schema(description = "内容类型")
    String contentType;

    @Schema(description = "默认行业")
    String defaultIndustry;

    @Schema(description = "采集模式")
    String collectMode;

    @Schema(description = "来源状态")
    String status;

    @Schema(description = "是否为平台默认主榜")
    Boolean primaryHotlist;

    @Schema(description = "当前数量")
    Long count;

    @Schema(description = "是否启用")
    Boolean enabled;
}
