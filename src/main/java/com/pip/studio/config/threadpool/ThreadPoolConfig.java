package com.pip.studio.config.threadpool;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 定时任务并行执行
 **/
@Configuration
@EnableScheduling
@Slf4j
public class ThreadPoolConfig {

    /**
     * 单实例队列消费者和执行线程的允许上限。集群总并发仍由 Redis 分布式槽位限制。
     */
    private static final int MAX_JOB_QUEUE_WORKERS = 64;
    /**
     * Job 队列常驻消费者核心线程数。
     */
    private static final int JOB_QUEUE_CORE_POOL_SIZE = 16;
    /**
     * Job 队列常驻消费者最大线程数。
     */
    private static final int JOB_QUEUE_MAX_POOL_SIZE = 64;
    /**
     * 热点外部抓取核心线程数。
     */
    private static final int HOTSPOT_FETCH_CORE_POOL_SIZE = 16;
    /**
     * 热点外部抓取最大线程数。
     */
    private static final int HOTSPOT_FETCH_MAX_POOL_SIZE = 64;
    /**
     * 热点外部抓取等待队列容量。
     */
    private static final int HOTSPOT_FETCH_QUEUE_SIZE = 64;
    /**
     * 热点持久化核心线程数。
     */
    private static final int HOTSPOT_PERSISTENCE_CORE_POOL_SIZE = 4;
    /**
     * 热点持久化最大线程数。
     */
    private static final int HOTSPOT_PERSISTENCE_MAX_POOL_SIZE = 16;
    /**
     * 热点持久化等待队列容量。
     */
    private static final int HOTSPOT_PERSISTENCE_QUEUE_SIZE = 128;
    /**
     * 热点持久化执行器允许的线程硬上限。
     */
    private static final int MAX_HOTSPOT_PERSISTENCE_WORKERS = 32;
    /**
     * Job 租约心跳调度线程数。
     */
    private static final int JOB_LEASE_HEARTBEAT_POOL_SIZE = 2;
    /**
     * 热点 HTTP 请求硬截止调度线程数。调度任务只负责取消超时请求，不执行实际抓取。
     */
    private static final int HOTSPOT_HTTP_TIMEOUT_POOL_SIZE = 2;

    /** 普通业务定时入口线程数；耗时维护使用独立调度器。 */
    private static final int BUSINESS_SCHEDULER_POOL_SIZE = 2;
    /** 数据库维护保持串行，避免清理、重算与物化同时放大数据库负载。 */
    private static final int INSPIRATION_MAINTENANCE_POOL_SIZE = 1;

    @Autowired
    private ExecutorProperties executorProperties;

