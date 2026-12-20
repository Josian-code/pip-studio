package com.pip.studio.config.redis;

public class RedisConstant {
    /** 运营预览仅保存归一化后的有效行，键按空间、操作者、账号和预览摘要隔离。 */
    public static final String OPERATION_REPORT = "pip-studio:operation:report:";

    /** 灵感单媒体播放凭证；后缀为随机 UUID，TTL 30 分钟，只保存授权定位信息，不存媒体字节。 */
    public static final String INSPIRATION_MEDIA_TICKET = "pip-studio:inspiration:media-ticket:v1:";

    /**
     * 三方应用 token 缓存键前缀。
     */
    public static final String APP_TOKEN = "website:appToken:";

    /**
     * MVP 后台任务队列键前缀。队列消息只保存 taskId，业务事实仍以数据库 Job/TbJob 为准。
     */
    public static final String TASK_QUEUE = "pip-studio:task:queue:";

    /**
     * MVP 后台任务队列集群并发信号量键前缀。结构：task:queue:global-concurrency:{maxConcurrency}，用于多实例共享队列并发槽位。
     */
    public static final String TASK_QUEUE_GLOBAL_CONCURRENCY = "pip-studio:task:queue:global-concurrency:";

    /**
     * MVP 后台任务队列任务组并发信号量键前缀。结构：task:queue:group-concurrency:{group}:{limit}。
     */
    public static final String TASK_QUEUE_GROUP_CONCURRENCY = "pip-studio:task:queue:group-concurrency:";

    /**
     * 平台 Token 密文缓存。后缀包含策略/空间/账号/身份与授权版本，TTL 不超过平台 Token 有效期。
     */
    public static final String PLATFORM_ACCESS_TOKEN = "pip-studio:platform:access-token:v1:";

    /**
     * 平台 Token 刷新锁。后缀与缓存一致，有限租约；只协调刷新，不作为授权或发布幂等事实。
     */
    public static final String PLATFORM_ACCESS_TOKEN_LOCK = "pip-studio:platform:access-token-lock:v1:";

    /**
     * 平台动态字典刷新锁。后缀为 platformKey:sceneKey:dictionaryKey，
     * 只防止同一目标在多实例下重复刷新，不承载字典事实。
     */
    public static final String PLATFORM_DICTIONARY_REFRESH_LOCK =
            "pip-studio:platform:dictionary-refresh-lock:v1:";

    /**
     * 旧贴图完成稿短期交接键前缀。后缀为 workspaceId:operatorUserId:randomId，仅作刷新/多实例恢复，不代替作品事实。
     */
    public static final String CONTENT_LEGACY_GALLERY_HANDOFF = "pip-studio:content:legacy-gallery-handoff:v1:";

    /**
     * 全球热点渠道级采集锁前缀。锁只防止多实例重复抓同一渠道，热点事实仍以 PostgreSQL 为准。
     */
    public static final String HOTSPOT_CHANNEL_LOCK = "pip-studio:hotspot:channel-lock:";

    /**
     * 全球热点调度扫描窗口锁前缀。结构：scheduler-lock:{windowKey}，用于多实例下避免同一窗口重复扫描。
     */
    public static final String HOTSPOT_SCHEDULER_LOCK = "pip-studio:hotspot:scheduler-lock:";

    /**
     * WebSub 回调重放保护键前缀。结构：websub:replay:{subscriptionId}:{payloadDigest}。
     */
    public static final String HOTSPOT_WEBSUB_REPLAY = "pip-studio:hotspot:websub:replay:";

    /**
     * WebSub 有效签名回调分钟限流键前缀。结构：websub:rate:{subscriptionId}:{epochMinute}。
     */
    public static final String HOTSPOT_WEBSUB_RATE_LIMIT = "pip-studio:hotspot:websub:rate:";

    /**
     * 全球热点单渠道最新榜单缓存键前缀。结构：channel-latest:{channelKey}，TTL 1 到 15 分钟，只保存实时榜单缓存，不是最终事实。
     */
    public static final String HOTSPOT_CHANNEL_LATEST = "pip-studio:hotspot:channel-latest:";

    /**
     * 全球热点聚合列表缓存键前缀。结构：list:{queryHash}，TTL 1 到 10 分钟，只保存平台、行业、时间筛选结果缓存，不是最终事实。
     */
    public static final String HOTSPOT_LIST_CACHE = "pip-studio:hotspot:list:";

    /**
     * 全球热点实时详情缓存键前缀。结构：item:{hotspotKey}，TTL 10 到 60 分钟，只保存详情展示缓存，不是最终事实。
     */
    public static final String HOTSPOT_ITEM_CACHE = "pip-studio:hotspot:item:";

