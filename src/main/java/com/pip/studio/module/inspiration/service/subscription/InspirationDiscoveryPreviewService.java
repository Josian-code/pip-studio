package com.pip.studio.module.inspiration.service.subscription;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotCollectModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.config.redis.RedisConstant;
import com.pip.studio.module.external.hotspot.HotspotFetchEvidenceException;
import com.pip.studio.module.external.hotspot.HotspotUpstreamRateLimitException;
import com.pip.studio.module.external.hotspot.HotspotTextSanitizer;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceAuthorDTO;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.model.dto.InspirationDiscoveryPreviewSnapshot;
import com.pip.studio.module.inspiration.model.dto.SocialPostLink;
import com.pip.studio.module.inspiration.model.dto.InspirationSubscriptionItemRow;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionItemVO;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotBuiltinAdapterService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotSourceFetchService;
import com.pip.studio.module.inspiration.service.content.InspirationMediaCodec;
import com.pip.studio.module.inspiration.service.content.OriginalContentReadabilityPolicy;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 订阅发现频道预览服务，已有样本优先，缺失时执行不落库的受限临时抓取。
 */
@Service
@RequiredArgsConstructor
public class InspirationDiscoveryPreviewService {

    /** 订阅发现预览默认条数。 */
    private static final int DEFAULT_PREVIEW_LIMIT = InspirationSubscriptionQueryService.DEFAULT_LIMIT;
    /** 订阅发现预览最大抓取和返回条数。 */
    private static final int MAX_PREVIEW_LIMIT = InspirationSubscriptionQueryService.DEFAULT_LIMIT;
    /** 单条预览最多缓存的媒体数量。 */
    private static final int MAX_PREVIEW_MEDIA = 32;
    /** 订阅发现临时预览缓存时长。 */
    private static final Duration PREVIEW_CACHE_TTL = Duration.ofMinutes(30);
    /** 热榜缺少显式 TopN 时使用的默认榜单容量。 */
    private static final int DEFAULT_SOURCE_TOP_N = 30;
    /** 可以直接预览的目录入口类型。 */
    private static final String EXECUTABLE_ENTRY_TYPE = "executable_channel";
    /** 系统公共来源作用域。 */
    private static final String SYSTEM_SOURCE_SCOPE = "system";
    /** RSS 来源类型。 */
    private static final String RSS_SOURCE_KIND = "rss";
    /** 用户可选择的订阅灵感类型。 */
    private static final Set<String> INSPIRATION_TYPES = Set.of(
            "article", "social", "image", "audio", "video"
    );

    private final InspirationSubscriptionQueryService subscriptionQueryService;
    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationPlatformMapper platformMapper;
    private final HotspotSourceFetchService sourceFetchService;
    private final HotspotBuiltinAdapterService builtinAdapterService;
    private final HotspotCacheService cacheService;
    private final InspirationMediaCodec mediaCodec;
    private final WorkspaceService workspaceService;

    /**
     * 查询订阅发现频道预览。数据库没有公共样本时临时抓取并写入短缓存，不产生数据库事实。
     *
     * @param context   Workspace 请求上下文
     * @param channelId 系统 RSS 渠道 ID
     * @param limit     返回条数，默认一个订阅分页
     * @return 可展示的频道样本
     */
    public List<InspirationSubscriptionItemVO> preview(
            WorkspaceRequestContext context,
            Long channelId,
            Integer limit
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        int safeLimit = clamp(limit);
        TbInspirationChannel channel = requirePreviewChannel(channelId);
        TbInspirationPlatform platform = requirePlatform(channel.getPlatformId());

        List<InspirationSubscriptionItemVO> persisted = subscriptionQueryService.previewChannel(
                safeContext,
                channelId,
                safeLimit
        );
        if (!persisted.isEmpty()) {
            return persisted;
        }

        boolean adapter = HotspotCollectModeEnum.isAdapterValue(channel.getCollectMode());
        String cacheKey = adapter ? cacheKey(channel) : null;
        InspirationDiscoveryPreviewSnapshot snapshot = !adapter ? null : cacheService.getJson(
                cacheKey,
                InspirationDiscoveryPreviewSnapshot.class
        ).orElse(null);
        if (snapshot == null || snapshot.items() == null || snapshot.items().isEmpty()) {
            snapshot = liveSnapshot(safeContext, channel, platform);
            if (adapter) cacheService.setJson(cacheKey, snapshot, PREVIEW_CACHE_TTL);
        }
        InspirationDiscoveryPreviewSnapshot resolvedSnapshot = snapshot;
        return resolvedSnapshot.items().stream()
                .limit(safeLimit)
                .map(item -> subscriptionQueryService.toPreviewVO(
                        safeContext,
                        previewRow(channel, platform, resolvedSnapshot.fetchedAt(), item)
                ))
                .toList();
    }

