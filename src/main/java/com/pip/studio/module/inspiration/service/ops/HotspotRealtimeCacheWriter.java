package com.pip.studio.module.inspiration.service.ops;

import com.pip.studio.common.enums.HotspotCacheStatusEnum;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.form.HotspotListForm;
import com.pip.studio.module.inspiration.model.vo.HotspotListVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotLightIndexQueryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 热点实时缓存写入服务，统一 channel latest、公共列表预热和刷新问题 payload 结构。
 */
@Service
public class HotspotRealtimeCacheWriter {

    /**
     * 单渠道最新榜单最多缓存条数。
     */
    private static final int CHANNEL_LATEST_ITEM_LIMIT = 20;

    private final HotspotCacheService cacheService;
    private final HotspotLightIndexQueryService lightIndexQueryService;
    private final HotspotCacheTtlPolicy ttlPolicy;
    private final TbInspirationPlatformMapper platformMapper;

    @Autowired
    public HotspotRealtimeCacheWriter(
            HotspotCacheService cacheService,
            HotspotLightIndexQueryService lightIndexQueryService,
            HotspotCacheTtlPolicy ttlPolicy,
            TbInspirationPlatformMapper platformMapper
    ) {
        this.cacheService = cacheService;
        this.lightIndexQueryService = lightIndexQueryService;
        this.ttlPolicy = ttlPolicy;
        this.platformMapper = platformMapper;
    }

    public HotspotRealtimeCacheWriter(
            HotspotCacheService cacheService,
            HotspotLightIndexQueryService lightIndexQueryService,
            HotspotCacheTtlPolicy ttlPolicy
    ) {
        this(cacheService, lightIndexQueryService, ttlPolicy, null);
    }

    /**
     * 写入单渠道最新榜单 Redis 短缓存。
     *
     * @param channel 渠道配置
     * @param rows    本轮抓取的标准热点条目
     * @return 实际更新的缓存数量
     */
    public int writeChannelLatestCache(TbInspirationChannel channel, List<HotspotFetchedItem> rows) {
        String channelKey = clean(channel == null ? "" : channel.getChannelKey());
        List<Map<String, Object>> items = channelLatestItems(rows);
        if (channelKey.isBlank()) {
            return 0;
        }
        LocalDateTime fetchedAt = LocalDateTime.now();
        TbInspirationPlatform platform = platform(channel);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("channelKey", channelKey);
        payload.put("channelName", clean(channel.getChannelName()));
        payload.put("platformKey", clean(platform == null ? "" : platform.getPlatformKey()));
        payload.put("platformName", clean(platform == null ? "" : platform.getPlatformName()));
        payload.put("platformLogoUrl", platformLogoUrl(platform));
        payload.put("fetchedAt", fetchedAt.toString());
        payload.put("expiresAt", fetchedAt.plus(ttlPolicy.channelLatestCacheTtl()).toString());
        payload.put("itemCount", items.size());
        payload.put("items", items);
        cacheService.setJson(HotspotRedisKeyPolicy.channelLatestKey(channelKey), payload, ttlPolicy.channelLatestCacheTtl());
        return 1;
    }

    /**
     * 预热全局、渠道和平台三个常用热点列表缓存。
     *
     * @param channel 渠道配置
     * @return 实际更新的列表缓存数量
     */
    public int preheatCommonListCaches(TbInspirationChannel channel) {
        if (channel == null || !Boolean.TRUE.equals(channel.getHotlistEnabled())) {
            return 0;
        }
        int updatedCount = 0;
        Set<String> warmedHashes = new LinkedHashSet<>();
        for (HotspotListForm form : commonPreheatForms(channel)) {
            String queryHash = cacheService.listQueryHash(form);
            if (clean(queryHash).isBlank() || !warmedHashes.add(queryHash)) {
                continue;
            }
            if (preheatListCache(form, queryHash)) {
                updatedCount++;
            }
        }
        return updatedCount;
    }

    private boolean preheatListCache(HotspotListForm form, String queryHash) {
        String cacheKey = HotspotRedisKeyPolicy.listCacheKey(queryHash);
        if (hasItems(cacheService.getJson(cacheKey, HotspotListVO.class))) {
            return false;
        }
        String lockKey = HotspotRedisKeyPolicy.cacheBuildLockKey(queryHash);
        if (!cacheService.tryBuildLock(lockKey, ttlPolicy.cacheBuildLockTtl())) {
            return false;
        }
        try {
            if (hasItems(cacheService.getJson(cacheKey, HotspotListVO.class))) {
                return false;
            }
            HotspotListVO payload = lightIndexQueryService.listHotspotsFromPostgres(form);
            if (payload == null) {
                return false;
            }
            boolean empty = payload.getItems() == null || payload.getItems().isEmpty();
            cacheService.setJson(
                    cacheKey,
                    payload.toBuilder()
                            .cacheStatus(empty
                                    ? HotspotCacheStatusEnum.EMPTY.getValue()
                                    : HotspotCacheStatusEnum.FRESH.getValue())
                            .partial(false)
                            .refreshRecommended(false)
                            .build(),
                    ttlPolicy.listCacheTtl()
            );
            return true;
        } finally {
            cacheService.releaseBuildLock(lockKey);
        }
    }