    /** 包含时间范围、排名范围和渠道维度的趋势查询短缓存。 */
    public static final String HOTSPOT_TREND_VIEW_CACHE = "pip-studio:hotspot:trend-view:";

    /**
     * 全球热点 6 小时趋势缓存键前缀。结构：trend:6h:{hotspotKey}，TTL 6 到 12 小时，只保存短窗口折线点。
     */
    public static final String HOTSPOT_TREND_6H = "pip-studio:hotspot:trend:6h:";

    /**
     * 全球热点 24 小时趋势缓存键前缀。结构：trend:24h:{hotspotKey}，TTL 24 到 48 小时，只保存短窗口折线点。
     */
    public static final String HOTSPOT_TREND_24H = "pip-studio:hotspot:trend:24h:";

    /**
     * 全球热点 7 天趋势缓存键前缀。结构：trend:7d:{hotspotKey}，TTL 7 到 8 天，只保存短窗口折线点。
     */
    public static final String HOTSPOT_TREND_7D = "pip-studio:hotspot:trend:7d:";

    /**
     * 公开网页原文抽取短缓存键前缀。结构：article:public:{urlHash}，TTL 10 到 60 分钟，不保存完整正文长期事实。
     */
    public static final String HOTSPOT_ARTICLE_PUBLIC = "pip-studio:hotspot:article:public:";

    /**
     * Workspace 私有原文抽取短缓存键前缀。结构：article:workspace:{workspaceId}:{urlHash}，TTL 10 到 60 分钟，不跨租户复用。
     */
    public static final String HOTSPOT_ARTICLE_WORKSPACE = "pip-studio:hotspot:article:workspace:";

    /**
     * 热点 AI 发散临时会话缓存键前缀。结构：expansion:{workspaceId}:{userId}:{sessionId}，TTL 30 分钟到 24 小时，未选择结果不入库。
     */
    public static final String HOTSPOT_EXPANSION_SESSION = "pip-studio:hotspot:expansion:";

    /**
     * 用户 OPML 安全解析后的短期预览。结构：opml-preview:{workspaceId}:{userId}:{token}，默认保存 30 分钟。
     */
    public static final String INSPIRATION_OPML_PREVIEW = "pip-studio:inspiration:opml-preview:";

    /**
     * 系统 RSS 订阅发现临时预览。结构：discovery-preview:{channelId}:{configHash}，默认保存 30 分钟，只缓存轻量样本且不承载业务事实。
     */
    public static final String INSPIRATION_DISCOVERY_PREVIEW = "pip-studio:inspiration:discovery-preview:";

    /**
     * 资讯选题后台高风险变更影响预览。结构：admin-change-preview:{token}，默认保存 10 分钟，只保存脱敏差异、影响摘要和对象版本。
     */
    public static final String INSPIRATION_ADMIN_CHANGE_PREVIEW = "pip-studio:inspiration:admin-change-preview:";

    /**
     * 灵感后台总览聚合快照。结构：admin-overview:v1:{range}:{scope}，TTL 15 秒，不保存管理员权限状态。
     */
    public static final String INSPIRATION_ADMIN_OVERVIEW = "pip-studio:inspiration:admin-overview:v1:";

    /**
     * 灵感后台总览快照构建锁。结构：admin-overview-lock:v1:{range}:{scope}，租约 30 秒，协调多实例回源。
     */
    public static final String INSPIRATION_ADMIN_OVERVIEW_LOCK = "pip-studio:inspiration:admin-overview-lock:v1:";

    /**
     * 已清理订阅条目的短期过期标记。结构：expired-item:{itemId}，仅用于把已知过期深链映射为明确用户状态。
     */
    public static final String INSPIRATION_EXPIRED_ITEM = "pip-studio:inspiration:expired-item:";

    /**
     * 热点列表缓存构建锁键前缀。结构：cache-build-lock:{queryHash}，TTL 秒级，只防止缓存击穿并发构建。
     */
    public static final String HOTSPOT_CACHE_BUILD_LOCK = "pip-studio:hotspot:cache-build-lock:";

    /**
     * Workspace 全局热点刷新限流键前缀。结构：rate-limit:workspace-refresh:{workspaceId}，TTL 按冷却窗口设置，只保存限流状态。
     */
    public static final String HOTSPOT_RATE_LIMIT_WORKSPACE_REFRESH = "pip-studio:hotspot:rate-limit:workspace-refresh:";

