package com.pip.studio.module.execution.service;

import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.telemetry.HotspotCollectionTelemetry;
import com.pip.studio.config.redis.RedisConstant;
import jakarta.annotation.PreDestroy;
import com.pip.studio.module.execution.model.dto.QueueSettingsSnapshot;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RPermitExpirableSemaphore;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Redis Job 队列阻塞消费服务。Redis 只保存 Job ID，业务事实、状态和租约仍以数据库为准。
 */
@Slf4j
@Service
public class JobRedisQueueWorkerService {

    /**
     * Redis 消费线程数量上限，实际执行并发仍由队列配置 maxConcurrency 控制。
     */
    private static final int MAX_CONSUMER_COUNT = QueueSettingsSnapshot.MAX_CONCURRENCY;
    /**
     * 分布式队列槽位最短租约，单位秒。覆盖热点刷新 15 分钟 Job，避免正常执行时槽位提前过期。
     */
    private static final int MIN_DISTRIBUTED_SLOT_LEASE_SECONDS = 1200;
    /**
     * 分布式队列槽位最长租约，单位秒。进程崩溃后最多等待该时间自动释放槽位。
     */
    private static final int MAX_DISTRIBUTED_SLOT_LEASE_SECONDS = 3600;
    /**
     * 已取出的消息暂时无法执行时的退让时间，避免同一受限任务在队列中高频空转。
     */
    private static final long REQUEUE_BACKOFF_MILLIS = 500L;

    private final ObjectProvider<RedissonClient> redissonClientProvider;
    private final ObjectProvider<JobQueueTaskHandler> handlerProvider;
    private final JobQueueDispatchService jobQueueDispatchService;
    private final JobCenterService jobCenterService;
    private final ThreadPoolTaskExecutor jobQueueExecutor;
    private final AtomicBoolean started = new AtomicBoolean(false);
    private volatile boolean stopping = false;
    private Map<String, JobQueueTaskHandler> handlerByTaskType = Map.of();
    private HotspotCollectionTelemetry telemetry;

    public JobRedisQueueWorkerService(
            ObjectProvider<RedissonClient> redissonClientProvider,
            ObjectProvider<JobQueueTaskHandler> handlerProvider,
            JobQueueDispatchService jobQueueDispatchService,
            JobCenterService jobCenterService,
            @Qualifier("jobQueueExecutor") ThreadPoolTaskExecutor jobQueueExecutor
    ) {
        this.redissonClientProvider = redissonClientProvider;
        this.handlerProvider = handlerProvider;
        this.jobQueueDispatchService = jobQueueDispatchService;
        this.jobCenterService = jobCenterService;
        this.jobQueueExecutor = jobQueueExecutor;
    }

    @Autowired(required = false)
    public void setTelemetry(HotspotCollectionTelemetry telemetry) {
        this.telemetry = telemetry;
    }

    /**
     * 应用启动成功后才消费任务，避免端口绑定失败时仍领取任务并访问已关闭的数据库连接池。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void startConsumers() {
        RedissonClient redissonClient = redissonClientProvider.getIfAvailable();
        if (redissonClient == null || !started.compareAndSet(false, true)) {
            return;
        }
        handlerByTaskType = buildHandlerIndex(handlerProvider);
        if (handlerByTaskType.isEmpty()) {
            log.warn("Job Redis queue worker skipped because no task handlers are registered.");
            return;
        }
        QueueSettingsSnapshot settings = jobCenterService.queueSettings();
        int configuredConsumerCount = Math.max(
                1,
                Math.min(MAX_CONSUMER_COUNT, settings.maxConcurrencyValue())
        );
        int executorCapacity = Math.max(1, jobQueueExecutor.getMaxPoolSize());
        int consumerCount = Math.min(configuredConsumerCount, executorCapacity);
        if (consumerCount < configuredConsumerCount) {
            log.warn(
                    "Job Redis queue worker concurrency {} is capped by executor capacity {}.",
                    configuredConsumerCount,
                    executorCapacity
            );
        }
        for (int i = 0; i < consumerCount; i++) {
            int workerIndex = i + 1;
            jobQueueExecutor.execute(() -> consumeLoop(workerIndex));
        }
        log.info("Job Redis queue worker started with {} consumers for {} task types.", consumerCount, handlerByTaskType.size());
    }

    /**
     * 容器关闭时先退出消费循环，让线程池在数据库等依赖销毁前完成停机。
     */
    @EventListener(ContextClosedEvent.class)
    @PreDestroy
    public void stopConsumers() {
        stopping = true;
    }

