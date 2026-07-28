package com.pip.studio.module.execution.service;

import com.pip.studio.module.execution.model.dto.QueueSettingsSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RPermitExpirableSemaphore;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobRedisQueueWorkerServiceTest {

    @Mock
    private ObjectProvider<RedissonClient> redissonClientProvider;

    @Mock
    private ObjectProvider<JobQueueTaskHandler> handlerProvider;

    @Mock
    private RedissonClient redissonClient;

    @Mock
    private RPermitExpirableSemaphore queueSemaphore;

    @Mock
    private RPermitExpirableSemaphore groupSemaphore;

    @Mock
    private JobQueueDispatchService jobQueueDispatchService;

    @Mock
    private JobCenterService jobCenterService;

    @Mock
    private ThreadPoolTaskExecutor jobQueueExecutor;

    @Test
    void startConsumersRoutesRedisMessageToMatchingHandlerWithQueueSlot() throws Exception {
        StubHandler articleHandler = new StubHandler("article_generate");
        QueueSettingsSnapshot settings = QueueSettingsSnapshot.builder()
                .dispatchEnabled(true)
                .maxConcurrency(1)
                .pollIntervalSeconds(1)
                .build();
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getPermitExpirableSemaphore("pip-studio:task:queue:global-concurrency:1")).thenReturn(queueSemaphore);
        when(redissonClient.getPermitExpirableSemaphore("pip-studio:task:queue:group-concurrency:general:1"))
                .thenReturn(groupSemaphore);
        when(queueSemaphore.tryAcquire(0L, 1200L, TimeUnit.SECONDS)).thenReturn("permit-1");
        when(groupSemaphore.tryAcquire(0L, 1200L, TimeUnit.SECONDS)).thenReturn("group-permit-1");
        when(handlerProvider.orderedStream()).thenReturn(List.<JobQueueTaskHandler>of(articleHandler).stream());
        when(jobCenterService.queueSettings()).thenReturn(settings);
        when(jobCenterService.tryAcquireQueueSlot(settings, "article_generate")).thenReturn(true);
        AtomicReference<JobRedisQueueWorkerService> serviceRef = new AtomicReference<>();
        when(jobQueueDispatchService.takeTaskMessage(any(), eq(1L), eq(TimeUnit.SECONDS))).thenAnswer(invocation -> {
            serviceRef.get().stopConsumers();
            return new JobQueueDispatchService.QueuedTaskMessage("article_generate", 501L);
        });
        ArgumentCaptor<Runnable> workerCaptor = ArgumentCaptor.forClass(Runnable.class);
        doAnswer(invocation -> null).when(jobQueueExecutor).execute(workerCaptor.capture());

        JobRedisQueueWorkerService service = service();
        serviceRef.set(service);
        service.startConsumers();
        workerCaptor.getValue().run();

        assertThat(articleHandler.handledTaskId).isEqualTo(501L);
        verify(jobCenterService).releaseQueueSlot("article_generate");
        verify(groupSemaphore).tryRelease("group-permit-1");
        verify(queueSemaphore).tryRelease("permit-1");
        var ordered = inOrder(jobQueueDispatchService, jobCenterService, queueSemaphore, groupSemaphore);
        ordered.verify(jobQueueDispatchService).takeTaskMessage(any(), eq(1L), eq(TimeUnit.SECONDS));
        ordered.verify(jobCenterService).tryAcquireQueueSlot(settings, "article_generate");
        ordered.verify(queueSemaphore).tryAcquire(0L, 1200L, TimeUnit.SECONDS);
        ordered.verify(groupSemaphore).tryAcquire(0L, 1200L, TimeUnit.SECONDS);
    }

    @Test
    void startConsumersRequeuesMessageWhenClusterQueueSlotIsBusy() throws Exception {
        StubHandler articleHandler = new StubHandler("article_generate");
        QueueSettingsSnapshot settings = QueueSettingsSnapshot.builder()
                .dispatchEnabled(true)
                .maxConcurrency(1)
                .pollIntervalSeconds(1)
                .build();
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getPermitExpirableSemaphore("pip-studio:task:queue:global-concurrency:1")).thenReturn(queueSemaphore);
        when(handlerProvider.orderedStream()).thenReturn(List.<JobQueueTaskHandler>of(articleHandler).stream());
        AtomicReference<JobRedisQueueWorkerService> serviceRef = new AtomicReference<>();
        when(jobCenterService.queueSettings()).thenReturn(settings);
        when(jobCenterService.tryAcquireQueueSlot(settings, "article_generate")).thenReturn(true);
        when(jobQueueDispatchService.takeTaskMessage(any(), eq(1L), eq(TimeUnit.SECONDS)))
                .thenReturn(new JobQueueDispatchService.QueuedTaskMessage("article_generate", 501L));
        when(queueSemaphore.tryAcquire(0L, 1200L, TimeUnit.SECONDS)).thenAnswer(invocation -> {
            serviceRef.get().stopConsumers();
            return null;
        });
        ArgumentCaptor<Runnable> workerCaptor = ArgumentCaptor.forClass(Runnable.class);
        doAnswer(invocation -> null).when(jobQueueExecutor).execute(workerCaptor.capture());

        JobRedisQueueWorkerService service = service();
        serviceRef.set(service);
        service.startConsumers();
        workerCaptor.getValue().run();

        assertThat(articleHandler.handledTaskId).isNull();
        verify(jobQueueDispatchService).enqueue("article_generate", 501L);
        verify(jobCenterService).releaseQueueSlot("article_generate");
    }

    @Test
    void emptyQueueDoesNotAcquireLocalOrClusterExecutionSlot() throws Exception {
        StubHandler articleHandler = new StubHandler("article_generate");
        QueueSettingsSnapshot settings = QueueSettingsSnapshot.builder()
                .dispatchEnabled(true)
                .maxConcurrency(1)
                .pollIntervalSeconds(1)
                .build();
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(handlerProvider.orderedStream()).thenReturn(List.<JobQueueTaskHandler>of(articleHandler).stream());
        AtomicReference<JobRedisQueueWorkerService> serviceRef = new AtomicReference<>();
        when(jobCenterService.queueSettings()).thenReturn(settings);
        when(jobQueueDispatchService.takeTaskMessage(any(), eq(1L), eq(TimeUnit.SECONDS))).thenAnswer(invocation -> {
            serviceRef.get().stopConsumers();
            return null;
        });
        ArgumentCaptor<Runnable> workerCaptor = ArgumentCaptor.forClass(Runnable.class);
        doAnswer(invocation -> null).when(jobQueueExecutor).execute(workerCaptor.capture());

        JobRedisQueueWorkerService service = service();
        serviceRef.set(service);
        service.startConsumers();
        workerCaptor.getValue().run();

        verify(jobCenterService, never()).tryAcquireQueueSlot(settings, "article_generate");
        verify(redissonClient, never()).getPermitExpirableSemaphore(anyString());
    }

    @Test
    void hotspotRefreshUsesDedicatedClusterTaskGroupQuota() throws Exception {
        StubHandler hotspotHandler = new StubHandler("hotspot_global_refresh");
        QueueSettingsSnapshot settings = QueueSettingsSnapshot.builder()
                .dispatchEnabled(true)
                .maxConcurrency(4)
                .hotspotReservedPercent(25)
                .generalReservedPercent(25)
                .pollIntervalSeconds(1)
                .build();
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getPermitExpirableSemaphore("pip-studio:task:queue:global-concurrency:4"))
                .thenReturn(queueSemaphore);
        when(redissonClient.getPermitExpirableSemaphore("pip-studio:task:queue:group-concurrency:hotspot-refresh:3"))
                .thenReturn(groupSemaphore);
        when(queueSemaphore.tryAcquire(0L, 1200L, TimeUnit.SECONDS)).thenReturn("permit-1");
        when(groupSemaphore.tryAcquire(0L, 1200L, TimeUnit.SECONDS)).thenReturn("hotspot-permit-1");
        when(handlerProvider.orderedStream()).thenReturn(List.<JobQueueTaskHandler>of(hotspotHandler).stream());
        when(jobCenterService.queueSettings()).thenReturn(settings);
        when(jobCenterService.tryAcquireQueueSlot(settings, "hotspot_global_refresh")).thenReturn(true);
        AtomicReference<JobRedisQueueWorkerService> serviceRef = new AtomicReference<>();
        when(jobQueueDispatchService.takeTaskMessage(any(), eq(1L), eq(TimeUnit.SECONDS))).thenAnswer(invocation -> {
            serviceRef.get().stopConsumers();
            return new JobQueueDispatchService.QueuedTaskMessage("hotspot_global_refresh", 601L);
        });
        ArgumentCaptor<Runnable> workerCaptor = ArgumentCaptor.forClass(Runnable.class);
        doAnswer(invocation -> null).when(jobQueueExecutor).execute(workerCaptor.capture());

        JobRedisQueueWorkerService service = service();
        serviceRef.set(service);
        service.startConsumers();
        workerCaptor.getValue().run();

        assertThat(hotspotHandler.handledTaskId).isEqualTo(601L);
        verify(groupSemaphore).trySetPermits(3);
        verify(groupSemaphore).tryRelease("hotspot-permit-1");
        verify(jobCenterService).releaseQueueSlot("hotspot_global_refresh");
    }

    @Test
    void startConsumersSkipsWhenRedissonUnavailable() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(null);

        service().startConsumers();

        verify(jobQueueExecutor, never()).execute(any());
    }

    @Test
    void consumerCountIsCappedByExecutorCapacity() {
        StubHandler articleHandler = new StubHandler("article_generate");
        QueueSettingsSnapshot settings = QueueSettingsSnapshot.builder()
                .dispatchEnabled(true)
                .maxConcurrency(64)
                .pollIntervalSeconds(1)
                .build();
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(handlerProvider.orderedStream()).thenReturn(List.<JobQueueTaskHandler>of(articleHandler).stream());
        when(jobCenterService.queueSettings()).thenReturn(settings);
        when(jobQueueExecutor.getMaxPoolSize()).thenReturn(32);

        service().startConsumers();

        verify(jobQueueExecutor, times(32)).execute(any());
    }

    private JobRedisQueueWorkerService service() {
        return new JobRedisQueueWorkerService(
                redissonClientProvider,
                handlerProvider,
                jobQueueDispatchService,
                jobCenterService,
                jobQueueExecutor
        );
    }

    private static class StubHandler implements JobQueueTaskHandler {

        private final String taskType;
        private Long handledTaskId;

        private StubHandler(String taskType) {
            this.taskType = taskType;
        }

        @Override
        public List<String> supportedTaskTypes() {
            return List.of(taskType);
        }

        @Override
        public boolean handleQueuedJob(Long taskId) {
            handledTaskId = taskId;
            return true;
        }
    }
}
