package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.enums.HotspotCacheStatusEnum;
import com.pip.studio.common.enums.HotspotTrendStatusEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelItemRow;
import com.pip.studio.module.inspiration.model.vo.HotspotDetailChannelOccurrenceVO;
import com.pip.studio.module.inspiration.model.vo.HotspotItemVO;
import com.pip.studio.module.inspiration.service.content.InspirationContentFacadePolicy;
import com.pip.studio.module.inspiration.service.content.InspirationMediaCodec;
import com.pip.studio.module.inspiration.service.content.OriginalContentReadabilityPolicy;
import com.pip.studio.module.inspiration.service.content.InspirationAssetUrlService;
import com.pip.studio.module.inspiration.service.ops.HotspotUtcTimeCodec;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把热点、渠道和平台事实组装成用户侧稳定读模型。
 *
 * <p>本类不查询数据库、不写缓存、不触发采集，只处理响应字段和内容状态语义。</p>
 */
@Component
public class HotspotReadModelAssembler {

    private static final String DEFAULT_KEY_VERSION = "v1.2.1";
    private static final String DEFAULT_HEAT_VERSION =
            HotspotTrendSnapshotCalculator.HEAT_ALGORITHM_VERSION;

    private final InspirationMediaCodec mediaCodec;
    private final InspirationAssetUrlService assetUrlService;

    public HotspotReadModelAssembler(
            InspirationMediaCodec mediaCodec,
            InspirationAssetUrlService assetUrlService
    ) {
        this.mediaCodec = mediaCodec;
        this.assetUrlService = assetUrlService;
    }

    HotspotItemVO toChannelHotspotItem(
            HotspotChannelItemRow row,
            TbHotspotItem hotspot,
            TbInspirationChannelItem channelItem,
            HotspotReadContext context,
            int displayRank
    ) {
        if (row == null || channelItem == null) {
            return null;
        }
        HotspotItemVO base = hotspot == null
                ? toChannelItemSnapshot(channelItem, context)
                : toHotspotItem(hotspot, channelItem, context);
        TbInspirationChannel channel = context.channels().get(channelItem.getChannelId());
        TbInspirationPlatform platform = platform(channel, context);
        String platformKey = platform == null ? "" : clean(platform.getPlatformKey());
        String platformName = platform == null ? platformKey : clean(platform.getPlatformName());
        String channelName = firstNotBlank(
                channel == null ? "" : channel.getChannelName(),
                channel == null ? "" : channel.getChannelKey()
        );
        Integer sourceRank = channelItem.getCurrentRankNo() != null && channelItem.getCurrentRankNo() > 0
                ? channelItem.getCurrentRankNo()
                : displayRank;
        Integer platformRank = row.getScopeRankNo() != null && row.getScopeRankNo() > 0
                ? row.getScopeRankNo()
                : displayRank;
        Double visibleHeat = hotspot == null ? null : doubleValue(hotspot.getHeatScore());
        String sourceTitle = firstNotBlank(channelItem.getTitle(), base.getTitle());
        String sourceSummary = firstNotBlank(channelItem.getSummary(), base.getSummary());
        String sourceUrl = firstNotBlank(channelItem.getCanonicalUrl(), channelItem.getSourceUrl());
        String publishedAt = formatTime(channelItem.getPublishedTime());
        HotspotItemVO.PlatformChannel platformChannel = HotspotItemVO.PlatformChannel.builder()
                .platformKey(platformKey)
                .platformName(platformName)
                .platformLogoUrl(platformLogoUrl(platform))
                .channelKey(channel == null ? "" : clean(channel.getChannelKey()))
                .channelName(channelName)
                .boardKey(channel == null ? "" : clean(channel.getChannelKey()))
                .rankNo(sourceRank)
                .rawHeatText(clean(row.getRawHeatText()))
                .rawHeatValue(doubleValue(row.getRawHeatValue()))
                .metricType("")
                .metricJson(clean(channelItem.getMetricJson()))
                .publishedAt(publishedAt)
                .coverUrl(coverUrl(channelItem))
                .heatReason(hotspot == null ? "" : "global_heat_score")
                .build();
        return base.toBuilder()
                .channelItemId(channelItem.getId())
                .title(sourceTitle)
                .translatedTitle(sourceTitle)
                .displayTitle(sourceTitle)
                .summary(sourceSummary)
                .channelItemKey(channelItem.getChannelItemKey())
                .source(channelName)
                .platformKey(platformKey)
                .platformName(platformName)
                .platformLogoUrl(platformLogoUrl(platform))
                .channelKey(channel == null ? "" : clean(channel.getChannelKey()))
                .channelName(channelName)
                .url(sourceUrl)
                .clickUrl(sourceUrl)
                .mobileUrl(sourceUrl)
                .imageUrl(coverUrl(channelItem))
                .rawHeatText(clean(row.getRawHeatText()))
                .rawHeatValue(doubleValue(row.getRawHeatValue()))
                .rankNo(platformRank)
                .heatScore(visibleHeat)
                .heatReason(hotspot == null ? "" : "global_heat_score")
                .platformChannels(List.of(platformChannel))
                .heatEvidence(HotspotItemVO.HeatEvidence.builder()
                        .rankNo(sourceRank)
                        .rawHeatText(clean(row.getRawHeatText()))
                        .rawHeatValue(doubleValue(row.getRawHeatValue()))
                        .metricJson(clean(channelItem.getMetricJson()))
                        .sourceWeight(1D)
                        .heatConfidence(1D)
                        .heatReason(hotspot == null ? "" : "global_heat_score")
                        .heatVersion(DEFAULT_HEAT_VERSION)
                        .build())
                .channelCoverageCount(row.getChannelCount())
                .timeLabel(publishedAt)
                .publishedAt(publishedAt)
                .firstSeenAt(formatTime(channelItem.getFirstSeenTime()))
                .lastSeenAt(formatTime(row.getSnapshotTime()))
                .build();
    }

