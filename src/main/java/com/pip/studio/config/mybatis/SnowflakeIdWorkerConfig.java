package com.pip.studio.config.mybatis;

import com.pip.studio.common.util.SnowflakeIdWorker;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@RequiredArgsConstructor
public class SnowflakeIdWorkerConfig {

    private final PipStudioIdProperties idProperties;

    /**
     * 创建雪花 ID 生成器。
     *
     * @return 雪花 ID 生成器
     */
    @Bean
    public SnowflakeIdWorker snowflakeIdWorker() {
        return new SnowflakeIdWorker(idProperties.getWorkerId());
    }
}
