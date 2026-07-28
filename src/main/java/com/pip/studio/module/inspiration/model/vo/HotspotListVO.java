package com.pip.studio.module.inspiration.model.vo;

import com.pip.studio.common.enums.HotspotCacheStatusEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;
import java.util.Map;

/**
 * 热点列表响应。
 */
@Value
@Builder(toBuilder = true)
@Schema(name = "HotspotListVO", description = "热点列表响应")
public class HotspotListVO {

    @Schema(description = "是否请求成功")
    Boolean ok;

    @Schema(description = "热点条目")
    List<HotspotItemVO> items;

    @Schema(description = "热点渠道")
    List<HotspotChannelVO> channels;

    @Schema(description = "热点库存")
    HotspotInventoryVO hotspotInventory;

    @Schema(description = "分页")
    HotspotPaginationVO pagination;

    @Builder.Default
    @Schema(description = "缓存状态，fresh/stale/rebuilt/fallback/empty")
    String cacheStatus = HotspotCacheStatusEnum.FALLBACK.getValue();

    @Builder.Default
    @Schema(description = "是否部分降级")
    Boolean partial = false;

    @Builder.Default
    @Schema(description = "失败渠道摘要")
    List<String> failedChannels = List.of();

    @Schema(description = "最近采集时间")
    String fetchedAt;

    @Schema(description = "建议过期时间")
    String staleAt;

    @Schema(description = "预计下次刷新时间")
    String nextRefreshAt;

    @Builder.Default
    @Schema(description = "是否建议刷新")
    Boolean refreshRecommended = false;

    @Builder.Default
    @Schema(description = "是否被限流")
    Boolean rateLimited = false;

    @Schema(description = "冷却秒数")
    Integer cooldownSeconds;

    @Schema(description = "可重试时间")
    String retryAfterAt;

    @Builder.Default
    @Schema(description = "渠道健康摘要")
    Map<String, Object> channelHealthSummary = Map.of();
}