    /**
     * pull block and trans from chain async
     *
     * @return ThreadPoolTaskExecutor
     */
    @Bean
    @Primary
    public ThreadPoolTaskExecutor mgrAsyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(executorProperties.getCorePoolSize());
        executor.setMaxPoolSize(executorProperties.getMaxPoolSize());
        executor.setQueueCapacity(executorProperties.getQueueSize());
        executor.setThreadNamePrefix(executorProperties.getThreadNamePrefix());
        //拒绝策略：将任务回退给调用者，用调用者所在的线程来执行任务；
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        // init executor
        executor.initialize();
        return executor;
    }

    /**
     * Job 队列常驻消费者独立线程池，避免阻塞共享异步线程池中的 SSE 和媒体任务。
     */
    @Bean
    public ThreadPoolTaskExecutor jobQueueExecutor() {
        int safeCorePoolSize = Math.max(1, Math.min(MAX_JOB_QUEUE_WORKERS, JOB_QUEUE_CORE_POOL_SIZE));
        int safeMaxPoolSize = Math.max(
                safeCorePoolSize,
                Math.min(MAX_JOB_QUEUE_WORKERS, JOB_QUEUE_MAX_POOL_SIZE)
        );
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(safeCorePoolSize);
        executor.setMaxPoolSize(safeMaxPoolSize);
        // 消费循环是常驻阻塞任务，不能先排进有界队列，否则 maxPoolSize 永远不会扩容生效。
        executor.setQueueCapacity(0);
        executor.setThreadNamePrefix("job-queue-");
        executor.setWaitForTasksToCompleteOnShutdown(false);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }

    /**
     * 热点外部 HTTP 抓取独立 I/O 执行器，避免慢来源占满持久化和通用异步线程。
     */
    @Bean
    public ThreadPoolTaskExecutor hotspotFetchExecutor() {
        return boundedExecutor(
                HOTSPOT_FETCH_CORE_POOL_SIZE,
                HOTSPOT_FETCH_MAX_POOL_SIZE,
                HOTSPOT_FETCH_QUEUE_SIZE,
                MAX_JOB_QUEUE_WORKERS,
                "hotspot-fetch-"
        );
    }

    /**
     * 热点数据库写入、归一化和热度计算独立执行器，避免 HTTP 堵塞拖住数据库阶段。
     */
    @Bean
    public ThreadPoolTaskExecutor hotspotPersistenceExecutor() {
        return boundedExecutor(
                HOTSPOT_PERSISTENCE_CORE_POOL_SIZE,
                HOTSPOT_PERSISTENCE_MAX_POOL_SIZE,
                HOTSPOT_PERSISTENCE_QUEUE_SIZE,
                MAX_HOTSPOT_PERSISTENCE_WORKERS,
                "hotspot-persist-"
        );
    }

    /** 显式默认业务调度器，避免多个专用调度器存在时退回单线程。 */
    @Bean
    public ThreadPoolTaskScheduler taskScheduler() {
        return businessScheduler(BUSINESS_SCHEDULER_POOL_SIZE, "business-scheduler-");
    }

    /** 灵感清理、重算和排名维护专用调度器，与采集入口和租约心跳隔离。 */
    @Bean
    public ThreadPoolTaskScheduler inspirationMaintenanceScheduler() {
        return businessScheduler(INSPIRATION_MAINTENANCE_POOL_SIZE, "inspiration-maintenance-");
    }

    private ThreadPoolTaskScheduler businessScheduler(int size, String prefix) {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(size);
        scheduler.setThreadNamePrefix(prefix);
        scheduler.setRemoveOnCancelPolicy(true);
        scheduler.setWaitForTasksToCompleteOnShutdown(false);
        scheduler.initialize();
        return scheduler;
    }

    /**
     * Job 数据库租约心跳调度器。心跳任务只执行短 SQL，不占用常驻队列消费者线程。
     */
    @Bean
    public ThreadPoolTaskScheduler jobLeaseHeartbeatScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(JOB_LEASE_HEARTBEAT_POOL_SIZE);
        scheduler.setThreadNamePrefix("job-lease-heartbeat-");
        scheduler.setWaitForTasksToCompleteOnShutdown(false);
        scheduler.initialize();
        return scheduler;
    }

    /**
     * 热点 HTTP 请求硬截止调度器，统一管理所有请求取消任务。
     */
    @Bean
    public ThreadPoolTaskScheduler hotspotHttpTimeoutScheduler() {
        return createHotspotHttpTimeoutScheduler();
    }

    /**
     * 为不启动 Spring 容器的独立抓取器和测试创建同规格调度器。
     */
    public static ThreadPoolTaskScheduler createHotspotHttpTimeoutScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(HOTSPOT_HTTP_TIMEOUT_POOL_SIZE);
        scheduler.setThreadNamePrefix("hotspot-http-timeout-");
        scheduler.setDaemon(true);
        scheduler.setRemoveOnCancelPolicy(true);
        scheduler.setWaitForTasksToCompleteOnShutdown(false);
        scheduler.initialize();
        return scheduler;
    }

    private ThreadPoolTaskExecutor boundedExecutor(
            int corePoolSize,
            int maxPoolSize,
            int queueSize,
            int hardMaxPoolSize,
            String threadNamePrefix
    ) {
        int safeCorePoolSize = Math.max(1, Math.min(hardMaxPoolSize, corePoolSize));
        int safeMaxPoolSize = Math.max(
                safeCorePoolSize,
                Math.min(hardMaxPoolSize, maxPoolSize)
        );
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(safeCorePoolSize);
        executor.setMaxPoolSize(safeMaxPoolSize);
        executor.setQueueCapacity(Math.max(0, queueSize));
        executor.setThreadNamePrefix(threadNamePrefix);
        executor.setWaitForTasksToCompleteOnShutdown(false);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }
}
