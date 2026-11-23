package com.pip.studio.module.execution.service;

import com.pip.studio.module.execution.model.dto.QueueSettingsSnapshot;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RedissonClient;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.web.server.PortInUseException;
import org.springframework.boot.web.server.WebServer;
import org.springframework.boot.web.servlet.ServletContextInitializer;
import org.springframework.boot.web.servlet.context.AnnotationConfigServletWebServerApplicationContext;
import org.springframework.boot.web.servlet.server.ServletWebServerFactory;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class JobRedisQueueWorkerLifecycleTest {

    private final JobQueueTaskHandler handler = mock(JobQueueTaskHandler.class);
    private final JobQueueDispatchService dispatcher = mock(JobQueueDispatchService.class);
    private final JobCenterService jobCenter = mock(JobCenterService.class);
    private final ThreadPoolTaskExecutor executor = mock(ThreadPoolTaskExecutor.class);

    @Test
    void consumersWaitForApplicationReadyAndStartOnlyOnce() {
        configured(new ApplicationContextRunner()).run(context -> {
            assertThat(context).hasNotFailed();
            verifyNoInteractions(handler, jobCenter, dispatcher);
            verify(executor, never()).execute(any(Runnable.class));

            ApplicationReadyEvent ready = new ApplicationReadyEvent(
                    new SpringApplication(), new String[0], context.getSourceApplicationContext(), Duration.ZERO
            );
            context.publishEvent(ready);
            context.publishEvent(ready);

            verify(executor, times(1)).execute(any(Runnable.class));
            verify(jobCenter, times(1)).queueSettings();
            verifyNoInteractions(dispatcher);
        });
    }

    @Test
    void portConflictDoesNotStartConsumersOrReadQueueSettings() {
        WebServer webServer = mock(WebServer.class);
        ServletWebServerFactory factory = mock(ServletWebServerFactory.class);
        when(factory.getWebServer(any(ServletContextInitializer[].class))).thenReturn(webServer);
        doThrow(new PortInUseException(9999)).when(webServer).start();

        configured(new ApplicationContextRunner(AnnotationConfigServletWebServerApplicationContext::new))
                .withBean(ServletWebServerFactory.class, () -> factory)
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(PortInUseException.class);
                    verifyNoInteractions(handler, jobCenter, dispatcher);
                    verify(executor, never()).execute(any(Runnable.class));
                });
    }

    @Test
    void contextCloseStopsConsumersBeforeBeanDestruction() {
        configured(new ApplicationContextRunner()).run(context -> {
            context.publishEvent(new ApplicationReadyEvent(
                    new SpringApplication(), new String[0], context.getSourceApplicationContext(), Duration.ZERO
            ));
            ArgumentCaptor<Runnable> consumer = ArgumentCaptor.forClass(Runnable.class);
            verify(executor).execute(consumer.capture());
            JobRedisQueueWorkerService worker = context.getBean(JobRedisQueueWorkerService.class);
            // 退出钩子失效时让测试正常报错，避免留下无限消费循环。
            when(dispatcher.takeTaskMessage(any(), anyLong(), any())).thenAnswer(invocation -> {
                worker.stopConsumers();
                return null;
            });

            context.publishEvent(new ContextClosedEvent(context.getSourceApplicationContext()));
            consumer.getValue().run();

            verify(jobCenter, times(1)).queueSettings();
            verifyNoInteractions(dispatcher);
        });
    }

    private ApplicationContextRunner configured(ApplicationContextRunner runner) {
        when(handler.supportedTaskTypes()).thenReturn(List.of("article_generate"));
        when(jobCenter.queueSettings()).thenReturn(QueueSettingsSnapshot.builder()
                .dispatchEnabled(true).maxConcurrency(1).build());
        return runner
                .withBean(RedissonClient.class, () -> mock(RedissonClient.class))
                .withBean(JobQueueTaskHandler.class, () -> handler)
                .withBean(JobQueueDispatchService.class, () -> dispatcher)
                .withBean(JobCenterService.class, () -> jobCenter)
                .withBean("jobQueueExecutor", ThreadPoolTaskExecutor.class, () -> executor)
                .withBean(JobRedisQueueWorkerService.class);
    }
}
