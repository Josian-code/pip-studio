package com.pip.studio.module.inspiration.service.ops;

import com.pip.studio.common.enums.HotspotRateLimitReasonEnum;
import com.pip.studio.common.enums.HotspotRateLimitScopeEnum;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RBucket;
import org.redisson.api.RLock;
import org.redisson.api.RMapCache;
import org.redisson.api.RPermitExpirableSemaphore;
import org.redisson.api.RScript;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 热点限流服务，负责 Redis 短期限流状态，Redis 异常时默认放行以保障底座可用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HotspotRateLimitService {

    /**
     * 全局刷新提交默认冷却秒数。只限制 Command / Job 创建，不限制 GET 查询和 Job 执行。
     */
    private static final long DEFAULT_WORKSPACE_REFRESH_COOLDOWN_SECONDS = 60L;
    /**
     * 单来源刷新提交默认冷却秒数。只限制 Command / Job 创建，不限制实际来源采集执行。
     */
    private static final long DEFAULT_CHANNEL_REFRESH_COOLDOWN_SECONDS = 30L;
    /**
     * 原文预览每分钟默认上限。
     */
    private static final long DEFAULT_ARTICLE_PREVIEW_MINUTE_LIMIT = 10L;
    /**
     * 原文预览每小时默认上限。
     */
    private static final long DEFAULT_ARTICLE_PREVIEW_HOUR_LIMIT = 100L;
    /**
     * 同一用户同一热点 AI 发散默认冷却秒数。
     */
    private static final long DEFAULT_EXPANSION_COOLDOWN_SECONDS = 300L;
    /**
     * Workspace 默认同时生成热点发散任务上限。
     */
    private static final long DEFAULT_EXPANSION_WORKSPACE_ACTIVE_LIMIT = 3L;
    /**
     * Workspace 热点发散并发计数默认保护 TTL，单位秒。
     */
    private static final long DEFAULT_EXPANSION_WORKSPACE_ACTIVE_TTL_SECONDS = 300L;
    /**
     * 正在查看来源的调度提权 TTL，单位秒。
     */
    private static final long DEFAULT_VIEWED_SOURCE_PRIORITY_TTL_SECONDS = 90L;
    /**
     * 单 Workspace 同时处于查看提权状态的来源上限。
     */
    private static final int DEFAULT_VIEWED_SOURCE_ACTIVE_LIMIT = 5;
    /**
     * 单 Workspace 每分钟允许新增的查看提权来源次数。
     */
    private static final long DEFAULT_VIEWED_SOURCE_WINDOW_LIMIT = 20L;
    /**
     * 全局刷新默认并发预算。
     */
    private static final int DEFAULT_REFRESH_GLOBAL_CONCURRENCY = 16;
    /**
     * 单平台默认并发预算。
     */
    private static final int DEFAULT_REFRESH_PLATFORM_CONCURRENCY = 2;
    /**
     * 单域名默认并发预算。
     */
    private static final int DEFAULT_REFRESH_DOMAIN_CONCURRENCY = 4;
    /**
     * 单代理出口默认并发预算。
     */
    private static final int DEFAULT_REFRESH_PROXY_EXIT_CONCURRENCY = 4;
    /**
     * 单 Bridge 实例默认并发预算。
     */
    private static final int DEFAULT_REFRESH_BRIDGE_INSTANCE_CONCURRENCY = 4;
    /**
     * 单 adapter profile 默认并发预算。
     */
    private static final int DEFAULT_REFRESH_ADAPTER_PROFILE_CONCURRENCY = 4;
    /**
     * 全局刷新默认批次大小。
     */
    private static final int DEFAULT_REFRESH_BATCH_SIZE = 1000;
    /**
     * 批次间默认延迟毫秒数。当前同步 Job 不主动 sleep，只把预算写入 envelope。
     */
    private static final long DEFAULT_REFRESH_BATCH_DELAY_MILLIS = 0L;
    /**
     * 全局刷新默认最大运行时间。
     */
    private static final long DEFAULT_REFRESH_MAX_RUN_MILLIS = 900_000L;
    /**
     * 分布式采集并发许可额外租约缓冲，单位秒。
     */
    private static final long REFRESH_PERMIT_LEASE_GRACE_SECONDS = 60L;
    /**
     * 限流 token 前缀，用于排查 Redis 短期限流状态。
     */
    private static final String TOKEN_PREFIX = "hotspot-rate-limit:";
    /**
     * 发散限流未绑定 session 前的占位 token。
     */
    private static final String EXPANSION_PENDING_TOKEN = "pending";
    /**
     * 绑定自己的发散占位且保留原冷却。RBucket 的 CAS 会移除 TTL，
     * setAndKeepTTL 会重新创建过期键，故用同一条 Redis 原子操作校验占位和剩余期限。
     */
    private static final String BIND_EXPANSION_SESSION_SCRIPT = """
            if redis.call('get', KEYS[1]) == ARGV[1] and redis.call('pttl', KEYS[1]) > 0 then
                redis.call('set', KEYS[1], ARGV[2], 'KEEPTTL')
                return 1
            end
            return 0
            """;
    private final ObjectProvider<RedissonClient> redissonClientProvider;
    private HotspotFetchProperties hotspotFetchProperties;
    private InspirationNewsConfigService configService;

    /** 注入用户阅读及发散额度；后台管理员专属入口继续保持独立。 */
    @Autowired
    public void setConfigService(InspirationNewsConfigService service) {
        this.configService = service;
    }

    private long configured(String type, String field, long fallback) {
        return configService == null ? fallback : configService.integer(type, field);
    }

    @Autowired(required = false)
    public void setHotspotFetchProperties(HotspotFetchProperties hotspotFetchProperties) {
        this.hotspotFetchProperties = hotspotFetchProperties;
    }

    /**
     * 获取 Workspace 全局热点刷新提交额度。命中冷却时调用方不应创建 Command / Job。
     *
     * @param workspaceId Workspace ID
     * @return 限流结果，allowed 为 false 时包含冷却秒数和重试时间
     */
    public RateLimitResult acquireWorkspaceRefresh(Long workspaceId) {
        if (workspaceId == null) {
            return RateLimitResult.passed();
        }
        return acquire(
                HotspotRedisKeyPolicy.workspaceRefreshRateLimitKey(workspaceId),
                configured("reading", "workspaceRefreshCooldownSeconds", DEFAULT_WORKSPACE_REFRESH_COOLDOWN_SECONDS)
        );
    }

    /**
     * 获取 Workspace 下单渠道热点刷新提交额度。命中冷却时调用方不应创建 Command / Job。
     *
     * @param workspaceId Workspace ID
     * @param channelKey  渠道 key
     * @return 限流结果，allowed 为 false 时包含冷却秒数和重试时间
     */
    public RateLimitResult acquireChannelRefresh(Long workspaceId, String channelKey) {
        String safeChannelKey = safeKeyPart(channelKey);
        if (workspaceId == null || safeChannelKey.isBlank()) {
            return RateLimitResult.passed();
        }
        return acquire(
                HotspotRedisKeyPolicy.channelRefreshRateLimitKey(workspaceId, channelKey),
                configured("reading", "channelRefreshCooldownSeconds", DEFAULT_CHANNEL_REFRESH_COOLDOWN_SECONDS)
        );
    }

    /**
     * 获取用户原文预览额度。命中限流时调用方不应触发外部网页抓取。
     *
     * @param workspaceId Workspace ID
     * @param userId      用户 ID
     * @return 限流结果
     */
    public RateLimitResult acquireArticlePreview(Long workspaceId, Long userId) {
        if (workspaceId == null || userId == null) {
            return RateLimitResult.passed();
        }
        RateLimitResult minute = acquireCounter(
                HotspotRedisKeyPolicy.articlePreviewMinuteRateLimitKey(workspaceId, userId),
                configured("reading", "articlePreviewMinuteLimit", DEFAULT_ARTICLE_PREVIEW_MINUTE_LIMIT),
                60L
        );
        if (!minute.allowed()) {
            return minute;
        }
        return acquireCounter(
                HotspotRedisKeyPolicy.articlePreviewHourRateLimitKey(workspaceId, userId),
                configured("reading", "articlePreviewHourLimit", DEFAULT_ARTICLE_PREVIEW_HOUR_LIMIT),
                3600L
        );
    }

    /**
     * 预占用户同一热点 AI 发散额度。命中限流时返回冷却窗口和已绑定的 sessionId。
     *
     * @param workspaceId Workspace ID
     * @param userId      用户 ID
     * @param hotspotKey  热点稳定 key
     * @param sessionId   本次发散会话 ID，仅用于占位身份，绑定成功前不向重复请求返回
     * @return 发散限流结果
     */
    public ExpansionRateLimitResult reserveExpansion(Long workspaceId, Long userId, String hotspotKey, String sessionId) {
        String safeHotspotKey = safeKeyPart(hotspotKey);
        if (workspaceId == null || userId == null || safeHotspotKey.isBlank() || clean(sessionId).isBlank()) {
            return ExpansionRateLimitResult.passed();
        }
        long cooldownSeconds = configured("expansion", "cooldownSeconds", DEFAULT_EXPANSION_COOLDOWN_SECONDS);
        String key = HotspotRedisKeyPolicy.expansionRateLimitKey(workspaceId, userId, hotspotKey);
        RedissonClient redissonClient = redissonClient();
        if (redissonClient == null) {
            return ExpansionRateLimitResult.passed();
        }
        try {
            RBucket<String> bucket = redissonClient.getBucket(key);
            boolean acquired = bucket.trySet(EXPANSION_PENDING_TOKEN + ":" + clean(sessionId), cooldownSeconds, TimeUnit.SECONDS);
            if (acquired) {
                ExpansionRateLimitResult workspace = reserveExpansionWorkspaceSlot(workspaceId);
                if (workspace.allowed()) {
                    return ExpansionRateLimitResult.passed();
                }
                try {
                    bucket.compareAndSet(EXPANSION_PENDING_TOKEN + ":" + clean(sessionId), null);
                } catch (Exception ignored) {
                    // 清理失败仍返回额度不足，占位按原冷却自然到期。
                }
                return workspace;
            }
            int remainingSeconds = remainingSeconds(bucket, cooldownSeconds);
            return ExpansionRateLimitResult.blocked(
                    remainingSeconds,
                    existingSessionId(bucket),
                    HotspotRateLimitReasonEnum.SAME_HOTSPOT_COOLDOWN.getValue()
            );
        } catch (Exception ex) {
            log.warn("热点 AI 发散限流 Redis 操作失败，key={}", key, ex);
            return ExpansionRateLimitResult.passed();
        }
    }

    /**
     * 释放 Workspace 热点发散并发计数。Job 完成或失败后调用；Redis 异常时忽略，避免影响 Job 状态收敛。
     *
     * @param workspaceId Workspace ID
     */
    public void releaseExpansionWorkspaceSlot(Long workspaceId) {
        if (workspaceId == null) {
            return;
        }
        String key = HotspotRedisKeyPolicy.expansionWorkspaceActiveRateLimitKey(workspaceId);
        RedissonClient redissonClient = redissonClient();
        if (redissonClient == null) {
            return;
        }
        try {
            RAtomicLong counter = redissonClient.getAtomicLong(key);
            long current = counter.get();
            if (current <= 0L) {
                counter.delete();
                return;
            }
            long next = counter.decrementAndGet();
            if (next <= 0L) {
                counter.delete();
            }
        } catch (Exception ex) {
            log.warn("热点 AI 发散 workspace 并发计数释放失败，key={}", key, ex);
        }
    }

    /**
     * 将已创建的 Redis 发散 session 绑定到限流 key，便于重复点击时返回已有 session。
     *
     * @param workspaceId Workspace ID
     * @param userId      用户 ID
     * @param hotspotKey  热点稳定 key
     * @param sessionId   发散 session ID
     */
    public void bindExpansionSession(Long workspaceId, Long userId, String hotspotKey, String sessionId) {
        String safeHotspotKey = safeKeyPart(hotspotKey);
        String safeSessionId = clean(sessionId);
        if (workspaceId == null || userId == null || safeHotspotKey.isBlank() || safeSessionId.isBlank()) {
            return;
        }
        String key = HotspotRedisKeyPolicy.expansionRateLimitKey(workspaceId, userId, hotspotKey);
        RedissonClient redissonClient = redissonClient();
        if (redissonClient == null) {
            return;
        }
        try {
            redissonClient.getScript().eval(RScript.Mode.READ_WRITE, BIND_EXPANSION_SESSION_SCRIPT,
                    RScript.ReturnType.INTEGER, List.of(key),
                    EXPANSION_PENDING_TOKEN + ":" + safeSessionId, safeSessionId);
        } catch (Exception ex) {
            log.warn("热点 AI 发散限流 session 绑定失败，key={}", key, ex);
        }
    }

    /**
     * 预占用户正在查看来源的短时调度提权额度。该能力是查询体验增强，Redis 不可用时不触发提权，
     * 避免失去跨实例边界后由读请求制造 Job 风暴。
     *
     * @param workspaceId Workspace ID
     * @param channelId   订阅渠道 ID
     * @return 提权额度结果
     */
    public ViewedSourcePriorityResult reserveViewedSourcePriority(Long workspaceId, Long channelId) {
        if (workspaceId == null || channelId == null) {
            return ViewedSourcePriorityResult.skipped("invalid_request");
        }
        RedissonClient redissonClient = redissonClient();
        if (redissonClient == null) {
            return ViewedSourcePriorityResult.skipped("redis_unavailable");
        }
        String lockKey = HotspotRedisKeyPolicy.viewedSourceLockKey(workspaceId);
        RLock lock = redissonClient.getLock(lockKey);
        boolean locked = false;
        try {
            locked = lock != null && lock.tryLock(0L, 5L, TimeUnit.SECONDS);
            if (!locked) {
                return ViewedSourcePriorityResult.skipped("workspace_busy");
            }
            RMapCache<Long, String> activeSources = redissonClient.getMapCache(
                    HotspotRedisKeyPolicy.viewedSourceActiveKey(workspaceId)
            );
            if (activeSources.containsKey(channelId)) {
                return ViewedSourcePriorityResult.skipped("already_active");
            }
            if (activeSources.size() >= DEFAULT_VIEWED_SOURCE_ACTIVE_LIMIT) {
                return ViewedSourcePriorityResult.skipped("workspace_active_limit");
            }
            RateLimitResult window = acquireCounter(
                    HotspotRedisKeyPolicy.viewedSourceWindowRateLimitKey(workspaceId),
                    DEFAULT_VIEWED_SOURCE_WINDOW_LIMIT,
                    60L
            );
            if (!window.allowed()) {
                return ViewedSourcePriorityResult.skipped("workspace_window_limit");
            }
            activeSources.fastPut(
                    channelId,
                    TOKEN_PREFIX + System.nanoTime(),
                    DEFAULT_VIEWED_SOURCE_PRIORITY_TTL_SECONDS,
                    TimeUnit.SECONDS
            );
            return ViewedSourcePriorityResult.reserved(
                    Math.toIntExact(DEFAULT_VIEWED_SOURCE_PRIORITY_TTL_SECONDS)
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return ViewedSourcePriorityResult.skipped("interrupted");
        } catch (Exception ex) {
            log.warn("正在查看来源提权额度 Redis 操作失败，workspaceId={}, channelId={}",
                    workspaceId, channelId, ex);
            return ViewedSourcePriorityResult.skipped("redis_error");
        } finally {
            if (locked && lock != null && lock.isHeldByCurrentThread()) {
                try {
                    lock.unlock();
                } catch (Exception ignored) {
                    // 锁有租约，释放失败时由 Redis 自动过期。
                }
            }
        }
    }

    /**
     * 返回热点全局刷新分层预算。预算本身不触发外部请求，供编排层执行背压和输出 batch envelope。
     *
     * @return 刷新批次预算
     */
    public RefreshBatchBudget refreshBatchBudget() {
        String proxyExitKey = configuredProxyExitKey();
        return new RefreshBatchBudget(
                DEFAULT_REFRESH_GLOBAL_CONCURRENCY,
                DEFAULT_REFRESH_PLATFORM_CONCURRENCY,
                DEFAULT_REFRESH_DOMAIN_CONCURRENCY,
                configuredProxyMaxConcurrency(),
                proxyExitKey,
                DEFAULT_REFRESH_BRIDGE_INSTANCE_CONCURRENCY,
                DEFAULT_REFRESH_ADAPTER_PROFILE_CONCURRENCY,
                DEFAULT_REFRESH_BATCH_SIZE,
                DEFAULT_REFRESH_BATCH_DELAY_MILLIS,
                DEFAULT_REFRESH_MAX_RUN_MILLIS
        );
    }

    /**
     * 非阻塞获取一次渠道采集需要的分层分布式并发许可。任一层没有空闲槽位时释放已取得许可，
     * 调用方应保持 Job 为 queued，等待数据库恢复扫描重新投递。
     *
     * @param platformKey      平台稳定 key
     * @param domain           请求域名
     * @param bridgeInstanceKey Bridge 实例稳定 key
     * @param adapterProfileKey adapter profile 稳定 key
     * @return 采集执行许可
     */
    public RefreshExecutionPermit tryAcquireRefreshExecutionPermit(
            String platformKey,
            String domain,
            String bridgeInstanceKey,
            String adapterProfileKey
    ) {
        RedissonClient redissonClient = redissonClient();
        if (redissonClient == null) {
            return RefreshExecutionPermit.localOnly();
        }
        RefreshBatchBudget budget = refreshBatchBudget();
        long leaseSeconds = Math.max(
                1L,
                TimeUnit.MILLISECONDS.toSeconds(budget.maxRunMillis()) + REFRESH_PERMIT_LEASE_GRACE_SECONDS
        );
        List<RefreshPermitLease> acquiredLeases = new ArrayList<>();
        List<RefreshPermitSpec> specs = refreshPermitSpecs(
                budget,
                platformKey,
                domain,
                budget.proxyExitKey(),
                bridgeInstanceKey,
                adapterProfileKey
        );
        try {
            for (RefreshPermitSpec spec : specs) {
                RPermitExpirableSemaphore semaphore = redissonClient.getPermitExpirableSemaphore(spec.redisKey());
                if (semaphore == null) {
                    releaseRefreshLeases(acquiredLeases);
                    return RefreshExecutionPermit.busy(spec.scope());
                }
                semaphore.trySetPermits(spec.maxConcurrency());
                String permitId = semaphore.tryAcquire(0L, leaseSeconds, TimeUnit.SECONDS);
                if (permitId == null || permitId.isBlank()) {
                    releaseRefreshLeases(acquiredLeases);
                    return RefreshExecutionPermit.busy(spec.scope());
                }
                acquiredLeases.add(new RefreshPermitLease(semaphore, permitId));
            }
            return RefreshExecutionPermit.acquired(acquiredLeases);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            releaseRefreshLeases(acquiredLeases);
            return RefreshExecutionPermit.busy(HotspotRateLimitScopeEnum.REFRESH_GLOBAL_CONCURRENCY.getValue());
        } catch (Exception ex) {
            releaseRefreshLeases(acquiredLeases);
            log.warn("热点采集分层并发许可获取失败，降级为本实例继续执行", ex);
            return RefreshExecutionPermit.localOnly();
        }
    }

    private List<RefreshPermitSpec> refreshPermitSpecs(
            RefreshBatchBudget budget,
            String platformKey,
            String domain,
            String proxyExitKey,
            String bridgeInstanceKey,
            String adapterProfileKey
    ) {
        List<RefreshPermitSpec> specs = new ArrayList<>();
        specs.add(new RefreshPermitSpec(
                HotspotRateLimitScopeEnum.REFRESH_GLOBAL_CONCURRENCY.getValue(),
                HotspotRedisKeyPolicy.refreshGlobalConcurrencyKey(),
                budget.globalConcurrency()
        ));
        appendRefreshPermitSpec(
                specs,
                platformKey,
                HotspotRateLimitScopeEnum.REFRESH_PLATFORM_CONCURRENCY,
                HotspotRedisKeyPolicy.refreshPlatformConcurrencyKey(platformKey),
                budget.platformConcurrency()
        );
        appendRefreshPermitSpec(
                specs,
                domain,
                HotspotRateLimitScopeEnum.REFRESH_DOMAIN_CONCURRENCY,
                HotspotRedisKeyPolicy.refreshDomainConcurrencyKey(domain),
                budget.domainConcurrency()
        );
        appendRefreshPermitSpec(
                specs,
                proxyExitKey,
                HotspotRateLimitScopeEnum.REFRESH_PROXY_EXIT_CONCURRENCY,
                HotspotRedisKeyPolicy.refreshProxyExitConcurrencyKey(proxyExitKey),
                budget.proxyExitConcurrency()
        );
        appendRefreshPermitSpec(
                specs,
                bridgeInstanceKey,
                HotspotRateLimitScopeEnum.REFRESH_BRIDGE_CONCURRENCY,
                HotspotRedisKeyPolicy.refreshBridgeConcurrencyKey(bridgeInstanceKey),
                budget.bridgeInstanceConcurrency()
        );
        appendRefreshPermitSpec(
                specs,
                adapterProfileKey,
                HotspotRateLimitScopeEnum.REFRESH_ADAPTER_CONCURRENCY,
                HotspotRedisKeyPolicy.refreshAdapterConcurrencyKey(adapterProfileKey),
                budget.adapterProfileConcurrency()
        );
        return specs;
    }

    private int configuredProxyMaxConcurrency() {
        if (hotspotFetchProperties == null || configuredProxyExitKey().isBlank()) {
            return DEFAULT_REFRESH_PROXY_EXIT_CONCURRENCY;
        }
        return Math.max(1, hotspotFetchProperties.getProxyMaxConcurrency());
    }

    private String configuredProxyExitKey() {
        if (hotspotFetchProperties == null
                || clean(hotspotFetchProperties.getProxyHost()).isBlank()
                || hotspotFetchProperties.getProxyPort() <= 0
                || hotspotFetchProperties.getProxyPort() > 65535) {
            return "";
        }
        String configuredId = clean(hotspotFetchProperties.getProxyExitId());
        String identity = configuredId.isBlank()
                ? clean(hotspotFetchProperties.getProxyHost()).toLowerCase()
                + ":"
                + hotspotFetchProperties.getProxyPort()
                : configuredId;
        return "proxy-" + shortDigest(identity);
    }

    private String shortDigest(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(
                    digest.digest(clean(value).getBytes(StandardCharsets.UTF_8))
            ).substring(0, 16);
        } catch (Exception ex) {
            throw new IllegalStateException("无法生成代理出口稳定标识", ex);
        }
    }

    private void appendRefreshPermitSpec(
            List<RefreshPermitSpec> specs,
            String scopeKey,
            HotspotRateLimitScopeEnum scope,
            String redisKey,
            int maxConcurrency
    ) {
        if (specs == null || safeKeyPart(scopeKey).isBlank()) {
            return;
        }
        specs.add(new RefreshPermitSpec(scope.getValue(), redisKey, Math.max(1, maxConcurrency)));
    }

    private void releaseRefreshLeases(List<RefreshPermitLease> leases) {
        if (leases == null || leases.isEmpty()) {
            return;
        }
        for (int index = leases.size() - 1; index >= 0; index--) {
            leases.get(index).release();
        }
    }

    private RateLimitResult acquire(String key, long cooldownSeconds) {
        RedissonClient redissonClient = redissonClient();
        if (redissonClient == null || isBlank(key)) {
            return RateLimitResult.passed();
        }
        try {
            RBucket<String> bucket = redissonClient.getBucket(key);
            boolean acquired = bucket.trySet(TOKEN_PREFIX + System.nanoTime(), cooldownSeconds, TimeUnit.SECONDS);
            if (acquired) {
                return RateLimitResult.passed();
            }
            int remainingSeconds = remainingSeconds(bucket, cooldownSeconds);
            return RateLimitResult.blocked(remainingSeconds);
        } catch (Exception ex) {
            log.warn("热点限流 Redis 操作失败，key={}", key, ex);
            return RateLimitResult.passed();
        }
    }

    private RateLimitResult acquireCounter(String key, long limit, long windowSeconds) {
        long safeLimit = positiveOrDefault(limit, limit);
        if (safeLimit <= 0L) {
            return RateLimitResult.passed();
        }
        RedissonClient redissonClient = redissonClient();
        if (redissonClient == null || isBlank(key)) {
            return RateLimitResult.passed();
        }
        try {
            RAtomicLong counter = redissonClient.getAtomicLong(key);
            long current = counter.incrementAndGet();
            if (current == 1L) {
                counter.expire(windowSeconds, TimeUnit.SECONDS);
            }
            if (current <= safeLimit) {
                return RateLimitResult.passed();
            }
            return RateLimitResult.blocked(remainingSeconds(counter, windowSeconds));
        } catch (Exception ex) {
            log.warn("热点计数限流 Redis 操作失败，key={}", key, ex);
            return RateLimitResult.passed();
        }
    }

    private ExpansionRateLimitResult reserveExpansionWorkspaceSlot(Long workspaceId) {
        if (workspaceId == null) {
            return ExpansionRateLimitResult.passed();
        }
        long limit = configured("expansion", "workspaceActiveLimit", DEFAULT_EXPANSION_WORKSPACE_ACTIVE_LIMIT);
        long ttlSeconds = DEFAULT_EXPANSION_WORKSPACE_ACTIVE_TTL_SECONDS;
        String key = HotspotRedisKeyPolicy.expansionWorkspaceActiveRateLimitKey(workspaceId);
        RedissonClient redissonClient = redissonClient();
        if (redissonClient == null || isBlank(key)) {
            return ExpansionRateLimitResult.passed();
        }
        try {
            RAtomicLong counter = redissonClient.getAtomicLong(key);
            long current = counter.incrementAndGet();
            if (current == 1L) {
                counter.expire(ttlSeconds, TimeUnit.SECONDS);
            }
            if (current <= limit) {
                return ExpansionRateLimitResult.passed();
            }
            counter.decrementAndGet();
            return ExpansionRateLimitResult.blocked(
                    remainingSeconds(counter, ttlSeconds),
                    "",
                    HotspotRateLimitReasonEnum.WORKSPACE_GENERATION_CONCURRENCY.getValue()
            );
        } catch (Exception ex) {
            log.warn("热点 AI 发散 workspace 并发限流 Redis 操作失败，key={}", key, ex);
            return ExpansionRateLimitResult.passed();
        }
    }

    private RedissonClient redissonClient() {
        try {
            return redissonClientProvider == null ? null : redissonClientProvider.getIfAvailable();
        } catch (Exception ex) {
            log.warn("获取热点限流 Redis 客户端失败", ex);
            return null;
        }
    }

    private int remainingSeconds(RBucket<String> bucket, long defaultCooldownSeconds) {
        try {
            long ttlMillis = bucket == null ? -1L : bucket.remainTimeToLive();
            if (ttlMillis > 0L) {
                return (int) Math.max(1L, (ttlMillis + 999L) / 1000L);
            }
        } catch (Exception ignored) {
            // TTL 读取失败时返回默认冷却窗口，避免把 Redis 细节暴露给调用方。
        }
        return (int) Math.max(1L, defaultCooldownSeconds);
    }

    private int remainingSeconds(RAtomicLong counter, long defaultCooldownSeconds) {
        try {
            long ttlMillis = counter == null ? -1L : counter.remainTimeToLive();
            if (ttlMillis > 0L) {
                return (int) Math.max(1L, (ttlMillis + 999L) / 1000L);
            }
        } catch (Exception ignored) {
            // TTL 读取失败时返回默认窗口。
        }
        return (int) Math.max(1L, defaultCooldownSeconds);
    }

    private String existingSessionId(RBucket<String> bucket) {
        try {
            String value = clean(bucket == null ? "" : bucket.get());
            return value.equals(EXPANSION_PENDING_TOKEN) || value.startsWith(EXPANSION_PENDING_TOKEN + ":") ? "" : value;
        } catch (Exception ignored) {
            return "";
        }
    }

    private long positiveOrDefault(long value, long fallback) {
        return value > 0L ? value : fallback;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String safeKeyPart(String value) {
        return HotspotRedisKeyPolicy.safeKeyPart(value);
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * 热点限流结果。allowed 为 false 时 cooldownSeconds 和 retryAfterAt 用于前端提示。
     */
    public record RateLimitResult(boolean allowed, int cooldownSeconds, String retryAfterAt) {

        public static RateLimitResult passed() {
            return new RateLimitResult(true, 0, "");
        }

        public static RateLimitResult blocked(int cooldownSeconds) {
            int safeCooldownSeconds = Math.max(1, cooldownSeconds);
            return new RateLimitResult(
                    false,
                    safeCooldownSeconds,
                    LocalDateTime.now().plusSeconds(safeCooldownSeconds).toString()
            );
        }
    }

    /**
     * 用户正在查看来源的短时提权额度结果。
     */
    public record ViewedSourcePriorityResult(boolean reserved, int ttlSeconds, String reason) {

        public static ViewedSourcePriorityResult reserved(int ttlSeconds) {
            return new ViewedSourcePriorityResult(true, Math.max(1, ttlSeconds), "");
        }

        public static ViewedSourcePriorityResult skipped(String reason) {
            return new ViewedSourcePriorityResult(
                    false,
                    0,
                    reason == null ? "" : reason.trim()
            );
        }
    }

    /**
     * 热点全局刷新批次预算。
     */
    public record RefreshBatchBudget(
            int globalConcurrency,
            int platformConcurrency,
            int domainConcurrency,
            int proxyExitConcurrency,
            String proxyExitKey,
            int bridgeInstanceConcurrency,
            int adapterProfileConcurrency,
            int batchSize,
            long batchDelayMillis,
            long maxRunMillis
    ) {

        public Map<String, Object> asMap() {
            Map<String, Object> budget = new LinkedHashMap<>();
            budget.put("globalConcurrency", globalConcurrency);
            budget.put("platformConcurrency", platformConcurrency);
            budget.put("domainConcurrency", domainConcurrency);
            budget.put("proxyExitConcurrency", proxyExitConcurrency);
            budget.put("proxyExitConfigured", proxyExitKey != null && !proxyExitKey.isBlank());
            budget.put("proxyExitKey", proxyExitKey == null ? "" : proxyExitKey);
            budget.put("bridgeInstanceConcurrency", bridgeInstanceConcurrency);
            budget.put("adapterProfileConcurrency", adapterProfileConcurrency);
            budget.put("batchSize", batchSize);
            budget.put("batchDelayMillis", batchDelayMillis);
            budget.put("maxRunMillis", maxRunMillis);
            return budget;
        }
    }

    private record RefreshPermitSpec(String scope, String redisKey, int maxConcurrency) {
    }

    private record RefreshPermitLease(RPermitExpirableSemaphore semaphore, String permitId) {

        private void release() {
            if (semaphore == null || permitId == null || permitId.isBlank()) {
                return;
            }
            try {
                semaphore.tryRelease(permitId);
            } catch (Exception ignored) {
                // 许可带租约，释放失败时由 Redis 自动过期。
            }
        }
    }

    /**
     * 热点渠道采集分层并发许可。
     */
    public static final class RefreshExecutionPermit implements AutoCloseable {

        private final boolean acquired;
        private final String blockedScope;
        private final List<RefreshPermitLease> leases;

        private RefreshExecutionPermit(boolean acquired, String blockedScope, List<RefreshPermitLease> leases) {
            this.acquired = acquired;
            this.blockedScope = blockedScope == null ? "" : blockedScope;
            this.leases = leases == null ? List.of() : List.copyOf(leases);
        }

        public static RefreshExecutionPermit acquired(List<RefreshPermitLease> leases) {
            return new RefreshExecutionPermit(true, "", leases);
        }

        public static RefreshExecutionPermit localOnly() {
            return new RefreshExecutionPermit(true, "", List.of());
        }

        public static RefreshExecutionPermit busy(String blockedScope) {
            return new RefreshExecutionPermit(false, blockedScope, List.of());
        }

        public boolean acquired() {
            return acquired;
        }

        public String blockedScope() {
            return blockedScope;
        }

        @Override
        public void close() {
            for (int index = leases.size() - 1; index >= 0; index--) {
                leases.get(index).release();
            }
        }
    }

    /**
     * 热点 AI 发散限流结果。existingSessionId 用于重复点击时复用正在生成或已完成的临时 session。
     */
    public record ExpansionRateLimitResult(
            boolean allowed,
            int cooldownSeconds,
            String retryAfterAt,
            String existingSessionId,
            String reason
    ) {

        public static ExpansionRateLimitResult passed() {
            return new ExpansionRateLimitResult(true, 0, "", "", "");
        }

        public static ExpansionRateLimitResult blocked(int cooldownSeconds, String existingSessionId) {
            return blocked(cooldownSeconds, existingSessionId, HotspotRateLimitReasonEnum.SAME_HOTSPOT_COOLDOWN.getValue());
        }

        public static ExpansionRateLimitResult blocked(int cooldownSeconds, String existingSessionId, String reason) {
            int safeCooldownSeconds = Math.max(1, cooldownSeconds);
            return new ExpansionRateLimitResult(
                    false,
                    safeCooldownSeconds,
                    LocalDateTime.now().plusSeconds(safeCooldownSeconds).toString(),
                    existingSessionId == null ? "" : existingSessionId.trim(),
                    HotspotRateLimitReasonEnum.normalizeOrDefault(reason, HotspotRateLimitReasonEnum.SAME_HOTSPOT_COOLDOWN.getValue())
            );
        }
    }
}
