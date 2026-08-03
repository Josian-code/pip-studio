package com.pip.studio.module.external.hotspot;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.pip.studio.module.external.hotspot.model.dto.HotspotDependencyProbeResult;
import org.springframework.stereotype.Component;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.concurrent.TimeUnit;

/**
 * 热点外部依赖健康客户端，只负责对受控配置地址执行有界 HTTP/TCP 探针。
 */
@Component
public class HotspotDependencyHealthClient {

    /** 单次连接和响应探针超时。 */
    private static final Duration PROBE_TIMEOUT = Duration.ofMillis(1500);
    /** 探针结果短缓存时间，避免后台刷新造成依赖雪崩。 */
    private static final Duration PROBE_CACHE_TTL = Duration.ofSeconds(20);
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(PROBE_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final Cache<String, HotspotDependencyProbeResult> cache = Caffeine.newBuilder()
            .maximumSize(64)
            .expireAfterWrite(PROBE_CACHE_TTL.toMillis(), TimeUnit.MILLISECONDS)
            .build();

    /**
     * 探测一个受控 HTTP 健康地址。
     *
     * @param cacheKey 缓存稳定键
     * @param url      健康地址
     * @return 短缓存探针结果
     */
    public HotspotDependencyProbeResult probeHttp(String cacheKey, String url) {
        String normalizedKey = clean(cacheKey);
        String normalizedUrl = clean(url);
        if (normalizedKey.isBlank() || normalizedUrl.isBlank()) {
            return unknown("probe_target_missing", "http");
        }
        HotspotDependencyProbeResult cached = cache.getIfPresent("http:" + normalizedKey);
        if (cached != null) {
            return cached;
        }
        HotspotDependencyProbeResult result = executeHttp(normalizedUrl);
        cache.put("http:" + normalizedKey, result);
        return result;
    }

    /**
     * 探测一个受控 TCP 地址。
     *
     * @param cacheKey 缓存稳定键
     * @param host     主机名
     * @param port     端口
     * @return 短缓存探针结果
     */
    public HotspotDependencyProbeResult probeTcp(String cacheKey, String host, int port) {
        String normalizedKey = clean(cacheKey);
        String normalizedHost = clean(host);
        if (normalizedKey.isBlank() || normalizedHost.isBlank() || port <= 0 || port > 65535) {
            return unknown("probe_target_missing", "tcp");
        }
        String key = "tcp:" + normalizedKey;
        HotspotDependencyProbeResult cached = cache.getIfPresent(key);
        if (cached != null) {
            return cached;
        }
        HotspotDependencyProbeResult result = executeTcp(normalizedHost, port);
        cache.put(key, result);
        return result;
    }

    /**
     * 返回无需联网的配置就绪结果。
     *
     * @param ready      是否满足运行前置
     * @param reasonCode 原因码
     * @return 配置探针结果
     */
    public HotspotDependencyProbeResult configured(boolean ready, String reasonCode) {
        LocalDateTime now = utcNow();
        return new HotspotDependencyProbeResult(
                ready ? "healthy" : "degraded",
                clean(reasonCode),
                0L,
                now,
                now.plus(PROBE_CACHE_TTL),
                "config"
        );
    }

    private HotspotDependencyProbeResult executeHttp(String url) {
        LocalDateTime checkedTime = utcNow();
        long startedNanos = System.nanoTime();
        try {
            URI uri = URI.create(url);
            if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme())) {
                return result("unknown", "probe_scheme_unsupported", null, checkedTime, "http");
            }
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(PROBE_TIMEOUT)
                    .header("Accept", "application/json,text/plain,*/*")
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(java.nio.charset.StandardCharsets.UTF_8)
            );
            long elapsedMillis = elapsedMillis(startedNanos);
            int statusCode = response.statusCode();
            if (statusCode >= 200 && statusCode < 400) {
                return result("healthy", "probe_http_ok", elapsedMillis, checkedTime, "http");
            }
            return result("fault", "probe_http_status_" + statusCode, elapsedMillis, checkedTime, "http");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return result("unknown", "probe_interrupted", elapsedMillis(startedNanos), checkedTime, "http");
        } catch (java.net.http.HttpTimeoutException exception) {
            return result("fault", "probe_timeout", elapsedMillis(startedNanos), checkedTime, "http");
        } catch (Exception exception) {
            return result("fault", "probe_connection_failed", elapsedMillis(startedNanos), checkedTime, "http");
        }
    }

    private HotspotDependencyProbeResult executeTcp(String host, int port) {
        LocalDateTime checkedTime = utcNow();
        long startedNanos = System.nanoTime();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), (int) PROBE_TIMEOUT.toMillis());
            return result("healthy", "probe_tcp_ok", elapsedMillis(startedNanos), checkedTime, "tcp");
        } catch (java.net.SocketTimeoutException exception) {
            return result("fault", "probe_timeout", elapsedMillis(startedNanos), checkedTime, "tcp");
        } catch (Exception exception) {
            return result("fault", "probe_connection_failed", elapsedMillis(startedNanos), checkedTime, "tcp");
        }
    }

    private HotspotDependencyProbeResult unknown(String reasonCode, String probeType) {
        return result("unknown", reasonCode, null, utcNow(), probeType);
    }

    private HotspotDependencyProbeResult result(
            String status,
            String reasonCode,
            Long responseTimeMillis,
            LocalDateTime checkedTime,
            String probeType
    ) {
        return new HotspotDependencyProbeResult(
                status,
                reasonCode,
                responseTimeMillis,
                checkedTime,
                checkedTime.plus(PROBE_CACHE_TTL),
                probeType
        );
    }

    private long elapsedMillis(long startedNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(Instant.now(), ZoneOffset.UTC);
    }

    private String clean(String value) {
        return value == null ? "" : value.strip();
    }
}
