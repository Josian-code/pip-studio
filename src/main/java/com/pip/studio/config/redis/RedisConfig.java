package com.pip.studio.config.redis;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@Data
@ConfigurationProperties(prefix = "redisson")
public class RedisConfig {

    private Boolean enabled = true;

    private Boolean enableCluster;

    private String master;

    private String[] slaves;

    private String password;

    private Integer database;

    // 新增连接池相关配置
    private Integer connectionPoolSize = 64;

    private Integer connectionMinimumIdleSize = 24;

    private Integer connectTimeout = 3000;

    private Integer retryAttempts = 3;

    private Integer retryInterval = 1500;

    private Integer idleConnectionTimeout = 10000;
}
