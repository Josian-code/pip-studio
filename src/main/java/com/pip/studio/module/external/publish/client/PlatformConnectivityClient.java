package com.pip.studio.module.external.publish.client;

import com.pip.studio.module.external.publish.model.dto.PlatformConnectivityResultDTO;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/** 固定官方 API 入口的无凭据网络检测；不接收用户 URL、不跟随重定向、不读取响应正文。 */
@Component
public class PlatformConnectivityClient {
    /** 单次检测最多等待八秒，避免管理请求无限挂起。 */
    private static final Duration TIMEOUT = Duration.ofSeconds(8);
    /** 仅登记已知官方 API 域名；扫码/本地会话不能用官网响应冒充 API 可达。 */
    private static final Map<String, String> ENDPOINTS = Map.ofEntries(
        Map.entry("wechat_mp", "https://api.weixin.qq.com/"),
        Map.entry("douyin", "https://open.douyin.com/"),
        Map.entry("kuaishou", "https://open.kuaishou.com/"),
        Map.entry("bilibili", "https://member.bilibili.com/"),
        Map.entry("tiktok", "https://open.tiktokapis.com/"),
        Map.entry("youtube", "https://www.googleapis.com/"),
        Map.entry("facebook", "https://graph.facebook.com/"),
        Map.entry("instagram", "https://graph.instagram.com/"),
        Map.entry("threads", "https://graph.threads.net/"),
        Map.entry("x", "https://api.x.com/"),
        Map.entry("pinterest", "https://api.pinterest.com/"),
        Map.entry("linkedin", "https://api.linkedin.com/")
    );
    private final HttpClient client;
    public PlatformConnectivityClient() {
        // 现有通用 RestTemplate 未设请求时限且可能重定向；复用 JDK HTTP 客户端限定本检测的边界。
        this(HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build());
    }
    PlatformConnectivityClient(HttpClient client) { this.client = client; }

    /** 检测服务器至官方 API 入口的 HTTPS 连通性，不发送凭据、不执行发布或授权。 */
    public PlatformConnectivityResultDTO probe(String platformKey) {
        String endpoint = ENDPOINTS.get(platformKey);
        if (endpoint == null) return new PlatformConnectivityResultDTO(platformKey, "unsupported", null,
            null, 0, Instant.now(), "该平台尚无服务端 API 检测入口；本地登录或扫码连接请在用户账号中检测。");
        long started = System.nanoTime();
        try {
            var request = HttpRequest.newBuilder(URI.create(endpoint)).timeout(TIMEOUT)
                .method("HEAD", HttpRequest.BodyPublishers.noBody()).build();
            var response = client.send(request, HttpResponse.BodyHandlers.discarding());
            int status = response.statusCode();
            return result(platformKey, status >= 500 || status == 429 ? "limited" : "reachable", endpoint,
                status, started, "已收到官方入口 HTTP " + status + " 响应。仅确认网络响应，不代表账号授权或发布可用。");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return result(platformKey, "failed", endpoint, null, started, "检测已中断，请重试。");
        } catch (IOException error) {
            return result(platformKey, "failed", endpoint, null, started, "无法连接官方入口，请检查服务器网络、DNS、TLS 或稍后重试。");
        }
    }
    private PlatformConnectivityResultDTO result(String key, String status, String endpoint, Integer httpStatus,
            long started, String message) {
        return new PlatformConnectivityResultDTO(key, status, endpoint, httpStatus,
            Duration.ofNanos(System.nanoTime() - started).toMillis(), Instant.now(), message);
    }
}
