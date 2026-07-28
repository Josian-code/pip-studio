package com.pip.studio.module.external.hotspot.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Feedparser 隔离 Worker 配置。
 */
@Data
@Component
@ConfigurationProperties(prefix = "hotspot.feedparser-worker")
public class HotspotFeedParserWorkerProperties {

    /**
     * 是否启用独立 feedparser Worker。
     */
    private boolean enabled;

    /**
     * Worker 服务基址，例如 http://127.0.0.1:19092。
     */
    private String baseUrl = "";

    /**
     * Worker 内部鉴权令牌，只允许通过环境变量或密钥系统注入。
     */
    private String authToken = "";

    /**
     * 单实例允许同时调用 Worker 的最大请求数。
     */
    private int maxConcurrentRequests = 8;

    /**
     * 等待 Worker 并发许可的最长时间，单位毫秒。
     */
    private int acquireTimeoutMillis = 100;

    /**
     * 建立 Worker HTTP 连接的超时时间，单位毫秒。
     */
    private int connectTimeoutMillis = 1000;

    /**
     * Worker 单次解析请求的总超时时间，单位毫秒。
     */
    private int responseTimeoutMillis = 5000;

    /**
     * 单实例每天允许调用 Worker 的最大次数，避免异常来源持续消耗兼容预算。
     */
    private int dailyRequestBudget = 10000;

    /**
     * 是否允许在 ROME 和 feedparser 都失败时使用旧 DOM 做最后应急。
     */
    private boolean legacyEmergencyFallbackEnabled = true;
}
