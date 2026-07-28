package com.pip.studio.config.threadpool;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * executor of node-mgr async
 */
@Data
@Component
@ConfigurationProperties(prefix = ExecutorProperties.EXECUTOR_PREFIX)
public class ExecutorProperties {
    /**
     * 线程池配置前缀。
     */
    public static final String EXECUTOR_PREFIX = "executor";

    //核心线程数
    private Integer corePoolSize = 7;
    //最大线程数
    private Integer maxPoolSize = 10;
    //任务队列容量（阻塞队列）
    private Integer queueSize = 50;
    //线程名字前缀
    private String threadNamePrefix = "website-async-";

}
