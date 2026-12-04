package com.pip.studio.module.external.hotspot.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 热点外部抓取配置。
 */
@Data
@Component
@ConfigurationProperties(prefix = "hotspot.fetch")
public class HotspotFetchProperties {

    /**
     * 热点抓取 HTTP 代理主机；空值表示直连。
     */
    private String proxyHost = "";

    /**
     * 热点抓取 HTTP 代理端口；0 表示不启用代理。
     */
    private int proxyPort;

    /**
     * 代理出口稳定标识；空值时由代理主机和端口生成脱敏摘要。
     */
    private String proxyExitId = "";

    /**
     * 多实例共享同一代理出口时允许的最大并发数。
     */
    private int proxyMaxConcurrency = 4;

    /**
     * 是否允许可信代理使用 fake-ip 网段解析结果。
     */
    private boolean allowFakeIpNetwork = true;

    /** 单实例公开视频片段缓存的字节上限，设为零可关闭。 */
    private long mediaCacheMaxBytes = 64L * 1024 * 1024;

    /** 视频片段最长保留时间。 */
    private java.time.Duration mediaCacheTtl = java.time.Duration.ofMinutes(30);

    /**
     * 单实例热点抓取 HTTP 连接池最大连接数。
     */
    private int maxConnections = 256;

    /**
     * 单实例热点抓取单路由最大连接数，避免单一来源占满连接池。
     */
    private int maxConnectionsPerRoute = 32;

    /**
     * 建立 TCP/TLS 连接的最大等待时间，单位毫秒。
     */
    private int connectTimeoutMillis = 5000;

    /**
     * 从连接池租用连接的最大等待时间，单位毫秒。
     */
    private int connectionRequestTimeoutMillis = 2000;

    /**
     * 等待上游响应数据的最大时间，单位毫秒。
     */
    private int responseTimeoutMillis = 12000;

    /**
     * 包含 DNS、连接、重定向和响应体读取在内的整次请求硬截止时间，单位毫秒。
     */
    private int requestTimeoutMillis = 15000;

    /**
     * DNS 查询的最大等待时间，单位毫秒。
     */
    private int dnsTimeoutMillis = 2000;

    /**
     * DNS 结果固定缓存时间，单位毫秒。安全校验和实际连接在该窗口内复用同一解析结果。
     */
    private int dnsCacheTtlMillis = 60000;

    /**
     * 单实例 DNS 固定缓存最大主机数。
     */
    private int dnsCacheMaxEntries = 4096;

    /**
     * 是否保存公共来源的短期脱敏失败证据。只有同时配置加密密钥时才真正启用。
     */
    private boolean failureEvidenceEnabled;

    /**
     * 失败证据客户端加密密钥。只允许通过环境变量注入，禁止写入数据库或日志。
     */
    private String failureEvidenceEncryptionKey = "";
}
