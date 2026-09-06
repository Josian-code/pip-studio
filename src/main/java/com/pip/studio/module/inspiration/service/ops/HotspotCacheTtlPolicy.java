package com.pip.studio.module.inspiration.service.ops;

import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 热点 Redis 缓存 TTL 策略。集中定义实时榜单、查询缓存、原文短缓存和 AI 临时会话的默认生命周期。
 */
@Component
public class HotspotCacheTtlPolicy {
    private InspirationNewsConfigService configService;

    /** 注入运营缓存参数；既有缓存按原 TTL 到期，新写入使用当前值。 */
    @org.springframework.beans.factory.annotation.Autowired
    public void setConfigService(InspirationNewsConfigService service) {
        this.configService = service;
    }

    private Duration configured(String field, Duration fallback) {
        return configService == null ? fallback : Duration.ofSeconds(configService.integer("reading", field));
    }

    /**
     * Redis JSON 默认短缓存 TTL，单位分钟。
     */
    private static final Duration DEFAULT_JSON_TTL = Duration.ofMinutes(5);
    /**
     * 热点列表聚合缓存 TTL，单位分钟。
     */
    private static final Duration LIST_CACHE_TTL = Duration.ofMinutes(5);
    /**
     * 热点详情实时缓存 TTL，单位分钟。
     */
    private static final Duration ITEM_DETAIL_CACHE_TTL = Duration.ofMinutes(10);
    /**
     * 列表缓存构建锁 TTL，单位秒。
     */
    private static final Duration CACHE_BUILD_LOCK_TTL = Duration.ofSeconds(30);
    /**
     * 单渠道最新榜单缓存 TTL，单位分钟。
     */
    private static final Duration CHANNEL_LATEST_CACHE_TTL = Duration.ofMinutes(15);
    /**
     * 原文预览成功短缓存 TTL，单位分钟。
     */
    private static final Duration ARTICLE_PREVIEW_CACHE_TTL = Duration.ofMinutes(30);
    /**
     * 原文预览失败短缓存 TTL，单位分钟。
     */
    private static final Duration ARTICLE_FAILURE_CACHE_TTL = Duration.ofMinutes(5);
    /**
     * AI 发散临时 session TTL，单位小时。
     */
    private static final Duration EXPANSION_SESSION_TTL = Duration.ofHours(6);

    /**
     * 返回 Redis JSON 默认短缓存 TTL。
     *
     * @return 默认 TTL
     */
    public Duration defaultJsonTtl() {
        return DEFAULT_JSON_TTL;
    }

    /**
     * 返回热点列表聚合缓存 TTL。
     *
     * @return 列表缓存 TTL
     */
    public Duration listCacheTtl() {
        return configured("listCacheSeconds", LIST_CACHE_TTL);
    }

    /**
     * 返回热点详情实时缓存 TTL。
     *
     * @return 详情缓存 TTL
     */
    public Duration itemDetailCacheTtl() {
        return configured("detailCacheSeconds", ITEM_DETAIL_CACHE_TTL);
    }

    /**
     * 返回列表缓存构建锁 TTL。
     *
     * @return 构建锁 TTL
     */
    public Duration cacheBuildLockTtl() {
        return CACHE_BUILD_LOCK_TTL;
    }

    /**
     * 返回单渠道最新榜单缓存 TTL。
     *
     * @return 单渠道最新榜单 TTL
     */
    public Duration channelLatestCacheTtl() {
        return CHANNEL_LATEST_CACHE_TTL;
    }

    /**
     * 返回原文预览成功短缓存 TTL。
     *
     * @return 原文成功缓存 TTL
     */
    public Duration articlePreviewCacheTtl() {
        return configured("articleCacheSeconds", ARTICLE_PREVIEW_CACHE_TTL);
    }

    /**
     * 返回原文预览失败短缓存 TTL。
     *
     * @return 原文失败缓存 TTL
     */
    public Duration articleFailureCacheTtl() {
        return configured("articleFailureCacheSeconds", ARTICLE_FAILURE_CACHE_TTL);
    }

    /**
     * 返回 AI 发散临时 session TTL。
     *
     * @return 发散 session TTL
     */
    public Duration expansionSessionTtl() {
        return EXPANSION_SESSION_TTL;
    }
}