    /**
     * Workspace 单渠道热点刷新限流键前缀。结构：rate-limit:channel-refresh:{workspaceId}:{channelKey}，TTL 按冷却窗口设置，只保存限流状态。
     */
    public static final String HOTSPOT_RATE_LIMIT_CHANNEL_REFRESH = "pip-studio:hotspot:rate-limit:channel-refresh:";

    /**
     * 用户原文预览限流键前缀。结构：rate-limit:article-preview:{workspaceId}:{userId}，TTL 按分钟和小时窗口设置，只保存限流状态。
     */
    public static final String HOTSPOT_RATE_LIMIT_ARTICLE_PREVIEW = "pip-studio:hotspot:rate-limit:article-preview:";

    /**
     * 用户热点发散限流键前缀。结构：rate-limit:expansion:{workspaceId}:{userId}:{hotspotKey}，TTL 按发散冷却窗口设置，只保存限流状态。
     */
    public static final String HOTSPOT_RATE_LIMIT_EXPANSION = "pip-studio:hotspot:rate-limit:expansion:";

    /**
     * Workspace 热点发散并发限流键前缀。结构：rate-limit:expansion-active:{workspaceId}，TTL 按发散 Job 超时窗口设置，只保存正在生成的临时并发计数。
     */
    public static final String HOTSPOT_RATE_LIMIT_EXPANSION_WORKSPACE_ACTIVE = "pip-studio:hotspot:rate-limit:expansion-active:";

    /**
     * Workspace 正在查看的订阅来源短期集合。结构：viewing-source:active:{workspaceId}，每个来源独立 TTL。
     */
    public static final String HOTSPOT_VIEWING_SOURCE_ACTIVE = "pip-studio:hotspot:viewing-source:active:";

    /**
     * Workspace 正在查看来源额度的串行化锁。结构：viewing-source:lock:{workspaceId}。
     */
    public static final String HOTSPOT_VIEWING_SOURCE_LOCK = "pip-studio:hotspot:viewing-source:lock:";

    /**
     * Workspace 正在查看来源单位时间限流。结构：rate-limit:viewing-source:{workspaceId}。
     */
    public static final String HOTSPOT_RATE_LIMIT_VIEWING_SOURCE = "pip-studio:hotspot:rate-limit:viewing-source:";

    /**
     * 热点采集全局分布式并发信号量。用于限制所有实例同时执行的渠道采集数量。
     */
    public static final String HOTSPOT_REFRESH_CONCURRENCY_GLOBAL = "pip-studio:hotspot:refresh-concurrency:global";

    /**
     * 热点采集平台级分布式并发信号量前缀。结构：refresh-concurrency:platform:{platformKey}。
     */
    public static final String HOTSPOT_REFRESH_CONCURRENCY_PLATFORM = "pip-studio:hotspot:refresh-concurrency:platform:";

    /**
     * 热点采集域名级分布式并发信号量前缀。结构：refresh-concurrency:domain:{domain}。
     */
    public static final String HOTSPOT_REFRESH_CONCURRENCY_DOMAIN = "pip-studio:hotspot:refresh-concurrency:domain:";

    /**
     * 热点采集代理出口级分布式并发信号量前缀。结构：refresh-concurrency:proxy-exit:{exitKey}。
     */
    public static final String HOTSPOT_REFRESH_CONCURRENCY_PROXY_EXIT = "pip-studio:hotspot:refresh-concurrency:proxy-exit:";

    /**
     * 热点采集 Bridge 实例级分布式并发信号量前缀。结构：refresh-concurrency:bridge:{instanceKey}。
     */
    public static final String HOTSPOT_REFRESH_CONCURRENCY_BRIDGE = "pip-studio:hotspot:refresh-concurrency:bridge:";

    /**
     * 热点采集 adapter profile 级分布式并发信号量前缀。结构：refresh-concurrency:adapter:{profileKey}。
     */
    public static final String HOTSPOT_REFRESH_CONCURRENCY_ADAPTER = "pip-studio:hotspot:refresh-concurrency:adapter:";

    /**
     * 热点外部抓取锁键前缀。结构：fetch-lock:{fetchKey}，TTL 30 秒到 5 分钟，只防止同一路径、桥接路由或 URL 被重复抓取。
     */
    public static final String HOTSPOT_FETCH_LOCK = "pip-studio:hotspot:fetch-lock:";

    /**
     * 热点外部 GET 原始响应短缓存键前缀。结构：raw-response:{requestHash}，只用于同源请求复用，不承载业务事实。
     */
    public static final String HOTSPOT_RAW_RESPONSE_CACHE = "pip-studio:hotspot:raw-response:";

}
