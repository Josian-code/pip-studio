package com.pip.studio.module.execution.service;

import com.pip.studio.config.redis.RedisConstant;
import com.pip.studio.module.execution.entity.TbJob;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RBlockingQueue;
import org.redisson.api.RBatch;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * MVP Redis 任务队列封装。Redis 只负责唤醒 worker，任务事实和抢占仍以数据库为准。
 */
@Service
@RequiredArgsConstructor
public class JobQueueDispatchService {

    /**
     * Redis 待投递标记 TTL，单位秒。消息丢失后标记自动过期，数据库恢复扫描可以重新投递。
     */
    private static final long PENDING_MARKER_TTL_SECONDS = 60L;

    private final ObjectProvider<RedissonClient> redissonClientProvider;
    private final AtomicInteger pollCursor = new AtomicInteger(0);

    /**
     * 将排队任务投递到 Redis 队列。
     *
     * @param task 排队任务
     */
    public void enqueue(TbJob task) {
        if (task == null || task.getId() == null || !"queued".equals(JobPayloads.text(task.getStatus()))) {
            return;
        }
        enqueue(task.getType(), task.getId());
    }

    /**
     * 批量投递新建 Job，减少大量渠道同时到期时的 Redis 往返。
     */
    public void enqueueAll(Collection<TbJob> tasks) {
        if (tasks == null || tasks.isEmpty()) {
            return;
        }
        Map<String, List<Long>> idsByType = tasks.stream()
                .filter(task -> task != null
                        && task.getId() != null
                        && "queued".equals(JobPayloads.text(task.getStatus()))
                        && !JobPayloads.text(task.getType()).isBlank())
                .collect(java.util.stream.Collectors.groupingBy(
                        task -> JobPayloads.text(task.getType()),
                        LinkedHashMap::new,
                        java.util.stream.Collectors.mapping(TbJob::getId, java.util.stream.Collectors.toList())
                ));
        if (idsByType.isEmpty()) {
            return;
        }
        try {
            RedissonClient redissonClient = redissonClientProvider.getIfAvailable();
            if (redissonClient == null) {
                return;
            }
            RBatch batch = redissonClient.createBatch();
            idsByType.forEach((taskType, taskIds) -> {
                for (Long taskId : taskIds) {
                    batch.<String>getBucket(pendingMarkerName(taskType, taskId))
                            .setAsync("pending", PENDING_MARKER_TTL_SECONDS, TimeUnit.SECONDS);
                }
                batch.<Long>getBlockingQueue(queueName(taskType)).addAllAsync(taskIds);
            });
            batch.execute();
        } catch (Exception ignored) {
            // 数据库 queued Job 仍是事实源，恢复扫描会补投未成功写入 Redis 的任务。
        }
    }

    /**
     * 将任务 ID 投递到指定任务类型队列。
     *
     * @param taskType 任务类型
     * @param taskId   任务 ID
     */
    public void enqueue(String taskType, Long taskId) {
        String cleanType = JobPayloads.text(taskType);
        if (cleanType.isBlank() || taskId == null) {
            return;
        }
        RBucket<String> pendingMarker = null;
        boolean pendingMarked = false;
        try {
            RedissonClient redissonClient = redissonClientProvider.getIfAvailable();
            if (redissonClient == null) {
                return;
            }
            pendingMarker = redissonClient.getBucket(pendingMarkerName(cleanType, taskId));
            pendingMarked = pendingMarker.trySet(
                    "pending",
                    PENDING_MARKER_TTL_SECONDS,
                    TimeUnit.SECONDS
            );
            if (!pendingMarked) {
                return;
            }
            boolean offered = redissonClient.<Long>getBlockingQueue(queueName(cleanType)).offer(taskId);
            if (!offered) {
                pendingMarker.delete();
                pendingMarked = false;
            }
        } catch (Exception ignored) {
            if (pendingMarked && pendingMarker != null) {
                try {
                    pendingMarker.delete();
                } catch (Exception cleanupIgnored) {
                    // 标记带 TTL，清理失败后会自动过期。
                }
            }
            // Redis 队列只做唤醒；失败时保留数据库 queued Job 事实，等待恢复扫描补投。
        }
    }