    HotspotItemVO toChannelItemSnapshot(
            TbInspirationChannelItem channelItem,
            HotspotReadContext context
    ) {
        TbInspirationChannel channel = context.channels().get(channelItem.getChannelId());
        TbInspirationPlatform platform = platform(channel, context);
        String platformKey = platform == null ? "" : clean(platform.getPlatformKey());
        String platformName = platform == null ? platformKey : clean(platform.getPlatformName());
        String channelKey = channel == null ? "" : clean(channel.getChannelKey());
        String channelName = firstNotBlank(channel == null ? "" : channel.getChannelName(), channelKey);
        String title = clean(channelItem.getTitle());
        String clickUrl = firstNotBlank(channelItem.getCanonicalUrl(), channelItem.getSourceUrl());
        Double heatScore = doubleValue(channelItem.getHeatScore());
        return HotspotItemVO.builder()
                .id(null)
                .hotspotKey("channel-item:" + channelItem.getId())
                .channelItemKey(channelItem.getChannelItemKey())
                .keyVersion(DEFAULT_KEY_VERSION)
                .title(title)
                .translatedTitle(title)
                .displayTitle(title)
                .summary(clean(channelItem.getSummary()))
                .source(channelName)
                .platformKey(platformKey)
                .platformName(platformName)
                .platformLogoUrl(platformLogoUrl(platform))
                .channelKey(channelKey)
                .channelName(channelName)
                .sourceHost("")
                .url(clickUrl)
                .clickUrl(clickUrl)
                .mobileUrl(clickUrl)
                .imageUrl(coverUrl(channelItem))
                .tags(List.of())
                .fitLabel("")
                .rawHeatText(clean(channelItem.getCurrentRawHeatText()))
                .rawHeatValue(doubleValue(channelItem.getCurrentRawHeatValue()))
                .rankNo(channelItem.getCurrentRankNo())
                .heatScore(heatScore)
                .sourceWeight(1D)
                .heatConfidence(1D)
                .heatReason("latest_authoritative_channel_snapshot")
                .heatVersion(DEFAULT_HEAT_VERSION)
                .platformChannels(platformChannels(
                        channelItem,
                        channel,
                        platformKey,
                        platformName,
                        platformLogoUrl(platform),
                        channelName
                ))
                .heatEvidence(heatEvidence(channelItem))
                .timeEvidence(timeEvidence(channelItem, null))
                .coverEvidence(coverEvidence(channelItem))
                .cacheStatus(HotspotCacheStatusEnum.FALLBACK.getValue())
                .partial(false)
                .trendStatus(HotspotTrendStatusEnum.UNKNOWN.getValue())
                .channelCoverageCount(1)
                .timeLabel(formatTime(channelItem.getPublishedTime()))
                .publishedAt(formatTime(channelItem.getPublishedTime()))
                .firstSeenAt(formatTime(channelItem.getFirstSeenTime()))
                .lastSeenAt(formatTime(channelItem.getLastSeenTime()))
                .build();
    }

