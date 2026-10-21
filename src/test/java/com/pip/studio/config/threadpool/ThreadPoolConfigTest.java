package com.pip.studio.config.threadpool;

import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.util.concurrent.SynchronousQueue;

import static org.assertj.core.api.Assertions.assertThat;

class ThreadPoolConfigTest {

    @Test
    void jobQueueExecutorDoesNotQueueLongLivedConsumerLoops() {
        ThreadPoolTaskExecutor executor = new ThreadPoolConfig().jobQueueExecutor();
        try {
            assertThat(executor.getCorePoolSize()).isEqualTo(16);
            assertThat(executor.getMaxPoolSize()).isEqualTo(64);
            assertThat(executor.getThreadPoolExecutor().getQueue()).isInstanceOf(SynchronousQueue.class);
        } finally {
            executor.shutdown();
        }
    }

    @Test
    void hotspotExecutorsAreBoundedAndSeparated() {
        ThreadPoolTaskExecutor fetch = new ThreadPoolConfig().hotspotFetchExecutor();
        ThreadPoolTaskExecutor persistence = new ThreadPoolConfig().hotspotPersistenceExecutor();
        try {
            assertThat(fetch.getCorePoolSize()).isEqualTo(16);
            assertThat(fetch.getMaxPoolSize()).isEqualTo(64);
            assertThat(fetch.getThreadPoolExecutor().getQueue().remainingCapacity()).isEqualTo(64);
            assertThat(fetch.getThreadNamePrefix()).isEqualTo("hotspot-fetch-");

            assertThat(persistence.getCorePoolSize()).isEqualTo(4);
            assertThat(persistence.getMaxPoolSize()).isEqualTo(16);
            assertThat(persistence.getThreadPoolExecutor().getQueue().remainingCapacity()).isEqualTo(128);
            assertThat(persistence.getThreadNamePrefix()).isEqualTo("hotspot-persist-");
        } finally {
            fetch.shutdown();
            persistence.shutdown();
        }
    }

    @Test
    void blockedMaintenanceDoesNotDelayCollectionScheduling() throws Exception {
        var config = new ThreadPoolConfig();
        var maintenance = config.inspirationMaintenanceScheduler();
        var normal = config.taskScheduler();
        var entered = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var collectionRan = new java.util.concurrent.CountDownLatch(1);
        try {
            maintenance.execute(() -> {
                entered.countDown();
                try { release.await(); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            });
            assertThat(entered.await(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            normal.schedule(collectionRan::countDown, java.time.Instant.now());
            assertThat(collectionRan.await(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        } finally {
            release.countDown();
            maintenance.shutdown();
            normal.shutdown();
        }
    }

    @Test
    void jobLeaseHeartbeatUsesIndependentScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolConfig().jobLeaseHeartbeatScheduler();
        try {
            assertThat(scheduler.getScheduledThreadPoolExecutor().getCorePoolSize()).isEqualTo(2);
            assertThat(scheduler.getThreadNamePrefix()).isEqualTo("job-lease-heartbeat-");
        } finally {
            scheduler.shutdown();
        }
    }
}
