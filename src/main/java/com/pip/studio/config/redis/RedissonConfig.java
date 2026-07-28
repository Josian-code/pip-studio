package com.pip.studio.config.redis;

import lombok.Data;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.codec.JsonJacksonCodec;
import org.redisson.config.Config;
import org.redisson.config.MasterSlaveServersConfig;
import org.redisson.config.SingleServerConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;
import java.util.stream.Collectors;

@Configuration
@Data
public class RedissonConfig {

    @Autowired
    private RedisConfig redisConfig;

    /**
     * 创建 Redisson 客户端，用于需要 Redis 的异步任务和缓存能力。
     *
     * @return Redisson 客户端
     */
    @Bean
    @ConditionalOnProperty(prefix = "redisson", name = "enabled", havingValue = "true")
    public RedissonClient redissonClient() {
        Config config = new Config();
        config.setCodec(new JsonJacksonCodec());

        if (Boolean.TRUE.equals(redisConfig.getEnableCluster())) {
            MasterSlaveServersConfig serverConfig = config.useMasterSlaveServers();
            serverConfig.setMasterAddress(redisConfig.getMaster());
            serverConfig.setPassword(redisConfig.getPassword());
            serverConfig.setSlaveAddresses(Arrays.stream(redisConfig.getSlaves()).collect(Collectors.toSet()));
            serverConfig.setMasterConnectionPoolSize(redisConfig.getConnectionPoolSize());
            serverConfig.setSlaveConnectionPoolSize(redisConfig.getConnectionPoolSize());
            serverConfig.setMasterConnectionMinimumIdleSize(redisConfig.getConnectionMinimumIdleSize());
            serverConfig.setSlaveConnectionMinimumIdleSize(redisConfig.getConnectionMinimumIdleSize());
            serverConfig.setConnectTimeout(redisConfig.getConnectTimeout());
            serverConfig.setRetryAttempts(redisConfig.getRetryAttempts());
            serverConfig.setRetryInterval(redisConfig.getRetryInterval());
            serverConfig.setIdleConnectionTimeout(redisConfig.getIdleConnectionTimeout());
        } else {
            SingleServerConfig serverConfig = config.useSingleServer();
            serverConfig.setAddress(redisConfig.getMaster());
            serverConfig.setPassword(redisConfig.getPassword());
            serverConfig.setDatabase(redisConfig.getDatabase());
            serverConfig.setConnectionPoolSize(redisConfig.getConnectionPoolSize());
            serverConfig.setConnectionMinimumIdleSize(redisConfig.getConnectionMinimumIdleSize());
            serverConfig.setConnectTimeout(redisConfig.getConnectTimeout());
            serverConfig.setRetryAttempts(redisConfig.getRetryAttempts());
            serverConfig.setRetryInterval(redisConfig.getRetryInterval());
            serverConfig.setIdleConnectionTimeout(redisConfig.getIdleConnectionTimeout());
        }
        return Redisson.create(config);
    }
}
