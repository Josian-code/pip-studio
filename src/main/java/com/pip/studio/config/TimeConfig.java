package com.pip.studio.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 系统时间配置，统一为可注入的 UTC 时钟，便于多实例一致性和确定性测试。
 */
@Configuration
public class TimeConfig {

    /**
     * 提供系统 UTC 时钟。业务代码需要当前时间时应注入该 Bean，避免依赖服务器默认时区。
     *
     * @return UTC 系统时钟
     */
    @Bean
    public Clock systemUtcClock() {
        return Clock.systemUTC();
    }
}
