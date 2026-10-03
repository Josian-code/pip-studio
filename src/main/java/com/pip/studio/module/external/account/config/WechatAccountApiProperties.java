package com.pip.studio.module.external.account.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** 微信账号协议技术参数；不接受平台后台配置包覆盖这些地址。 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "wechat.account-api")
public class WechatAccountApiProperties {
    /** 官方稳定版 Token 服务地址，无秘密和查询参数。 */
    private String stableTokenUrl = "https://api.weixin.qq.com/cgi-bin/stable_token";
    /** 建立连接上限。 */
    private Duration connectTimeout = Duration.ofSeconds(5);
    /** 单次 Token 请求上限，必须小于刷新锁租约。 */
    private Duration requestTimeout = Duration.ofSeconds(20);
    /** 等待同一凭据版本刷新锁的上限。 */
    private Duration lockWait = Duration.ofSeconds(2);
    /** 跨实例刷新锁租约。 */
    private Duration lockLease = Duration.ofSeconds(60);
}