    /**
     * 判断指定 typed 队列当前是否为空。Redis 不可用时返回 false，避免数据库恢复任务忙轮询。
     *
     * @param taskType 任务类型
     * @return Redis 可用且队列为空时返回 true
     */
    public boolean isQueueEmpty(String taskType) {
        String cleanType = JobPayloads.text(taskType);
        if (cleanType.isBlank()) {
            return false;
        }
        try {
            RedissonClient redissonClient = redissonClientProvider.getIfAvailable();
            if (redissonClient == null) {
                return false;
            }
            return redissonClient.<Long>getBlockingQueue(queueName(cleanType)).isEmpty();
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * 从多个 Redis typed 队列中阻塞等待一个 Job ID。
     *
     * @param taskTypes 任务类型集合
     * @param timeout   单个队列最大等待时间
     * @param unit      等待时间单位
     * @return 队列消息；没有消息或 Redis 不可用时返回 null
     * @throws InterruptedException 线程被中断时抛出
     */
    public QueuedTaskMessage takeTaskMessage(Collection<String> taskTypes, long timeout, TimeUnit unit) throws InterruptedException {
        if (taskTypes == null || taskTypes.isEmpty()) {
            return null;
        }
        RedissonClient redissonClient;
        try {
            redissonClient = redissonClientProvider.getIfAvailable();
        } catch (Exception ex) {
            return null;
        }
        if (redissonClient == null) {
            return null;
        }
        long safeTimeout = Math.max(1L, timeout);
        TimeUnit safeUnit = unit == null ? TimeUnit.SECONDS : unit;
        var cleanTaskTypes = taskTypes.stream()
                .map(JobPayloads::text)
                .filter(taskType -> !taskType.isBlank())
                .distinct()
                .sorted()
                .toList();
        if (cleanTaskTypes.isEmpty()) {
            return null;
        }
        int startIndex = Math.floorMod(pollCursor.getAndIncrement(), cleanTaskTypes.size());
        for (int offset = 0; offset < cleanTaskTypes.size(); offset++) {
            String cleanType = cleanTaskTypes.get((startIndex + offset) % cleanTaskTypes.size());
            Long taskId = redissonClient.<Long>getBlockingQueue(queueName(cleanType)).poll();
            if (taskId != null) {
                deletePendingMarker(redissonClient, cleanType, taskId);
                return new QueuedTaskMessage(cleanType, taskId);
            }
        }
        String blockingTaskType = cleanTaskTypes.get(startIndex);
        RBlockingQueue<Long> blockingQueue = redissonClient.getBlockingQueue(queueName(blockingTaskType));
        Long taskId = blockingQueue.poll(safeTimeout, safeUnit);
        if (taskId != null) {
            deletePendingMarker(redissonClient, blockingTaskType, taskId);
            return new QueuedTaskMessage(blockingTaskType, taskId);
        }
        return null;
    }

    private String queueName(String taskType) {
        return RedisConstant.TASK_QUEUE + taskType;
    }

    private String pendingMarkerName(String taskType, Long taskId) {
        return queueName(taskType) + ":pending:" + taskId;
    }

    private void deletePendingMarker(RedissonClient redissonClient, String taskType, Long taskId) {
        try {
            redissonClient.<String>getBucket(pendingMarkerName(taskType, taskId)).delete();
        } catch (Exception ignored) {
            // 标记带 TTL，清理失败不阻塞当前消费。
        }
    }

    /**
     * Redis 队列消息。消息只包含任务类型和 Job ID，不包含业务快照。
     *
     * @param taskType 任务类型
     * @param taskId   Job ID
     */
    public record QueuedTaskMessage(String taskType, Long taskId) {
    }
}
