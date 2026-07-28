package com.pip.studio.module.inspiration.service.cache;

import com.pip.studio.common.enums.HotspotTimeRangeEnum;
import com.pip.studio.config.redis.RedisConstant;

import java.util.Locale;

/**
 * 热点 Redis key 组合策略。Redis 前缀仍由 RedisConstant 统一定义，本类只负责热点业务后缀规范化和完整 key 拼装。
 */
public final class HotspotRedisKeyPolicy {

    private HotspotRedisKeyPolicy() {
    }

    /**
     * 单渠道最新榜单缓存 key。
     *
     * @param channelKey 渠道 key
     * @return Redis key
     */
    public static String channelLatestKey(String channelKey) {
        return RedisConstant.HOTSPOT_CHANNEL_LATEST + clean(channelKey);
    }

    /**
     * 热点列表缓存 key。
     *
     * @param queryHash 查询 hash
     * @return Redis key
     */
    public static String listCacheKey(String queryHash) {
        return RedisConstant.HOTSPOT_LIST_CACHE + clean(queryHash);
    }

    /**
     * 热点列表缓存构建锁 key。
     *
     * @param queryHash 查询 hash
     * @return Redis key
     */
    public static String cacheBuildLockKey(String queryHash) {
        return RedisConstant.HOTSPOT_CACHE_BUILD_LOCK + clean(queryHash);
    }

    /**
     * 热点详情缓存 key。
     *
     * @param itemId 热点条目 ID
     * @return Redis key
     */
    public static String itemDetailKey(Long itemId) {
        return RedisConstant.HOTSPOT_ITEM_CACHE + "id:" + (itemId == null ? "" : itemId);
    }

    /**
     * 热点短窗口趋势 key。
     *
     * @param timeRange  时间范围
     * @param hotspotKey 热点稳定 key
     * @return Redis key
     */
    public static String trendKey(String timeRange, String hotspotKey) {
        return HotspotTimeRangeEnum.trendRedisKeyPrefix(timeRange) + clean(hotspotKey);
    }

    /**
     * 渠道级采集锁 key。
     *
     * @param channelKey 渠道 key
     * @return Redis key
     */
    public static String channelLockKey(String channelKey) {
        return RedisConstant.HOTSPOT_CHANNEL_LOCK + clean(channelKey);
    }

    /**
     * 调度扫描窗口锁 key。
     *
     * @param windowKey 调度窗口 key
     * @return Redis key
     */
    public static String schedulerLockKey(String windowKey) {
        return RedisConstant.HOTSPOT_SCHEDULER_LOCK + safeKeyPart(windowKey);
    }

    /**
     * WebSub 回调重放保护 key。
     *
     * @param subscriptionId WebSub 技术状态 ID
     * @param payloadDigest  已验证回调载荷摘要
     * @return Redis key
     */
    public static String webSubReplayKey(Long subscriptionId, String payloadDigest) {
        return RedisConstant.HOTSPOT_WEBSUB_REPLAY
                + (subscriptionId == null ? "" : subscriptionId)
                + ":"
                + safeKeyPart(payloadDigest);
    }

    /**
     * WebSub 有效签名回调分钟限流 key。
     *
     * @param subscriptionId WebSub 技术状态 ID
     * @param epochMinute    UTC 分钟窗口
     * @return Redis key
     */
    public static String webSubRateLimitKey(Long subscriptionId, long epochMinute) {
        return RedisConstant.HOTSPOT_WEBSUB_RATE_LIMIT
                + (subscriptionId == null ? "" : subscriptionId)
                + ":"
                + epochMinute;
    }

    /**
     * 公开原文预览短缓存 key。
     *
     * @param urlHash URL hash
     * @return Redis key
     */
    public static String articlePublicKey(String urlHash) {
        return RedisConstant.HOTSPOT_ARTICLE_PUBLIC + clean(urlHash);
    }

    /**
     * Workspace 私有原文预览短缓存 key。
     *
     * @param workspaceId Workspace ID
     * @param urlHash     URL hash
     * @return Redis key
     */
    public static String articleWorkspaceKey(Long workspaceId, String urlHash) {
        return RedisConstant.HOTSPOT_ARTICLE_WORKSPACE + (workspaceId == null ? "" : workspaceId) + ":" + clean(urlHash);
    }

    /**
     * 热点 AI 发散临时 session key。
     *
     * @param workspaceId Workspace ID
     * @param userId      用户 ID
     * @param sessionId   session ID
     * @return Redis key
     */
    public static String expansionSessionKey(Long workspaceId, Long userId, String sessionId) {
        return RedisConstant.HOTSPOT_EXPANSION_SESSION
                + (workspaceId == null ? "" : workspaceId)
                + ":"
                + (userId == null ? "" : userId)
                + ":"
                + safeKeyPart(sessionId);
    }

    /**
     * Workspace 全局刷新提交限流 key。
     *
     * @param workspaceId Workspace ID
     * @return Redis key
     */
    public static String workspaceRefreshRateLimitKey(Long workspaceId) {
        return RedisConstant.HOTSPOT_RATE_LIMIT_WORKSPACE_REFRESH + (workspaceId == null ? "" : workspaceId);
    }

