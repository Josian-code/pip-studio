package com.pip.studio.config.mybatis;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Pip Studio 分布式 ID 配置。
 */
@Data
@Component
@ConfigurationProperties(prefix = "pip-studio.id")
public class PipStudioIdProperties {

    /**
     * 雪花 ID Worker 编号；同一部署集群内每个实例必须唯一。
     */
    private long workerId = 1L;
}