    private void consumeLoop(int workerIndex) {
        while (!stopping) {
            try {
                QueueSettingsSnapshot settings = jobCenterService.queueSettings();
                if (!settings.dispatchEnabledValue()) {
                    sleepQuietly();
                    continue;
                }
                JobQueueDispatchService.QueuedTaskMessage message = jobQueueDispatchService.takeTaskMessage(
                        handlerByTaskType.keySet(),
                        settings.pollIntervalSecondsValue(),
                        TimeUnit.SECONDS
                );
                if (message == null) {
                    continue;
                }
                if (!jobCenterService.tryAcquireQueueSlot(settings, message.taskType())) {
                    requeueMessage(message);
                    sleepQuietly(REQUEUE_BACKOFF_MILLIS);
                    continue;
                }
                try {
                    QueuePermit distributedPermit = acquireDistributedQueueSlot(settings, message.taskType());
                    if (!distributedPermit.acquired()) {
                        requeueMessage(message);
                        sleepQuietly(REQUEUE_BACKOFF_MILLIS);
                        continue;
                    }
                    try (distributedPermit) {
                        if (!handleMessage(message)) {
                            sleepQuietly(REQUEUE_BACKOFF_MILLIS);
                        }
                    }
                } finally {
                    jobCenterService.releaseQueueSlot(message.taskType());
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                stopping = true;
            } catch (Exception ex) {
                log.warn("Job Redis queue consumer {} failed to process message.", workerIndex, ex);
            }
        }
    }

    private boolean handleMessage(JobQueueDispatchService.QueuedTaskMessage message) {
        JobQueueTaskHandler handler = handlerByTaskType.get(message.taskType());
        if (handler == null || message.taskId() == null) {
            return false;
        }
        if (telemetry == null || !HotspotJobTypeEnum.isRefreshTask(message.taskType())) {
            return handler.handleQueuedJob(message.taskId());
        }
        return telemetry.observe(
                HotspotCollectionTelemetry.JOB_DEQUEUE,
                "unknown",
                "unknown",
                () -> handler.handleQueuedJob(message.taskId())
        );
    }

    private void requeueMessage(JobQueueDispatchService.QueuedTaskMessage message) {
        if (message == null || message.taskId() == null) {
            return;
        }
        jobQueueDispatchService.enqueue(message.taskType(), message.taskId());
    }

    private QueuePermit acquireDistributedQueueSlot(QueueSettingsSnapshot settings, String taskType) {
        RedissonClient redissonClient;
        try {
            redissonClient = redissonClientProvider.getIfAvailable();
        } catch (Exception ex) {
            return QueuePermit.busy();
        }
        if (redissonClient == null) {
            return QueuePermit.localOnly();
        }
        QueueSettingsSnapshot effectiveSettings = settings == null
                ? QueueSettingsSnapshot.builder().build()
                : settings;
        int maxConcurrency = effectiveSettings.maxConcurrencyValue();
        boolean hotspotRefresh = HotspotJobTypeEnum.isRefreshTask(taskType);
        String taskGroup = hotspotRefresh ? "hotspot-refresh" : "general";
        int groupConcurrency = hotspotRefresh
                ? effectiveSettings.hotspotMaxConcurrencyValue()
                : effectiveSettings.generalMaxConcurrencyValue();
        int leaseSeconds = distributedSlotLeaseSeconds(settings);
        RPermitExpirableSemaphore globalSemaphore = null;
        String globalPermitId = "";
        RPermitExpirableSemaphore groupSemaphore = null;
        String groupPermitId = "";
        try {
            globalSemaphore = redissonClient.getPermitExpirableSemaphore(
                    RedisConstant.TASK_QUEUE_GLOBAL_CONCURRENCY + maxConcurrency
            );
            if (globalSemaphore == null) {
                return QueuePermit.busy();
            }
            globalSemaphore.trySetPermits(maxConcurrency);
            globalPermitId = globalSemaphore.tryAcquire(0L, leaseSeconds, TimeUnit.SECONDS);
            if (globalPermitId == null) {
                return QueuePermit.busy();
            }
            groupSemaphore = redissonClient.getPermitExpirableSemaphore(
                    RedisConstant.TASK_QUEUE_GROUP_CONCURRENCY + taskGroup + ":" + groupConcurrency
            );
            if (groupSemaphore == null) {
                releasePermit(globalSemaphore, globalPermitId);
                return QueuePermit.busy();
            }
            groupSemaphore.trySetPermits(groupConcurrency);
            groupPermitId = groupSemaphore.tryAcquire(0L, leaseSeconds, TimeUnit.SECONDS);
            if (groupPermitId == null) {
                releasePermit(globalSemaphore, globalPermitId);
                return QueuePermit.busy();
            }
            return new QueuePermit(
                    true,
                    globalSemaphore,
                    globalPermitId,
                    groupSemaphore,
                    groupPermitId
            );
        } catch (InterruptedException ex) {
            releasePermit(groupSemaphore, groupPermitId);
            releasePermit(globalSemaphore, globalPermitId);
            Thread.currentThread().interrupt();
            stopping = true;
            return QueuePermit.busy();
        } catch (Exception ex) {
            releasePermit(groupSemaphore, groupPermitId);
            releasePermit(globalSemaphore, globalPermitId);
            log.warn("Job Redis queue distributed concurrency slot acquire failed.", ex);
            return QueuePermit.busy();
        }
    }

    private void releasePermit(RPermitExpirableSemaphore semaphore, String permitId) {
        if (semaphore == null || permitId == null || permitId.isBlank()) {
            return;
        }
        try {
            semaphore.tryRelease(permitId);
        } catch (Exception ignored) {
            // Redis 槽位有租约兜底；释放失败时等待自动过期。
        }
    }

    private int distributedSlotLeaseSeconds(QueueSettingsSnapshot settings) {
        int timeoutSeconds = settings == null ? 300 : settings.defaultTimeoutSecondsValue();
        int graceSeconds = settings == null ? 10 : settings.graceTimeoutSecondsValue();
        int leaseSeconds = timeoutSeconds + graceSeconds;
        return Math.max(MIN_DISTRIBUTED_SLOT_LEASE_SECONDS, Math.min(MAX_DISTRIBUTED_SLOT_LEASE_SECONDS, leaseSeconds));
    }

    private Map<String, JobQueueTaskHandler> buildHandlerIndex(ObjectProvider<JobQueueTaskHandler> handlers) {
        Map<String, JobQueueTaskHandler> index = new HashMap<>();
        for (JobQueueTaskHandler handler : handlers.orderedStream().toList()) {
            if (handler == null || handler.supportedTaskTypes() == null) {
                continue;
            }
            for (String taskType : handler.supportedTaskTypes()) {
                String cleanType = JobPayloads.text(taskType);
                if (!cleanType.isBlank()) {
                    index.put(cleanType, handler);
                }
            }
        }
        return Map.copyOf(index);
    }

    private void sleepQuietly() {
        sleepQuietly(TimeUnit.SECONDS.toMillis(1L));
    }

    private void sleepQuietly(long millis) {
        try {
            TimeUnit.MILLISECONDS.sleep(Math.max(1L, millis));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            stopping = true;
        }
    }

    private record QueuePermit(
            boolean acquired,
            RPermitExpirableSemaphore globalSemaphore,
            String globalPermitId,
            RPermitExpirableSemaphore groupSemaphore,
            String groupPermitId
    ) implements AutoCloseable {

        private static QueuePermit busy() {
            return new QueuePermit(false, null, "", null, "");
        }

        private static QueuePermit localOnly() {
            return new QueuePermit(true, null, "", null, "");
        }

        @Override
        public void close() {
            release(groupSemaphore, groupPermitId);
            release(globalSemaphore, globalPermitId);
        }

        private void release(RPermitExpirableSemaphore semaphore, String permitId) {
            if (semaphore == null || permitId == null || permitId.isBlank()) {
                return;
            }
            try {
                semaphore.tryRelease(permitId);
            } catch (Exception ignored) {
                // Redis 槽位有租约兜底；释放失败时等待自动过期。
            }
        }
    }
}