    /**
     * 构造刷新失败、跳过、冷却或限流的标准渠道问题结构。
     *
     * @param channel   渠道配置
     * @param errorCode 错误码或状态码
     * @param message   错误摘要
     * @return 标准渠道问题结构
     */
    public Map<String, Object> channelRefreshIssue(TbInspirationChannel channel, String errorCode, String message) {
        Map<String, Object> issue = new LinkedHashMap<>();
        String channelKey = clean(channel == null ? "" : channel.getChannelKey());
        TbInspirationPlatform platform = platform(channel);
        issue.put("channelKey", channelKey);
        issue.put("channelName", channel == null ? "" : channelLabel(channel));
        issue.put("platformKey", clean(platform == null ? "" : platform.getPlatformKey()));
        issue.put("platformName", clean(platform == null ? "" : platform.getPlatformName()));
        issue.put("platformLogoUrl", platformLogoUrl(platform));
        issue.put("collectMode", clean(channel == null ? "" : channel.getCollectMode()));
        issue.put("collectMode", clean(channel == null ? "" : channel.getCollectMode()));
        issue.put("errorCode", clean(errorCode));
        issue.put("message", clean(message));
        return issue;
    }

    private List<Map<String, Object>> channelLatestItems(List<HotspotFetchedItem> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (HotspotFetchedItem row : rows) {
            if (row == null || clean(row.title()).isBlank()) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("title", clean(row.title()));
            item.put("url", clean(row.url()));
            item.put("mobileUrl", clean(row.mobileUrl()));
            item.put("imageUrl", clean(row.imageUrl()));
            item.put("summary", clean(row.description()));
            item.put("publishedAt", clean(row.publishedAt()));
            item.put("externalId", clean(row.externalId()));
            item.put("rankNo", row.rankNo());
            item.put("rawHeatText", clean(row.rawHeatText()));
            item.put("rawHeatValue", row.rawHeatValue());
            item.put("hot", row.hot());
            item.put("heatSignalType", clean(row.heatSignalType()));
            item.put("heatConfidence", row.heatConfidence());
            item.put("source", clean(row.source()));
            item.put("author", clean(row.author()));
            items.add(item);
            if (items.size() >= CHANNEL_LATEST_ITEM_LIMIT) {
                break;
            }
        }
        return items;
    }

    private List<HotspotListForm> commonPreheatForms(TbInspirationChannel channel) {
        List<HotspotListForm> forms = new ArrayList<>();
        forms.add(new HotspotListForm());
        if (channel != null && channel.getId() != null) {
            HotspotListForm currentFrontendForm = new HotspotListForm();
            currentFrontendForm.setChannelId(channel.getId());
            currentFrontendForm.setPlatformId(channel.getPlatformId());
            currentFrontendForm.setIndustryKey("all");
            forms.add(currentFrontendForm);
        }
        String channelKey = clean(channel == null ? "" : channel.getChannelKey());
        if (!channelKey.isBlank()) {
            HotspotListForm channelForm = new HotspotListForm();
            channelForm.setChannelKey(channelKey);
            forms.add(channelForm);
        }
        TbInspirationPlatform platform = platform(channel);
        String platformKey = clean(platform == null ? "" : platform.getPlatformKey());
        if (!platformKey.isBlank()) {
            HotspotListForm platformForm = new HotspotListForm();
            platformForm.setPlatformKey(platformKey);
            forms.add(platformForm);
        }
        return forms;
    }

    private boolean hasItems(Optional<HotspotListVO> cached) {
        return cached
                .map(HotspotListVO::getItems)
                .filter(items -> !items.isEmpty())
                .isPresent();
    }

    private String channelLabel(TbInspirationChannel channel) {
        String name = clean(channel == null ? "" : channel.getChannelName());
        if (!name.isBlank()) {
            return name;
        }
        return clean(channel == null ? "" : channel.getChannelKey());
    }

    private TbInspirationPlatform platform(TbInspirationChannel channel) {
        if (platformMapper == null || channel == null || channel.getPlatformId() == null) {
            return null;
        }
        return platformMapper.selectById(channel.getPlatformId());
    }

    private String platformLogoUrl(TbInspirationPlatform platform) {
        if (platform == null) {
            return "";
        }
        String sourceUrl = clean(platform.getLogoSourceUrl());
        return sourceUrl.isBlank() ? clean(platform.getLogoStorageKey()) : sourceUrl;
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