    HotspotItemVO toHotspotItem(
            TbHotspotItem item,
            TbInspirationChannelItem channelItem,
            HotspotReadContext context
    ) {
        TbInspirationChannel channel = channelItem == null
                ? null
                : context.channels().get(channelItem.getChannelId());
        TbInspirationPlatform platform = platform(channel, context);
        String channelKey = channel == null ? "" : clean(channel.getChannelKey());
        String channelName = firstNotBlank(channel == null ? "" : channel.getChannelName(), channelKey);
        String platformKey = platform == null ? "" : clean(platform.getPlatformKey());
        String platformName = platform == null ? platformKey : clean(platform.getPlatformName());
        String clickUrl = channelItem == null
                ? ""
                : firstNotBlank(channelItem.getCanonicalUrl(), channelItem.getSourceUrl());
        Double heatScore = doubleValue(item.getHeatScore());
        String rawHeatText = channelItem == null ? "" : clean(channelItem.getCurrentRawHeatText());
        Double rawHeatValue = channelItem == null ? null : doubleValue(channelItem.getCurrentRawHeatValue());
        return HotspotItemVO.builder()
                .id(item.getId())
                .channelItemId(channelItem == null ? null : channelItem.getId())
                .hotspotKey(firstNotBlank(item.getHotspotKey(), item.getItemFingerprint(), "item:" + item.getId()))
                .channelItemKey(channelItem == null ? "" : channelItem.getChannelItemKey())
                .keyVersion(DEFAULT_KEY_VERSION)
                .title(item.getTitle())
                .translatedTitle(item.getTitle())
                .displayTitle(item.getTitle())
                .summary(item.getSummary())
                .source(channelName)
                .platformKey(platformKey)
                .platformName(platformName)
                .platformLogoUrl(platformLogoUrl(platform))
                .channelKey(channelKey)
                .channelName(channelName)
                .sourceHost("")
                .url(clickUrl)
                .clickUrl(clickUrl)
                .mobileUrl(clickUrl)
                .imageUrl(coverUrl(channelItem))
                .tags(List.of())
                .fitLabel("")
                .rawHeatText(rawHeatText)
                .rawHeatValue(rawHeatValue)
                .rankNo(channelItem == null ? null : channelItem.getCurrentRankNo())
                .heatScore(heatScore)
                .sourceWeight(1D)
                .heatConfidence(1D)
                .heatReason("observation")
                .heatVersion(DEFAULT_HEAT_VERSION)
                .platformChannels(platformChannels(
                        channelItem,
                        channel,
                        platformKey,
                        platformName,
                        platformLogoUrl(platform),
                        channelName
                ))
                .heatEvidence(heatEvidence(channelItem))
                .timeEvidence(timeEvidence(channelItem, item))
                .coverEvidence(coverEvidence(channelItem))
                .fieldCoverage(null)
                .cacheStatus(HotspotCacheStatusEnum.FALLBACK.getValue())
                .partial(false)
                .trendStatus(HotspotTrendStatusEnum.normalizeOrDefault(
                        item.getTrendStatus(),
                        HotspotTrendStatusEnum.UNKNOWN.getValue()
                ))
                .channelCoverageCount(item.getChannelCoverageCount())
                .timeLabel(formatTime(firstTime(
                        channelItem == null ? null : channelItem.getPublishedTime(),
                        item.getLastSeenTime()
                )))
                .publishedAt(formatTime(channelItem == null ? null : channelItem.getPublishedTime()))
                .firstSeenAt(formatTime(item.getFirstSeenTime()))
                .lastSeenAt(formatTime(item.getLastSeenTime()))
                .build();
    }

