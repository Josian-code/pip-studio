package com.pip.studio.module.inspiration.service.websub;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * WebSub 订阅、租约和回调安全配置。
 */
@Data
@Component
@ConfigurationProperties(prefix = "hotspot.websub")
public class HotspotWebSubProperties {

    /**
     * 是否启用 WebSub 发现后的订阅和回调处理。
     */
    private boolean enabled;

    /**
     * hub 可访问的公开回调基址，包含网关和 Spring context-path，但不包含具体 callback 路径。
     */
    private String callbackBaseUrl = "";

    /**
     * 当前派生签名密钥版本。
     */
    private String secretKeyId = "v1";

    /**
     * 当前派生签名主密钥，只能由环境变量或密钥系统注入。
     */
    private String secretMasterKey = "";

    /**
     * 上一个派生签名密钥版本，用于主密钥轮换期间验证旧租约。
     */
    private String previousSecretKeyId = "";

    /**
     * 上一个派生签名主密钥，只能由环境变量或密钥系统注入。
     */
    private String previousSecretMasterKey = "";

    /**
     * 向 hub 请求的租约秒数。
     */
    private int requestedLeaseSeconds = 86400;

    /**
     * 租约生命周期进入该比例时发起续期。
     */
    private double renewRatio = 0.8D;

    /**
     * 等待 hub 验证回调的最长秒数，超时后允许重新请求。
     */
    private int verificationTimeoutSeconds = 300;

    /**
     * 协议失败后的基础重试秒数。
     */
    private int retryBaseSeconds = 60;

    /**
     * 单次多实例领取的协议动作数量。
     */
    private int reconcileBatchSize = 100;

    /**
     * 领取 WebSub 协议动作后的短租约秒数，实例故障后其他实例可重新领取。
     */
    private int actionClaimSeconds = 60;

    /**
     * 单个回调允许读取的最大请求体字节数。
     */
    private int callbackMaxBodyBytes = 2 * 1024 * 1024;

    /**
     * 单个订阅每分钟允许的有效签名回调次数。
     */
    private int callbackRateLimitPerMinute = 120;

    /**
     * 已处理回调摘要的重放保护窗口秒数。
     */
    private int replayWindowSeconds = 600;
}
