package com.pip.studio.module.external.hotspot.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Trafilatura 正文质量降级 Worker 配置。
 */
@Data
@Component
@ConfigurationProperties(prefix = "hotspot.trafilatura-worker")
public class HotspotTrafilaturaWorkerProperties {

    /** 是否启用独立 Trafilatura Worker。 */
    private boolean enabled;
    /** Worker 内网服务基址。 */
    private String baseUrl = "";
    /** Worker 内部鉴权令牌。 */
    private String authToken = "";
    /** 单实例同时调用 Worker 的最大请求数。 */
    private int maxConcurrentRequests = 3;
    /** 等待 Worker 并发许可的最长毫秒数。 */
    private int acquireTimeoutMillis = 100;
    /** Worker HTTP 连接超时毫秒数。 */
    private int connectTimeoutMillis = 1000;
    /** Worker 单次正文抽取超时毫秒数。 */
    private int responseTimeoutMillis = 10000;
}