    List<HotspotDetailChannelOccurrenceVO> toChannelOccurrences(
            List<TbInspirationChannelItem> rows,
            HotspotReadContext context,
            java.util.Comparator<TbInspirationChannelItem> sourceOrder
    ) {
        Map<String, TbInspirationChannelItem> representativeByChannel = new LinkedHashMap<>();
        for (TbInspirationChannelItem row : rows == null ? List.<TbInspirationChannelItem>of() : rows) {
            if (row == null) {
                continue;
            }
            String occurrenceKey = channelOccurrenceKey(row, context);
            TbInspirationChannelItem current = representativeByChannel.get(occurrenceKey);
            if (current == null || sourceOrder.compare(row, current) < 0) {
                representativeByChannel.put(occurrenceKey, row);
            }
        }
        return representativeByChannel.values().stream()
                .map(row -> {
                    TbInspirationChannel channel = context.channels().get(row.getChannelId());
                    TbInspirationPlatform platform = platform(channel, context);
                    String channelKey = channel == null ? "" : clean(channel.getChannelKey());
                    String channelName = firstNotBlank(
                            channel == null ? "" : channel.getChannelName(),
                            channelKey
                    );
                    String channelUrl = firstNotBlank(row.getSourceUrl(), row.getCanonicalUrl());
                    String platformKey = platform == null ? "" : clean(platform.getPlatformKey());
                    String platformName = platform == null ? platformKey : clean(platform.getPlatformName());
                    String contentStatus = sourceContentStatus(row, channel);
                    return HotspotDetailChannelOccurrenceVO.builder()
                            .id(row.getId())
                            .channelId(row.getChannelId())
                            .channelKey(channelKey)
                            .channelName(channelName)
                            .platformKey(platformKey)
                            .platformName(platformName)
                            .platformLogoUrl(platformLogoUrl(platform))
                            .channelItemKey(row.getChannelItemKey())
                            .externalId(row.getExternalId())
                            .channelUrl(channelUrl)
                            .contentAvailable("ready".equals(contentStatus))
                            .contentStatus(contentStatus)
                            .latestRank(row.getCurrentRankNo())
                            .latestRawHotText(clean(row.getCurrentRawHeatText()))
                            .latestRawHotValue(doubleValue(row.getCurrentRawHeatValue()))
                            .heatScore(doubleValue(row.getHeatScore()))
                            .firstSeenAt(formatTime(row.getFirstSeenTime()))
                            .lastSeenAt(formatTime(row.getLastSeenTime()))
                            .build();
                })
                .toList();
    }

    String platformLogoUrl(TbInspirationPlatform platform) {
        if (platform == null) {
            return "";
        }
        if (assetUrlService == null) {
            return firstNotBlank(platform.getLogoSourceUrl(), platform.getLogoStorageKey());
        }
        return assetUrlService.resolve(platform.getLogoSourceUrl(), platform.getLogoStorageKey());
    }

    String sourceLabel(TbInspirationChannel channel, String platformName) {
        String platform = clean(platformName);
        String name = clean(channel == null ? "" : channel.getChannelName());
        if (platform.isBlank()) {
            return name;
        }
        if (name.isBlank() || platform.equals(name)) {
            return platform;
        }
        return platform + " · " + name;
    }

    private String sourceContentStatus(
            TbInspirationChannelItem row,
            TbInspirationChannel channel
    ) {
        var metadata = JsonPayloads.parseJson(clean(row.getMetaJson()).isBlank() ? "{}" : row.getMetaJson());
        String status = metadata == null
                ? ""
                : clean(JsonPayloads.textField(metadata.path("contentEvidence"), "status"));
        String pageUrl = firstNotBlank(row.getCanonicalUrl(), row.getSourceUrl());
        var media = mediaCodec.withEntryPlaybackCandidate(
                mediaCodec.decode(row.getMediaJson(), pageUrl, row.getCoverSourceUrl()),
                channel == null ? "" : channel.getRecommendedInspirationType(),
                pageUrl,
                row.getCoverSourceUrl()
        );
        boolean mediaReadable = OriginalContentReadabilityPolicy.hasReadableMedia(
                media,
                row.getCoverSourceUrl(),
                channel == null ? "" : channel.getRecommendedInspirationType()
        );
        if (channel != null && InspirationContentFacadePolicy.usesFeedContent(
                channel.getSourceKind(),
                channel.getCollectMode()
        )) {
            boolean feedAvailable = InspirationContentFacadePolicy.hasFeedText(
                    row.getContentBody(),
                    row.getContentStorageKey(),
                    row.getTitle(),
                    row.getSummary()
            ) || mediaReadable;
            return InspirationContentFacadePolicy.feedUserStatus(status, feedAvailable);
        }
        boolean bodyReadable = OriginalContentReadabilityPolicy.hasReadableContent(
                row.getContentBody(),
                row.getContentStorageKey(),
                row.getTitle(),
                row.getSummary(),
                row.getAuthor(),
                row.getMetaJson()
        );
        boolean summaryReadable = OriginalContentReadabilityPolicy.hasReadableSocialText(
                channel == null ? "" : channel.getRecommendedInspirationType(),
                row.getSummary(),
                row.getTitle(),
                row.getAuthor()
        );
        boolean trustedInlineContent = mediaReadable || summaryReadable;
        return OriginalContentReadabilityPolicy.userStatus(
                status,
                bodyReadable || trustedInlineContent,
                trustedInlineContent
        );
    }

