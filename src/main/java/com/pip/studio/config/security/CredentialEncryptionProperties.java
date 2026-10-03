package com.pip.studio.config.security;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 凭据静态加密的部署密钥环。密钥只从外置配置注入，不使用登录密码或热点证据密钥。
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "pip-studio.credential-encryption")
public class CredentialEncryptionProperties {
    /** 新写入使用的密钥标识；留空时不允许写入或迁移秘密。 */
    private String activeKeyId = "";
    /** 密钥标识到 Base64 编码的 32 字节随机密钥；旧密钥只用于读取和轮换。 */
    private Map<String, String> keys = new LinkedHashMap<>();
}
