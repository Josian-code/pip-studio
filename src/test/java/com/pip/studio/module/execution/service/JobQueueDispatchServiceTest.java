package com.pip.studio.module.execution.service;

import com.pip.studio.config.redis.RedisConstant;
import com.pip.studio.module.execution.entity.TbJob;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RBlockingQueue;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobQueueDispatchServiceTest {

    @Mock
    private ObjectProvider<RedissonClient> redissonClientProvider;

    @Mock
    private RedissonClient redissonClient;

    @Mock
    private RBlockingQueue<Long> blockingQueue;

    @Mock
    private RBucket<String> pendingMarker;

    @Mock
    private RBlockingQueue<Long> hotspotQueue;

    @Mock
    private RBucket<String> hotspotPendingMarker;

    @Test
    void enqueueOnlyWritesTaskIdToTypedRedisQueue() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.<Long>getBlockingQueue(RedisConstant.TASK_QUEUE + "article_generate")).thenReturn(blockingQueue);
        when(redissonClient.<String>getBucket(RedisConstant.TASK_QUEUE + "article_generate:pending:501"))
                .thenReturn(pendingMarker);
        when(pendingMarker.trySet("pending", 60L, TimeUnit.SECONDS)).thenReturn(true);
        when(blockingQueue.offer(501L)).thenReturn(true);
        TbJob task = task("article_generate", "queued", 501L);

        service().enqueue(task);

        verify(pendingMarker).trySet("pending", 60L, TimeUnit.SECONDS);
        verify(blockingQueue).offer(501L);
    }

    @Test
    void enqueueDeduplicatesTaskAlreadyPendingInRedis() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.<String>getBucket(RedisConstant.TASK_QUEUE + "article_generate:pending:501"))
                .thenReturn(pendingMarker);
        when(pendingMarker.trySet("pending", 60L, TimeUnit.SECONDS)).thenReturn(false);

        service().enqueue(task("article_generate", "queued", 501L));
        service().enqueue(task("article_generate", "queued", 501L));

        verify(pendingMarker, times(2)).trySet("pending", 60L, TimeUnit.SECONDS);
        verify(blockingQueue, never()).offer(501L);
    }

    @Test
    void enqueueSkipsNonQueuedTask() {
        TbJob task = task("article_generate", "running", 501L);

        service().enqueue(task);

        verifyNoInteractions(redissonClientProvider);
        verifyNoInteractions(redissonClient);
        verify(blockingQueue, never()).offer(501L);
    }

    @Test
    void takeTaskMessageBlocksOnTypedRedisQueueAndReturnsTypeWithTaskId() throws Exception {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.<Long>getBlockingQueue(RedisConstant.TASK_QUEUE + "article_generate")).thenReturn(blockingQueue);
        when(redissonClient.<String>getBucket(RedisConstant.TASK_QUEUE + "article_generate:pending:901"))
                .thenReturn(pendingMarker);
        when(blockingQueue.poll()).thenReturn(null);
        when(blockingQueue.poll(2L, TimeUnit.SECONDS)).thenReturn(901L);

        JobQueueDispatchService.QueuedTaskMessage message = service().takeTaskMessage(
                List.of("article_generate"),
                2L,
                TimeUnit.SECONDS
        );

        assertThat(message).isNotNull();
        assertThat(message.taskType()).isEqualTo("article_generate");
        assertThat(message.taskId()).isEqualTo(901L);
        verify(pendingMarker).delete();
    }

    @Test
    void takeTaskMessageRotatesNonBlockingScanAcrossTaskTypes() throws Exception {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.<Long>getBlockingQueue(RedisConstant.TASK_QUEUE + "article_generate"))
                .thenReturn(blockingQueue);
        when(redissonClient.<Long>getBlockingQueue(RedisConstant.TASK_QUEUE + "hotspot_global_refresh"))
                .thenReturn(hotspotQueue);
        when(redissonClient.<String>getBucket(RedisConstant.TASK_QUEUE + "article_generate:pending:101"))
                .thenReturn(pendingMarker);
        when(redissonClient.<String>getBucket(RedisConstant.TASK_QUEUE + "hotspot_global_refresh:pending:201"))
                .thenReturn(hotspotPendingMarker);
        when(blockingQueue.poll()).thenReturn(101L, 102L);
        when(hotspotQueue.poll()).thenReturn(201L);
        JobQueueDispatchService service = service();

        JobQueueDispatchService.QueuedTaskMessage first = service.takeTaskMessage(
                List.of("hotspot_global_refresh", "article_generate"),
                1L,
                TimeUnit.SECONDS
        );
        JobQueueDispatchService.QueuedTaskMessage second = service.takeTaskMessage(
                List.of("hotspot_global_refresh", "article_generate"),
                1L,
                TimeUnit.SECONDS
        );

        assertThat(first).isEqualTo(new JobQueueDispatchService.QueuedTaskMessage("article_generate", 101L));
        assertThat(second).isEqualTo(new JobQueueDispatchService.QueuedTaskMessage("hotspot_global_refresh", 201L));
        verify(pendingMarker).delete();
        verify(hotspotPendingMarker).delete();
    }

    @Test
    void isQueueEmptyReturnsRedisTypedQueueState() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.<Long>getBlockingQueue(RedisConstant.TASK_QUEUE + "hotspot_refresh")).thenReturn(blockingQueue);
        when(blockingQueue.isEmpty()).thenReturn(true);

        assertThat(service().isQueueEmpty("hotspot_refresh")).isTrue();
    }

    private JobQueueDispatchService service() {
        return new JobQueueDispatchService(redissonClientProvider);
    }

    private TbJob task(String type, String status, Long taskId) {
        TbJob task = new TbJob();
        task.setId(taskId);
        task.setType(type);
        task.setStatus(status);
        return task;
    }
}
