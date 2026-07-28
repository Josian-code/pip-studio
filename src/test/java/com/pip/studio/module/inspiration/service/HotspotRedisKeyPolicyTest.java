package com.pip.studio.module.inspiration.service;

import com.pip.studio.config.redis.RedisConstant;
import com.pip.studio.module.inspiration.service.cache.HotspotRedisKeyPolicy;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotRedisKeyPolicyTest {

    @Test
    void buildsRealtimeCacheKeysFromCentralHotspotPrefixes() {
        assertThat(HotspotRedisKeyPolicy.channelLatestKey(" producthunt-today "))
                .isEqualTo(RedisConstant.HOTSPOT_CHANNEL_LATEST + "producthunt-today");
        assertThat(HotspotRedisKeyPolicy.listCacheKey("query-001"))
                .isEqualTo(RedisConstant.HOTSPOT_LIST_CACHE + "query-001");
        assertThat(HotspotRedisKeyPolicy.cacheBuildLockKey("query-001"))
                .isEqualTo(RedisConstant.HOTSPOT_CACHE_BUILD_LOCK + "query-001");
        assertThat(HotspotRedisKeyPolicy.itemDetailKey(101L))
                .isEqualTo(RedisConstant.HOTSPOT_ITEM_CACHE + "id:101");
        assertThat(HotspotRedisKeyPolicy.trendKey("24h", "hotspot:ai"))
                .isEqualTo(RedisConstant.HOTSPOT_TREND_24H + "hotspot:ai");
    }

    @Test
    void buildsArticleExpansionAndSourceLockKeysWithSafeSuffixes() {
        assertThat(HotspotRedisKeyPolicy.articlePublicKey("url-hash"))
                .isEqualTo(RedisConstant.HOTSPOT_ARTICLE_PUBLIC + "url-hash");
        assertThat(HotspotRedisKeyPolicy.articleWorkspaceKey(100L, "url-hash"))
                .isEqualTo(RedisConstant.HOTSPOT_ARTICLE_WORKSPACE + "100:url-hash");
        assertThat(HotspotRedisKeyPolicy.expansionSessionKey(100L, 77L, " Session:ABC "))
                .isEqualTo(RedisConstant.HOTSPOT_EXPANSION_SESSION + "100:77:session-abc");
        assertThat(HotspotRedisKeyPolicy.channelLockKey(" weibo-hot "))
                .isEqualTo(RedisConstant.HOTSPOT_CHANNEL_LOCK + "weibo-hot");
        assertThat(HotspotRedisKeyPolicy.schedulerLockKey(" scheduled-source-scanner:29714880 "))
                .isEqualTo(RedisConstant.HOTSPOT_SCHEDULER_LOCK + "scheduled-source-scanner-29714880");
    }

    @Test
    void buildsRateLimitKeysWithStableSanitization() {
        assertThat(HotspotRedisKeyPolicy.workspaceRefreshRateLimitKey(100L))
                .isEqualTo(RedisConstant.HOTSPOT_RATE_LIMIT_WORKSPACE_REFRESH + "100");
        assertThat(HotspotRedisKeyPolicy.channelRefreshRateLimitKey(100L, " ProductHunt Today "))
                .isEqualTo(RedisConstant.HOTSPOT_RATE_LIMIT_CHANNEL_REFRESH + "100:producthunt-today");
        assertThat(HotspotRedisKeyPolicy.articlePreviewMinuteRateLimitKey(100L, 77L))
                .isEqualTo(RedisConstant.HOTSPOT_RATE_LIMIT_ARTICLE_PREVIEW + "100:77:minute");
        assertThat(HotspotRedisKeyPolicy.articlePreviewHourRateLimitKey(100L, 77L))
                .isEqualTo(RedisConstant.HOTSPOT_RATE_LIMIT_ARTICLE_PREVIEW + "100:77:hour");
        assertThat(HotspotRedisKeyPolicy.expansionRateLimitKey(100L, 77L, "hotspot:openai"))
                .isEqualTo(RedisConstant.HOTSPOT_RATE_LIMIT_EXPANSION + "100:77:hotspot-openai");
        assertThat(HotspotRedisKeyPolicy.expansionWorkspaceActiveRateLimitKey(100L))
                .isEqualTo(RedisConstant.HOTSPOT_RATE_LIMIT_EXPANSION_WORKSPACE_ACTIVE + "100");
        assertThat(HotspotRedisKeyPolicy.viewedSourceActiveKey(100L))
                .isEqualTo(RedisConstant.HOTSPOT_VIEWING_SOURCE_ACTIVE + "100");
        assertThat(HotspotRedisKeyPolicy.viewedSourceLockKey(100L))
                .isEqualTo(RedisConstant.HOTSPOT_VIEWING_SOURCE_LOCK + "100");
        assertThat(HotspotRedisKeyPolicy.viewedSourceWindowRateLimitKey(100L))
                .isEqualTo(RedisConstant.HOTSPOT_RATE_LIMIT_VIEWING_SOURCE + "100");
        assertThat(HotspotRedisKeyPolicy.refreshGlobalConcurrencyKey())
                .isEqualTo(RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_GLOBAL);
        assertThat(HotspotRedisKeyPolicy.refreshPlatformConcurrencyKey("Platform 1"))
                .isEqualTo(RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_PLATFORM + "platform-1");
        assertThat(HotspotRedisKeyPolicy.refreshDomainConcurrencyKey("Example.COM"))
                .isEqualTo(RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_DOMAIN + "example.com");
        assertThat(HotspotRedisKeyPolicy.refreshProxyExitConcurrencyKey("Proxy Exit 1"))
                .isEqualTo(RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_PROXY_EXIT + "proxy-exit-1");
        assertThat(HotspotRedisKeyPolicy.refreshBridgeConcurrencyKey("RSSHub Main"))
                .isEqualTo(RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_BRIDGE + "rsshub-main");
        assertThat(HotspotRedisKeyPolicy.refreshAdapterConcurrencyKey("Douyin Public"))
                .isEqualTo(RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_ADAPTER + "douyin-public");
    }

}
