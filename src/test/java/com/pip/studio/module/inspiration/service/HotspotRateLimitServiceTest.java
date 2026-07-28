package com.pip.studio.module.inspiration.service;

import com.pip.studio.config.redis.RedisConstant;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import com.pip.studio.module.inspiration.service.limit.HotspotRateLimitService;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RBucket;
import org.redisson.api.RLock;
import org.redisson.api.RMapCache;
import org.redisson.api.RPermitExpirableSemaphore;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;

import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotRateLimitServiceTest {

    @Mock
    private ObjectProvider<RedissonClient> redissonClientProvider;

    @Mock
    private RedissonClient redissonClient;

    @Mock
    private RBucket<String> bucket;

    @Mock
    private RAtomicLong minuteCounter;

    @Mock
    private RAtomicLong hourCounter;

    @Mock
    private RAtomicLong workspaceExpansionCounter;
    @Mock
    private RAtomicLong viewedSourceCounter;
    @Mock
    private RMapCache<Long, String> viewedSourceMap;
    @Mock
    private RLock viewedSourceLock;

    @Mock
    private RPermitExpirableSemaphore globalRefreshSemaphore;

    @Mock
    private RPermitExpirableSemaphore platformRefreshSemaphore;

    @Mock
    private RPermitExpirableSemaphore domainRefreshSemaphore;

    @Mock
    private RPermitExpirableSemaphore proxyExitRefreshSemaphore;

    @Mock
    private RPermitExpirableSemaphore bridgeRefreshSemaphore;

    @Mock
    private RPermitExpirableSemaphore adapterRefreshSemaphore;

    @Test
    void acquireWorkspaceRefreshAllowsFirstRequestAndBlocksSecondWithinCooldown() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.<String>getBucket(RedisConstant.HOTSPOT_RATE_LIMIT_WORKSPACE_REFRESH + "100")).thenReturn(bucket);
        when(bucket.trySet(anyString(), eq(60L), eq(TimeUnit.SECONDS)))
                .thenReturn(true)
                .thenReturn(false);
        when(bucket.remainTimeToLive()).thenReturn(43_000L);
        HotspotRateLimitService service = new HotspotRateLimitService(redissonClientProvider);

        HotspotRateLimitService.RateLimitResult first = service.acquireWorkspaceRefresh(100L);
        HotspotRateLimitService.RateLimitResult second = service.acquireWorkspaceRefresh(100L);

        assertThat(first.allowed()).isTrue();
        assertThat(first.cooldownSeconds()).isZero();
        assertThat(second.allowed()).isFalse();
        assertThat(second.cooldownSeconds()).isEqualTo(43);
        assertThat(second.retryAfterAt()).isNotBlank();
    }

    @Test
    void acquireChannelRefreshUsesWorkspaceAndChannelKeyInRedisKey() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.<String>getBucket(RedisConstant.HOTSPOT_RATE_LIMIT_CHANNEL_REFRESH + "100:producthunt-today"))
                .thenReturn(bucket);
        when(bucket.trySet(anyString(), eq(30L), eq(TimeUnit.SECONDS))).thenReturn(true);
        HotspotRateLimitService service = new HotspotRateLimitService(redissonClientProvider);

        HotspotRateLimitService.RateLimitResult result = service.acquireChannelRefresh(100L, "producthunt-today");

        assertThat(result.allowed()).isTrue();
        verify(redissonClient).getBucket(RedisConstant.HOTSPOT_RATE_LIMIT_CHANNEL_REFRESH + "100:producthunt-today");
    }

    @Test
    void refreshExecutionPermitUsesLayeredDistributedSemaphores() throws Exception {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getPermitExpirableSemaphore(RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_GLOBAL))
                .thenReturn(globalRefreshSemaphore);
        when(redissonClient.getPermitExpirableSemaphore(
                RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_PLATFORM + "platform-1"
        )).thenReturn(platformRefreshSemaphore);
        when(redissonClient.getPermitExpirableSemaphore(
                RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_DOMAIN + "api.example.com"
        )).thenReturn(domainRefreshSemaphore);
        when(redissonClient.getPermitExpirableSemaphore(
                RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_BRIDGE + "rsshub-main"
        )).thenReturn(bridgeRefreshSemaphore);
        when(redissonClient.getPermitExpirableSemaphore(
                RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_ADAPTER + "douyin-public"
        )).thenReturn(adapterRefreshSemaphore);
        when(globalRefreshSemaphore.tryAcquire(eq(0L), anyLong(), eq(TimeUnit.SECONDS))).thenReturn("global-permit");
        when(platformRefreshSemaphore.tryAcquire(eq(0L), anyLong(), eq(TimeUnit.SECONDS))).thenReturn("platform-permit");
        when(domainRefreshSemaphore.tryAcquire(eq(0L), anyLong(), eq(TimeUnit.SECONDS))).thenReturn("domain-permit");
        when(bridgeRefreshSemaphore.tryAcquire(eq(0L), anyLong(), eq(TimeUnit.SECONDS))).thenReturn("bridge-permit");
        when(adapterRefreshSemaphore.tryAcquire(eq(0L), anyLong(), eq(TimeUnit.SECONDS))).thenReturn("adapter-permit");
        HotspotRateLimitService service = new HotspotRateLimitService(redissonClientProvider);

        HotspotRateLimitService.RefreshExecutionPermit permit = service.tryAcquireRefreshExecutionPermit(
                "Platform 1",
                "API.Example.COM",
                "RSSHub Main",
                "Douyin Public"
        );

        assertThat(permit.acquired()).isTrue();
        permit.close();
        verify(globalRefreshSemaphore).trySetPermits(16);
        verify(platformRefreshSemaphore).trySetPermits(2);
        verify(domainRefreshSemaphore).trySetPermits(4);
        verify(bridgeRefreshSemaphore).trySetPermits(4);
        verify(adapterRefreshSemaphore).trySetPermits(4);
        verify(adapterRefreshSemaphore).tryRelease("adapter-permit");
        verify(bridgeRefreshSemaphore).tryRelease("bridge-permit");
        verify(domainRefreshSemaphore).tryRelease("domain-permit");
        verify(platformRefreshSemaphore).tryRelease("platform-permit");
        verify(globalRefreshSemaphore).tryRelease("global-permit");
    }

    @Test
    void refreshExecutionPermitReleasesEarlierScopesWhenDomainIsBusy() throws Exception {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getPermitExpirableSemaphore(RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_GLOBAL))
                .thenReturn(globalRefreshSemaphore);
        when(redissonClient.getPermitExpirableSemaphore(
                RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_PLATFORM + "platform-1"
        )).thenReturn(platformRefreshSemaphore);
        when(redissonClient.getPermitExpirableSemaphore(
                RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_DOMAIN + "api.example.com"
        )).thenReturn(domainRefreshSemaphore);
        when(globalRefreshSemaphore.tryAcquire(eq(0L), anyLong(), eq(TimeUnit.SECONDS))).thenReturn("global-permit");
        when(platformRefreshSemaphore.tryAcquire(eq(0L), anyLong(), eq(TimeUnit.SECONDS))).thenReturn("platform-permit");
        when(domainRefreshSemaphore.tryAcquire(eq(0L), anyLong(), eq(TimeUnit.SECONDS))).thenReturn(null);
        HotspotRateLimitService service = new HotspotRateLimitService(redissonClientProvider);

        HotspotRateLimitService.RefreshExecutionPermit permit = service.tryAcquireRefreshExecutionPermit(
                "platform-1",
                "api.example.com",
                "",
                ""
        );

        assertThat(permit.acquired()).isFalse();
        assertThat(permit.blockedScope()).isEqualTo("refresh_domain_concurrency");
        verify(platformRefreshSemaphore).tryRelease("platform-permit");
        verify(globalRefreshSemaphore).tryRelease("global-permit");
    }

    @Test
    void refreshExecutionPermitAddsClusterQuotaForConfiguredProxyExit() throws Exception {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getPermitExpirableSemaphore(RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_GLOBAL))
                .thenReturn(globalRefreshSemaphore);
        when(redissonClient.getPermitExpirableSemaphore(
                org.mockito.ArgumentMatchers.startsWith(RedisConstant.HOTSPOT_REFRESH_CONCURRENCY_PROXY_EXIT)
        )).thenReturn(proxyExitRefreshSemaphore);
        when(globalRefreshSemaphore.tryAcquire(eq(0L), anyLong(), eq(TimeUnit.SECONDS)))
                .thenReturn("global-permit");
        when(proxyExitRefreshSemaphore.tryAcquire(eq(0L), anyLong(), eq(TimeUnit.SECONDS)))
                .thenReturn("proxy-permit");
        HotspotFetchProperties properties = new HotspotFetchProperties();
        properties.setProxyHost("127.0.0.1");
        properties.setProxyPort(7890);
        properties.setProxyExitId("shared-clash-exit");
        properties.setProxyMaxConcurrency(7);
        HotspotRateLimitService service = new HotspotRateLimitService(redissonClientProvider);
        service.setHotspotFetchProperties(properties);

        HotspotRateLimitService.RefreshExecutionPermit permit =
                service.tryAcquireRefreshExecutionPermit("", "", "", "");

        assertThat(permit.acquired()).isTrue();
        HotspotRateLimitService.RefreshBatchBudget budget = service.refreshBatchBudget();
        assertThat(budget.proxyExitConcurrency()).isEqualTo(7);
        assertThat(budget.proxyExitKey()).startsWith("proxy-").hasSize(22);
        assertThat(budget.asMap())
                .containsEntry("proxyExitConfigured", true)
                .containsEntry("proxyExitConcurrency", 7);
        permit.close();
        verify(proxyExitRefreshSemaphore).trySetPermits(7);
        verify(proxyExitRefreshSemaphore).tryRelease("proxy-permit");
        verify(globalRefreshSemaphore).tryRelease("global-permit");
    }

    @Test
    void acquireRefreshFailsOpenWhenRedissonUnavailable() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(null);
        HotspotRateLimitService service = new HotspotRateLimitService(redissonClientProvider);

        HotspotRateLimitService.RateLimitResult result = service.acquireWorkspaceRefresh(100L);

        assertThat(result.allowed()).isTrue();
        assertThat(result.cooldownSeconds()).isZero();
        assertThat(result.retryAfterAt()).isBlank();
    }

    @Test
    void acquireArticlePreviewBlocksWhenUserMinuteQuotaExceeded() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getAtomicLong(RedisConstant.HOTSPOT_RATE_LIMIT_ARTICLE_PREVIEW + "100:77:minute"))
                .thenReturn(minuteCounter);
        when(minuteCounter.incrementAndGet()).thenReturn(11L);
        when(minuteCounter.remainTimeToLive()).thenReturn(21_000L);
        HotspotRateLimitService service = new HotspotRateLimitService(redissonClientProvider);

        HotspotRateLimitService.RateLimitResult result = service.acquireArticlePreview(100L, 77L);

        assertThat(result.allowed()).isFalse();
        assertThat(result.cooldownSeconds()).isEqualTo(21);
        assertThat(result.retryAfterAt()).isNotBlank();
    }

    @Test
    void reserveExpansionBlocksAndReturnsExistingSessionWithinCooldown() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.<String>getBucket(RedisConstant.HOTSPOT_RATE_LIMIT_EXPANSION + "100:77:hotspot-openai"))
                .thenReturn(bucket);
        when(bucket.trySet(anyString(), eq(300L), eq(TimeUnit.SECONDS))).thenReturn(false);
        when(bucket.remainTimeToLive()).thenReturn(121_000L);
        when(bucket.get()).thenReturn("session-001");
        HotspotRateLimitService service = new HotspotRateLimitService(redissonClientProvider);

        HotspotRateLimitService.ExpansionRateLimitResult result = service.reserveExpansion(100L, 77L, "hotspot:openai");

        assertThat(result.allowed()).isFalse();
        assertThat(result.cooldownSeconds()).isEqualTo(121);
        assertThat(result.retryAfterAt()).isNotBlank();
        assertThat(result.existingSessionId()).isEqualTo("session-001");
    }

    @Test
    void reserveExpansionBlocksWhenWorkspaceActiveGenerationQuotaExceeded() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.<String>getBucket(RedisConstant.HOTSPOT_RATE_LIMIT_EXPANSION + "100:77:hotspot-openai"))
                .thenReturn(bucket);
        when(bucket.trySet(anyString(), eq(300L), eq(TimeUnit.SECONDS))).thenReturn(true);
        when(redissonClient.getAtomicLong(RedisConstant.HOTSPOT_RATE_LIMIT_EXPANSION_WORKSPACE_ACTIVE + "100"))
                .thenReturn(workspaceExpansionCounter);
        when(workspaceExpansionCounter.incrementAndGet()).thenReturn(4L);
        when(workspaceExpansionCounter.remainTimeToLive()).thenReturn(222_000L);
        HotspotRateLimitService service = new HotspotRateLimitService(redissonClientProvider);

        HotspotRateLimitService.ExpansionRateLimitResult result = service.reserveExpansion(100L, 77L, "hotspot:openai");

        assertThat(result.allowed()).isFalse();
        assertThat(result.cooldownSeconds()).isEqualTo(222);
        assertThat(result.retryAfterAt()).isNotBlank();
        assertThat(result.existingSessionId()).isBlank();
        assertThat(result.reason()).isEqualTo("workspace_generation_concurrency");
        verify(workspaceExpansionCounter).decrementAndGet();
        verify(bucket).delete();
    }

    @Test
    void releaseExpansionWorkspaceSlotDecrementsActiveGenerationCounter() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getAtomicLong(RedisConstant.HOTSPOT_RATE_LIMIT_EXPANSION_WORKSPACE_ACTIVE + "100"))
                .thenReturn(workspaceExpansionCounter);
        when(workspaceExpansionCounter.get()).thenReturn(2L);
        when(workspaceExpansionCounter.decrementAndGet()).thenReturn(1L);
        HotspotRateLimitService service = new HotspotRateLimitService(redissonClientProvider);

        service.releaseExpansionWorkspaceSlot(100L);

        verify(workspaceExpansionCounter).decrementAndGet();
    }

    @Test
    void refreshBatchBudgetExposesLayeredBackpressureDefaults() {
        HotspotRateLimitService service = new HotspotRateLimitService(redissonClientProvider);

        HotspotRateLimitService.RefreshBatchBudget budget = service.refreshBatchBudget();

        assertThat(budget.globalConcurrency()).isEqualTo(16);
        assertThat(budget.platformConcurrency()).isEqualTo(2);
        assertThat(budget.domainConcurrency()).isEqualTo(4);
        assertThat(budget.proxyExitConcurrency()).isEqualTo(4);
        assertThat(budget.proxyExitKey()).isBlank();
        assertThat(budget.bridgeInstanceConcurrency()).isEqualTo(4);
        assertThat(budget.adapterProfileConcurrency()).isEqualTo(4);
        assertThat(budget.batchSize()).isEqualTo(1000);
        assertThat(budget.batchDelayMillis()).isZero();
        assertThat(budget.maxRunMillis()).isEqualTo(900_000L);
        assertThat(budget.asMap())
                .containsEntry("globalConcurrency", 16)
                .containsEntry("proxyExitConfigured", false)
                .containsEntry("bridgeInstanceConcurrency", 4)
                .containsEntry("adapterProfileConcurrency", 4)
                .containsEntry("maxRunMillis", 900_000L);
    }

    @Test
    void reserveViewedSourcePriorityUsesWorkspaceTtlAndWindowLimits() throws Exception {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getLock(RedisConstant.HOTSPOT_VIEWING_SOURCE_LOCK + "100"))
                .thenReturn(viewedSourceLock);
        when(viewedSourceLock.tryLock(0L, 5L, TimeUnit.SECONDS)).thenReturn(true);
        when(viewedSourceLock.isHeldByCurrentThread()).thenReturn(true);
        when(redissonClient.<Long, String>getMapCache(
                RedisConstant.HOTSPOT_VIEWING_SOURCE_ACTIVE + "100"
        )).thenReturn(viewedSourceMap);
        when(viewedSourceMap.containsKey(301L)).thenReturn(false);
        when(viewedSourceMap.size()).thenReturn(2);
        when(redissonClient.getAtomicLong(
                RedisConstant.HOTSPOT_RATE_LIMIT_VIEWING_SOURCE + "100"
        )).thenReturn(viewedSourceCounter);
        when(viewedSourceCounter.incrementAndGet()).thenReturn(3L);
        HotspotRateLimitService service = new HotspotRateLimitService(redissonClientProvider);

        HotspotRateLimitService.ViewedSourcePriorityResult result =
                service.reserveViewedSourcePriority(100L, 301L);

        assertThat(result.reserved()).isTrue();
        assertThat(result.ttlSeconds()).isEqualTo(90);
        verify(viewedSourceMap).fastPut(
                eq(301L),
                anyString(),
                eq(90L),
                eq(TimeUnit.SECONDS)
        );
        verify(viewedSourceLock).unlock();
    }
}
