package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.config.redis.RedisConstant;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBucket;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 热点外部请求原始响应短缓存。缓存仅减少同源 Feed / GET 请求，不替代数据库事实。
 */
@Slf4j
@Component
class HotspotRawResponseCache {

    /**
     * 原始响应短缓存固定有效期，单位秒；该技术参数不属于环境配置或业务配置。
     */
    private static final int CACHE_TTL_SECONDS = 20;
    /**
     * 跨实例请求合并锁等待时间，单位秒。未在短时间内取得锁时只重读一次缓存，不无限阻塞 Worker。
     */
    private static final int DISTRIBUTED_LOCK_WAIT_SECONDS = 3;
    /**
     * 跨实例请求合并锁租约，单位秒。真实 HTTP 请求均受统一超时控制，租约只用于故障自动释放。
     */
    private static final int DISTRIBUTED_LOCK_LEASE_SECONDS = 30;
    /**
     * 同实例 follower 等待 leader 的最大时间，单位秒，避免异常 loader 永久阻塞后续任务。
     */
    private static final int LOCAL_SINGLEFLIGHT_WAIT_SECONDS = 90;

    private final ObjectMapper objectMapper;
    private final ObjectProvider<RedissonClient> redissonClientProvider;
    private final ConcurrentHashMap<String, CompletableFuture<HotspotConfiguredRequest.Response>> inFlight =
            new ConcurrentHashMap<>();

    @Autowired
    public HotspotRawResponseCache(
            ObjectMapper objectMapper,
            ObjectProvider<RedissonClient> redissonClientProvider
    ) {
        this.objectMapper = objectMapper;
        this.redissonClientProvider = redissonClientProvider;
    }

    /**
     * 优先读取原始响应短缓存，未命中或 Redis 不可用时执行真实请求并回填成功响应。
     *
     * @param request 请求描述
     * @param loader  真实请求加载器
     * @return HTTP 原始响应
     */
    public HotspotConfiguredRequest.Response getOrLoad(
            HotspotConfiguredRequest request,
            Supplier<HotspotConfiguredRequest.Response> loader
    ) {
        HotspotConfiguredRequest safeRequest = request == null
                ? HotspotConfiguredRequest.get("", "")
                : request;
        if (!isCacheable(safeRequest) || loader == null) {
            return loader == null ? new HotspotConfiguredRequest.Response("", Map.of(), "") : loader.get();
        }
        String key = cacheKey(safeRequest);
        Optional<HotspotConfiguredRequest.Response> cached = read(key);
        if (cached.isPresent()) {
            return cached.get();
        }
        CompletableFuture<HotspotConfiguredRequest.Response> leaderFuture = new CompletableFuture<>();
        CompletableFuture<HotspotConfiguredRequest.Response> existing = inFlight.putIfAbsent(key, leaderFuture);
        if (existing != null) {
            return await(existing);
        }
        try {
            HotspotConfiguredRequest.Response response = loadWithDistributedSingleflight(key, loader);
            leaderFuture.complete(response);
            return response;
        } catch (Throwable ex) {
            leaderFuture.completeExceptionally(ex);
            throw propagate(ex);
        } finally {
            inFlight.remove(key, leaderFuture);
        }
    }

    private HotspotConfiguredRequest.Response loadWithDistributedSingleflight(
            String key,
            Supplier<HotspotConfiguredRequest.Response> loader
    ) {
        RedissonClient client = redissonClient();
        if (client == null) {
            return loadAndCache(key, loader);
        }
        RLock lock;
        try {
            lock = client.getLock(key + ":singleflight");
        } catch (Exception ex) {
            log.debug("获取热点请求合并锁失败，降级为本机 singleflight，key={}", key, ex);
            return loadAndCache(key, loader);
        }
        if (lock == null) {
            return loadAndCache(key, loader);
        }
        boolean acquired;
        try {
            acquired = lock.tryLock(
                    DISTRIBUTED_LOCK_WAIT_SECONDS,
                    DISTRIBUTED_LOCK_LEASE_SECONDS,
                    TimeUnit.SECONDS
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, ex);
        } catch (Exception ex) {
            log.debug("热点跨实例请求合并失败，降级为本机 singleflight，key={}", key, ex);
            Optional<HotspotConfiguredRequest.Response> cached = read(key);
            return cached.orElseGet(() -> loadAndCache(key, loader));
        }
        try {
            Optional<HotspotConfiguredRequest.Response> cached = read(key);
            if (cached.isPresent()) {
                return cached.get();
            }
            return loadAndCache(key, loader);
        } finally {
            if (acquired) {
                unlock(lock);
            }
        }
    }

    private HotspotConfiguredRequest.Response loadAndCache(
            String key,
            Supplier<HotspotConfiguredRequest.Response> loader
    ) {
        HotspotConfiguredRequest.Response response = loader.get();
        write(key, response);
        return response;
    }

    private HotspotConfiguredRequest.Response await(
            CompletableFuture<HotspotConfiguredRequest.Response> future
    ) {
        try {
            return future.get(LOCAL_SINGLEFLIGHT_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, ex);
        } catch (ExecutionException ex) {
            throw propagate(ex.getCause());
        } catch (TimeoutException ex) {
            throw new BusinessException(
                    Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                    "热点请求合并等待超时"
            );
        }
    }