    /**
     * Workspace 单渠道刷新提交限流 key。
     *
     * @param workspaceId Workspace ID
     * @param channelKey  渠道 key
     * @return Redis key
     */
    public static String channelRefreshRateLimitKey(Long workspaceId, String channelKey) {
        return RedisConstant.HOTSPOT_RATE_LIMIT_CHANNEL_REFRESH
                + (workspaceId == null ? "" : workspaceId)
                + ":"
                + safeKeyPart(channelKey);
    }

    /**
     * 原文预览分钟限流 key。
     *
     * @param workspaceId Workspace ID
     * @param userId      用户 ID
     * @return Redis key
     */
    public static String articlePreviewMinuteRateLimitKey(Long workspaceId, Long userId) {
        return articlePreviewBaseKey(workspaceId, userId) + ":minute";
    }

    /**
     * 原文预览小时限流 key。
     *
     * @param workspaceId Workspace ID
     * @param userId      用户 ID
     * @return Redis key
     */
    public static String articlePreviewHourRateLimitKey(Long workspaceId, Long userId) {
        return articlePreviewBaseKey(workspaceId, userId) + ":hour";
    }

    /**
     * 用户同热点 AI 发散限流 key。
     *
     * @param workspaceId Workspace ID
     * @param userId      用户 ID
     * @param hotspotKey  热点稳定 key
     * @return Redis key
     */
    public static String expansionRateLimitKey(Long workspaceId, Long userId, String hotspotKey) {
        return RedisConstant.HOTSPOT_RATE_LIMIT_EXPANSION
                + (workspaceId == null ? "" : workspaceId)
                + ":"
                + (userId == null ? "" : userId)
                + ":"
                + safeKeyPart(hotspotKey);
    }

    /**
     * Workspace AI 发散并发限流 key。
     *
     * @param workspaceId Workspace ID
     * @return Redis key
     */
    public static String expansionWorkspaceActiveRateLimitKey(Long workspaceId) {
        return RedisConstant.HOTSPOT_RATE_LIMIT_EXPANSION_WORKSPACE_ACTIVE + (workspaceId == null ? "" : workspaceId);
    }

    /**
     * Workspace 正在查看的订阅来源集合 key。
     *
     * @param workspaceId Workspace ID
     * @return Redis key
     */
    public static String viewedSourceActiveKey(Long workspaceId) {
        return RedisConstant.HOTSPOT_VIEWING_SOURCE_ACTIVE + (workspaceId == null ? "" : workspaceId);
    }

    /**
     * Workspace 正在查看来源额度锁 key。
     *
     * @param workspaceId Workspace ID
     * @return Redis key
     */
    public static String viewedSourceLockKey(Long workspaceId) {
        return RedisConstant.HOTSPOT_VIEWING_SOURCE_LOCK + (workspaceId == null ? "" : workspaceId);
    }

    /**
     * Workspace 正在查看来源时间窗限流 key。
     *
     * @param workspaceId Workspace ID
     * @return Redis key
     */
    public static String viewedSourceWindowRateLimitKey(Long workspaceId) {
        return RedisConstant.HOTSPOT_RATE_LIMIT_VIEWING_SOURCE + (workspaceId == null ? "" : workspaceId);
    }

    /**
     * 热点采集全局并发信号量 key。
     *
     * @return Redis key
     */
    public static String refreshGlobalConcurrencyKey() {
        return RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_GLOBAL;
    }

    /**
     * 热点采集平台并发信号量 key。
     *
     * @param platformKey 平台稳定 key
     * @return Redis key
     */
    public static String refreshPlatformConcurrencyKey(String platformKey) {
        return RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_PLATFORM + safeKeyPart(platformKey);
    }

    /**
     * 热点采集域名并发信号量 key。
     *
     * @param domain 请求域名
     * @return Redis key
     */
    public static String refreshDomainConcurrencyKey(String domain) {
        return RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_DOMAIN + safeKeyPart(domain);
    }

    /**
     * 热点采集代理出口并发信号量 key。
     *
     * @param proxyExitKey 脱敏代理出口稳定 key
     * @return Redis key
     */
    public static String refreshProxyExitConcurrencyKey(String proxyExitKey) {
        return RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_PROXY_EXIT + safeKeyPart(proxyExitKey);
    }

    /**
     * 热点采集 Bridge 实例并发信号量 key。
     *
     * @param instanceKey Bridge 实例稳定 key
     * @return Redis key
     */
    public static String refreshBridgeConcurrencyKey(String instanceKey) {
        return RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_BRIDGE + safeKeyPart(instanceKey);
    }

    /**
     * 热点采集 adapter profile 并发信号量 key。
     *
     * @param profileKey adapter profile 稳定 key
     * @return Redis key
     */
    public static String refreshAdapterConcurrencyKey(String profileKey) {
        return RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_ADAPTER + safeKeyPart(profileKey);
    }

    private static String articlePreviewBaseKey(Long workspaceId, Long userId) {
        return RedisConstant.HOTSPOT_RATE_LIMIT_ARTICLE_PREVIEW
                + (workspaceId == null ? "" : workspaceId)
                + ":"
                + (userId == null ? "" : userId);
    }

    public static String safeKeyPart(String value) {
        String text = clean(value).toLowerCase(Locale.ROOT);
        return text.replaceAll("[^a-z0-9._-]", "-").replaceAll("-+", "-");
    }

    private static String clean(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