    private InspirationDiscoveryPreviewSnapshot liveSnapshot(
            WorkspaceRequestContext context,
            TbInspirationChannel channel,
            TbInspirationPlatform platform
    ) {
        HotspotFetchChannelDTO fetchChannel = fetchChannel(channel, platform);
        HotspotFetchResult result;
        try {
            if (HotspotCollectModeEnum.isAdapterValue(channel.getCollectMode())) {
                if (!builtinAdapterService.supports(channel.getAdapterCode())) {
                    throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "订阅频道采集适配器正在维护中");
                }
                result = builtinAdapterService.fetchResult(channel.getAdapterCode(), fetchChannel, MAX_PREVIEW_LIMIT);
            } else {
                result = sourceFetchService.previewResult(context, fetchChannel, MAX_PREVIEW_LIMIT);
            }
        } catch (HotspotUpstreamRateLimitException ex) {
            throw new BusinessException(
                    Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                    "频道上游请求过于频繁，请稍后重试",
                    ex
            );
        } catch (HotspotFetchEvidenceException ex) {
            String message = ex.statusCode() >= 500
                    ? "频道上游服务暂时不可用，请稍后重试"
                    : "频道暂时无法预览，请稍后重试";
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, message, ex);
        }
        List<InspirationDiscoveryPreviewSnapshot.Item> items = result == null || result.items() == null
                ? List.of()
                : result.items().stream()
                .filter(this::isPreviewable)
                .limit(MAX_PREVIEW_LIMIT)
                .map(item -> snapshotItem(channel, item))
                .toList();
        if (items.isEmpty()) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_EMPTY_RESULT);
        }
        return new InspirationDiscoveryPreviewSnapshot(clean(result.fetchedAt()), items);
    }

    private InspirationDiscoveryPreviewSnapshot.Item snapshotItem(
            TbInspirationChannel channel,
            HotspotFetchedItem item
    ) {
        String sourceUrl = firstNotBlank(item.clickUrl(), item.finalUrl(), item.url(), item.canonicalUrl());
        String canonicalUrl = firstNotBlank(item.canonicalUrl(), item.finalUrl(), item.url(), sourceUrl);
        String author = firstNotBlank(
                item.author(),
                item.authors().stream()
                        .map(HotspotSourceAuthorDTO::name)
                        .filter(value -> !clean(value).isBlank())
                        .findFirst()
                        .orElse("")
        );
        double rawHeatValue = item.rawHeatValue() > 0D ? item.rawHeatValue() : item.hot();
        List<HotspotSourceMediaDTO> media = item.media().stream()
                .filter(value -> value != null && !clean(value.sourceUrl()).isBlank())
                .limit(MAX_PREVIEW_MEDIA)
                .toList();
        boolean textContentAvailable = HotspotTextSanitizer.hasMeaningfulBody(
                item.contentBody(),
                item.title(),
                item.description(),
                author,
                false
        );
        boolean mediaContentAvailable = OriginalContentReadabilityPolicy.hasReadableSourceMedia(
                item.media(),
                item.imageUrl(),
                channel == null ? "" : channel.getRecommendedInspirationType()
        );
        return new InspirationDiscoveryPreviewSnapshot.Item(
                clean(item.title()),
                clean(item.description()),
                author,
                clean(item.language()),
                sourceUrl,
                canonicalUrl,
                clean(item.imageUrl()),
                clean(item.coverSource()),
                clean(item.publishedAt()),
                clean(item.sourceUpdatedAt()),
                firstNotBlank(item.capturedAt(), item.observedAt()),
                item.publishedAtConfidence() >= 0.5D,
                clean(item.rawHeatText()),
                Math.max(0D, rawHeatValue),
                validJson(item.metricJson(), "{}"),
                textContentAvailable || mediaContentAvailable,
                media,
                SocialPostLink.fromHtml(item.contentBody(), sourceUrl)
        );
    }

    private InspirationSubscriptionItemRow previewRow(
            TbInspirationChannel channel,
            TbInspirationPlatform platform,
            String fetchedAt,
            InspirationDiscoveryPreviewSnapshot.Item item
    ) {
        LocalDateTime fetchedTime = parseTime(firstNotBlank(item.capturedAt(), fetchedAt));
        LocalDateTime publishedTime = parseTime(item.publishedAt());
        String pageUrl = firstNotBlank(item.canonicalUrl(), item.sourceUrl());
        InspirationSubscriptionItemRow row = new InspirationSubscriptionItemRow();
        row.setItemId(null);
        row.setItemWorkspaceId(null);
        row.setChannelId(channel.getId());
        row.setChannelKey(clean(channel.getChannelKey()));
        row.setChannelName(clean(channel.getChannelName()));
        row.setInspirationType(inspirationType(channel));
        row.setPlatformKey(clean(platform.getPlatformKey()));
        row.setPlatformName(clean(platform.getPlatformName()));
        row.setPlatformLogoSourceUrl(clean(platform.getLogoSourceUrl()));
        row.setPlatformLogoStorageKey(clean(platform.getLogoStorageKey()));
        row.setTitle(clean(item.title()));
        row.setSummary(clean(item.summary()));
        row.setPostLinks(item.postLinks());
        row.setContentAvailable(item.contentAvailable());
        row.setContentSizeBytes(item.contentAvailable() ? 1L : 0L);
        row.setAuthor(clean(item.author()));
        row.setContentLanguage(clean(item.contentLanguage()));
        row.setSourceUrl(clean(item.sourceUrl()));
        row.setCanonicalUrl(clean(item.canonicalUrl()));
        row.setCoverSourceUrl(clean(item.coverSourceUrl()));
        row.setCoverStorageKey("");
        row.setMediaJson(mediaCodec.encodeSourceMedia(
                item.media(),
                item.coverSourceUrl(),
                item.coverSource(),
                pageUrl
        ));
        row.setMetaJson("{}");
        row.setIndustryJson("[]");
        row.setHeatAvailable(item.rawHeatValue() > 0D || !clean(item.rawHeatText()).isBlank());
        row.setRawHeatText(clean(item.rawHeatText()));
        row.setRawHeatValue(BigDecimal.valueOf(Math.max(0D, item.rawHeatValue())));
        row.setMetricJson(validJson(item.metricJson(), "{}"));
        row.setPublishedTime(publishedTime);
        row.setSourceUpdatedTime(parseTime(item.sourceUpdatedAt()));
        row.setPublishedTimeReliable(item.publishedTimeReliable());
        row.setFeedTime(publishedTime == null ? fetchedTime : publishedTime);
        row.setLastSeenTime(fetchedTime);
        row.setUnread(false);
        return row;
    }

    private HotspotFetchChannelDTO fetchChannel(
            TbInspirationChannel channel,
            TbInspirationPlatform platform
    ) {
        JsonNode config = JsonPayloads.parseJson(channel.getConfigJson());
        JsonNode requestConfig = config == null ? null : config.get("requestConfig");
        JsonNode effectiveRequestConfig = requestConfig != null && requestConfig.isObject()
                ? requestConfig
                : config;
        ObjectNode runtimeConfig = JsonPayloads.objectNode();
        if (effectiveRequestConfig != null && effectiveRequestConfig.isObject()) {
            effectiveRequestConfig.fields().forEachRemaining(entry -> runtimeConfig.set(entry.getKey(), entry.getValue()));
        }
        String recommendedType = inspirationType(channel);
        return new HotspotFetchChannelDTO(
                clean(channel.getChannelKey()),
                firstNotBlank(channel.getChannelName(), channel.getChannelKey()),
                clean(channel.getCollectMode()),
                clean(channel.getHomeUrl()),
                JsonPayloads.toJsonString(runtimeConfig),
                firstNotBlank(text(config, "platformKey"), platform.getPlatformKey()),
                firstNotBlank(text(config, "boardKey"), channel.getChannelKey()),
                firstNotBlank(
                        text(config, "collectionMode"),
                        Boolean.TRUE.equals(channel.getHotlistEnabled())
                                ? HotspotFetchedItem.COLLECTION_MODE_HOT_LIST
                                : "subscription"
                ),
                text(config, "timeWindow"),
                firstNotBlank(channel.getRegionOverride(), nestedText(config, "channelOverrides", "region")),
                firstNotBlank(channel.getLanguageOverride(), nestedText(config, "channelOverrides", "language")),
                firstNotBlank(text(config, "mediaType"), recommendedType),
                positiveInt(config, "sourceTopN", positiveInt(config, "topN", DEFAULT_SOURCE_TOP_N)),
                firstNotBlank(channel.getTimezoneOverride(), text(config, "sourceTimezone")),
                channel.getId(),
                clean(channel.getSourceKind()),
                Boolean.TRUE.equals(channel.getHotlistEnabled()),
                true,
                recommendedType
        );
    }

    private TbInspirationChannel requirePreviewChannel(Long channelId) {
        if (channelId == null || channelId <= 0L) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        TbInspirationChannel channel = channelMapper.selectById(channelId);
        InspirationSubscriptionAvailabilityPolicy.Availability availability =
                InspirationSubscriptionAvailabilityPolicy.evaluate(channel);
        if (channel == null
                || !SYSTEM_SOURCE_SCOPE.equals(clean(channel.getSourceScope()).toLowerCase(Locale.ROOT))
                || !RSS_SOURCE_KIND.equals(clean(channel.getSourceKind()).toLowerCase(Locale.ROOT))
                || !Boolean.TRUE.equals(channel.getSubscriptionCatalogVisible())
                || !EXECUTABLE_ENTRY_TYPE.equals(clean(channel.getEntryType()))
                || !availability.available()) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "该订阅频道正在维护中，暂时无法预览");
        }
        return channel;
    }

    private TbInspirationPlatform requirePlatform(Long platformId) {
        TbInspirationPlatform platform = platformId == null ? null : platformMapper.selectById(platformId);
        if (platform == null || !Boolean.TRUE.equals(platform.getCatalogVisible())) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        return platform;
    }

    private WorkspaceRequestContext requireContext(WorkspaceRequestContext context) {
        if (context == null
                || context.getWorkspaceId() == null
                || context.getOperatorUserId() == null
                || !workspaceService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        return context;
    }

    private String cacheKey(TbInspirationChannel channel) {
        Map<String, Object> identity = new LinkedHashMap<>();
        identity.put("limit", MAX_PREVIEW_LIMIT);
        identity.put("channelId", channel.getId());
        identity.put("configHash", clean(channel.getConfigHash()));
        identity.put("configJson", validJson(channel.getConfigJson(), "{}"));
        identity.put("collectMode", clean(channel.getCollectMode()));
        identity.put("adapterCode", clean(channel.getAdapterCode()));
        identity.put("recommendedType", inspirationType(channel));
        String hash = cacheService.queryHash(identity);
        return RedisConstant.INSPIRATION_DISCOVERY_PREVIEW
                + channel.getId()
                + ":"
                + (hash.isBlank() ? "default" : hash);
    }

    private boolean isPreviewable(HotspotFetchedItem item) {
        return item != null
                && !clean(item.title()).isBlank()
                && HotspotFetchedItem.SOURCE_LIFECYCLE_ACTIVE.equals(clean(item.sourceLifecycle()));
    }

    private String inspirationType(TbInspirationChannel channel) {
        String type = clean(channel == null ? "" : channel.getRecommendedInspirationType()).toLowerCase(Locale.ROOT);
        return INSPIRATION_TYPES.contains(type) ? type : "article";
    }

    private int clamp(Integer limit) {
        return Math.max(1, Math.min(limit == null ? DEFAULT_PREVIEW_LIMIT : limit, MAX_PREVIEW_LIMIT));
    }

    private int positiveInt(JsonNode root, String field, int fallback) {
        int value = root == null ? fallback : root.path(field).asInt(fallback);
        return value > 0 ? value : fallback;
    }

    private String text(JsonNode root, String field) {
        return clean(root == null ? "" : root.path(field).asText(""));
    }

    private String nestedText(JsonNode root, String objectField, String field) {
        return clean(root == null ? "" : root.path(objectField).path(field).asText(""));
    }

    private LocalDateTime parseTime(String value) {
        String text = clean(value);
        if (text.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.ofInstant(Instant.parse(text), ZoneOffset.UTC);
        } catch (Exception ignored) {
            try {
                return LocalDateTime.ofInstant(OffsetDateTime.parse(text).toInstant(), ZoneOffset.UTC);
            } catch (Exception ignoredAgain) {
                try {
                    return LocalDateTime.parse(text);
                } catch (Exception ignoredLegacyValue) {
                    return null;
                }
            }
        }
    }

    private String validJson(String value, String fallback) {
        String text = clean(value);
        if (text.isBlank()) {
            return fallback;
        }
        JsonNode parsed = JsonPayloads.parseJson(text);
        return parsed == null || parsed.isMissingNode() || parsed.isNull() ? fallback : text;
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
        return value == null ? "" : value.trim();
    }
}