    private List<HotspotItemVO.PlatformChannel> platformChannels(
            TbInspirationChannelItem channelItem,
            TbInspirationChannel channel,
            String platformKey,
            String platformName,
            String platformLogoUrl,
            String channelName
    ) {
        if (channelItem == null) {
            return List.of();
        }
        String channelKey = channel == null ? "" : clean(channel.getChannelKey());
        return List.of(HotspotItemVO.PlatformChannel.builder()
                .platformKey(platformKey)
                .platformName(platformName)
                .platformLogoUrl(platformLogoUrl)
                .channelKey(channelKey)
                .channelName(channelName)
                .boardKey(channelKey)
                .rankNo(channelItem.getCurrentRankNo())
                .rawHeatText(channelItem.getCurrentRawHeatText())
                .rawHeatValue(doubleValue(channelItem.getCurrentRawHeatValue()))
                .metricType("")
                .metricJson(clean(channelItem.getMetricJson()))
                .publishedAt(formatTime(channelItem.getPublishedTime()))
                .coverUrl(coverUrl(channelItem))
                .heatReason("channel_item")
                .build());
    }

    private HotspotItemVO.HeatEvidence heatEvidence(TbInspirationChannelItem channelItem) {
        return HotspotItemVO.HeatEvidence.builder()
                .rankNo(channelItem == null ? null : channelItem.getCurrentRankNo())
                .rawHeatText(channelItem == null ? "" : channelItem.getCurrentRawHeatText())
                .rawHeatValue(channelItem == null ? null : doubleValue(channelItem.getCurrentRawHeatValue()))
                .metricJson(channelItem == null ? "" : clean(channelItem.getMetricJson()))
                .sourceWeight(1D)
                .heatConfidence(1D)
                .heatReason("channel_item")
                .heatVersion(DEFAULT_HEAT_VERSION)
                .build();
    }

    private HotspotItemVO.TimeEvidence timeEvidence(
            TbInspirationChannelItem channelItem,
            TbHotspotItem item
    ) {
        String publishedAt = formatTime(channelItem == null ? null : channelItem.getPublishedTime());
        String capturedAt = formatTime(item == null ? null : item.getLastSeenTime());
        return HotspotItemVO.TimeEvidence.builder()
                .displayTime(firstNotBlank(publishedAt, capturedAt))
                .displaySource(publishedAt.isBlank() ? "lastSeenAt" : "publishedAt")
                .publishedAt(publishedAt)
                .observedAt(capturedAt)
                .capturedAt(capturedAt)
                .build();
    }

    private HotspotItemVO.CoverEvidence coverEvidence(TbInspirationChannelItem channelItem) {
        String coverUrl = coverUrl(channelItem);
        return HotspotItemVO.CoverEvidence.builder()
                .coverUrl(coverUrl)
                .coverSource("channel_item")
                .coverConfidence(coverUrl.isBlank() ? 0D : 0.8D)
                .coverFallbackReason("")
                .build();
    }

    private String channelOccurrenceKey(
            TbInspirationChannelItem row,
            HotspotReadContext context
    ) {
        if (row.getChannelId() != null && row.getChannelId() > 0) {
            return "channel:" + row.getChannelId();
        }
        TbInspirationChannel channel = context.channels().get(row.getChannelId());
        String channelKey = clean(channel == null ? "" : channel.getChannelKey());
        return channelKey.isBlank() ? "item:" + row.getId() : "channel-key:" + channelKey;
    }

    private TbInspirationPlatform platform(
            TbInspirationChannel channel,
            HotspotReadContext context
    ) {
        return channel == null ? null : context.platforms().get(channel.getPlatformId());
    }

    private String coverUrl(TbInspirationChannelItem channelItem) {
        return channelItem == null
                ? ""
                : firstNotBlank(channelItem.getCoverSourceUrl(), channelItem.getCoverStorageKey());
    }

    private LocalDateTime firstTime(LocalDateTime... values) {
        if (values == null) {
            return null;
        }
        for (LocalDateTime value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private Double doubleValue(BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }

    private String formatTime(LocalDateTime value) {
        return HotspotUtcTimeCodec.format(value);
    }

    private String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            String text = clean(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }
}