    private RuntimeException propagate(Throwable throwable) {
        if (throwable instanceof RuntimeException runtimeException) {
            return runtimeException;
        }
        if (throwable instanceof Error error) {
            throw error;
        }
        return new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, throwable);
    }

    private void unlock(RLock lock) {
        try {
            if (lock != null && lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        } catch (Exception ex) {
            log.debug("释放热点请求合并锁失败", ex);
        }
    }

    /**
     * 生成不泄露请求头和运行时认证值的稳定请求指纹。
     *
     * @param request 请求描述
     * @return Redis 缓存键
     */
    String cacheKey(HotspotConfiguredRequest request) {
        HotspotConfiguredRequest safeRequest = request == null
                ? HotspotConfiguredRequest.get("", "")
                : request;
        Map<String, Object> identity = new LinkedHashMap<>();
        identity.put("url", normalizeUrl(safeRequest.url()));
        identity.put("method", safeRequest.method());
        identity.put("referer", normalizeUrl(safeRequest.referer()));
        identity.put("headers", normalizedHeaders(safeRequest.headers()));
        identity.put("runtimeHeaders", normalizedHeaders(safeRequest.runtimeHeaders()));
        identity.put("contentType", JsonPayloads.valueOrEmpty(safeRequest.contentType()).strip().toLowerCase(Locale.ROOT));
        identity.put("body", safeRequest.body());
        identity.put(
                "trustedPrivateNetworkOrigin",
                normalizeUrl(safeRequest.trustedPrivateNetworkOrigin())
        );
        try {
            String canonicalJson = objectMapper.writeValueAsString(identity);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return RedisConstant.HOTSPOT_RAW_RESPONSE_CACHE
                    + HexFormat.of().formatHex(digest.digest(canonicalJson.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            log.debug("生成热点原始响应缓存键失败", ex);
            return "";
        }
    }

    private Optional<HotspotConfiguredRequest.Response> read(String key) {
        RedissonClient client = redissonClient();
        if (client == null || key.isBlank()) {
            return Optional.empty();
        }
        try {
            RBucket<String> bucket = client.getBucket(key);
            String payload = bucket.get();
            if (JsonPayloads.valueOrEmpty(payload).isBlank()) {
                return Optional.empty();
            }
            CachedRawResponse cached = objectMapper.readValue(payload, CachedRawResponse.class);
            if (cached == null || (cached.statusCode() != 304
                    && (cached.bodyBytes() == null || cached.bodyBytes().length == 0))) {
                return Optional.empty();
            }
            return Optional.of(new HotspotConfiguredRequest.Response(
                    cached.bodyBytes(),
                    cached.statusCode(),
                    cached.headers(),
                    cached.finalUrl(),
                    cached.durationMillis(),
                    cached.redirectChain()
            ));
        } catch (Exception ex) {
            log.debug("读取热点原始响应短缓存失败，key={}", key, ex);
            return Optional.empty();
        }
    }

    private void write(String key, HotspotConfiguredRequest.Response response) {
        RedissonClient client = redissonClient();
        if (client == null
                || key.isBlank()
                || response == null
                || (!response.notModified() && response.payloadBytes() == 0L)) {
            return;
        }
        try {
            CachedRawResponse cached = new CachedRawResponse(
                    response.bodyBytes(),
                    response.statusCode(),
                    response.headers(),
                    response.finalUrl(),
                    response.durationMillis(),
                    response.redirectChain()
            );
            client.<String>getBucket(key).set(
                    objectMapper.writeValueAsString(cached),
                    CACHE_TTL_SECONDS,
                    TimeUnit.SECONDS
            );
        } catch (Exception ex) {
            log.debug("写入热点原始响应短缓存失败，key={}", key, ex);
        }
    }

    private boolean isCacheable(HotspotConfiguredRequest request) {
        return request != null
                && "GET".equalsIgnoreCase(request.method())
                && !JsonPayloads.valueOrEmpty(request.url()).isBlank();
    }

    private RedissonClient redissonClient() {
        try {
            return redissonClientProvider == null ? null : redissonClientProvider.getIfAvailable();
        } catch (Exception ex) {
            log.debug("获取热点原始响应 Redis 客户端失败", ex);
            return null;
        }
    }

    private Map<String, String> normalizedHeaders(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return Map.of();
        }
        TreeMap<String, String> result = new TreeMap<>();
        headers.forEach((name, value) -> {
            String cleanName = JsonPayloads.valueOrEmpty(name).strip().toLowerCase(Locale.ROOT);
            String cleanValue = JsonPayloads.valueOrEmpty(value).strip();
            if (!cleanName.isBlank() && !cleanValue.isBlank()) {
                result.put(cleanName, cleanValue);
            }
        });
        return result.isEmpty() ? Map.of() : Map.copyOf(result);
    }

    private String normalizeUrl(String value) {
        String text = JsonPayloads.valueOrEmpty(value).strip();
        if (text.isBlank()) {
            return "";
        }
        try {
            URI uri = URI.create(text).normalize();
            String scheme = JsonPayloads.valueOrEmpty(uri.getScheme()).toLowerCase(Locale.ROOT);
            String host = JsonPayloads.valueOrEmpty(uri.getHost()).toLowerCase(Locale.ROOT);
            int port = uri.getPort();
            if (("http".equals(scheme) && port == 80) || ("https".equals(scheme) && port == 443)) {
                port = -1;
            }
            return new URI(
                    scheme,
                    uri.getUserInfo(),
                    host,
                    port,
                    JsonPayloads.blankDefault(uri.getPath(), "/"),
                    uri.getQuery(),
                    null
            ).toString();
        } catch (Exception ex) {
            return text;
        }
    }

    private record CachedRawResponse(
            byte[] bodyBytes,
            int statusCode,
            Map<String, java.util.List<String>> headers,
            String finalUrl,
            long durationMillis,
            List<HotspotConfiguredRequest.RedirectHop> redirectChain
    ) {
    }
}
