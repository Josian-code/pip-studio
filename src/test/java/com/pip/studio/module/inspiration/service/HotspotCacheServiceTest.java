package com.pip.studio.module.inspiration.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.inspiration.model.form.HotspotListForm;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheTtlPolicy;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;
import org.redisson.api.RBucket;
import org.redisson.api.RKeys;
import org.redisson.api.RedissonClient;
import org.redisson.api.RLock;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotCacheServiceTest {

    @Mock
    private ObjectProvider<RedissonClient> redissonClientProvider;

    @Mock
    private RedissonClient redissonClient;

    @Mock
    private RBucket<String> bucket;

    @Mock
    private RLock lock;

    @Mock
    private RKeys keys;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void cacheMissWaitsAndUsesTheResultBuiltByAnotherRequest() throws Exception {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.<String>getBucket("result")).thenReturn(bucket);
        when(bucket.get()).thenReturn(null, "{\"name\":\"built\",\"score\":90}");
        when(redissonClient.getLock("build")).thenReturn(lock);
        when(lock.tryLock(5, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        var result = service().getOrBuild("result", "build", CachePayload.class, Duration.ofSeconds(15),
                () -> { throw new AssertionError("must reuse the completed result"); });
        assertThat(result).isEqualTo(new CachePayload("built", 90));
        verify(lock).unlock();
    }

    @Test
    void buildFailureReleasesLockWithoutRepeatingTheDatabaseOperation() throws Exception {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.<String>getBucket("result")).thenReturn(bucket);
        when(redissonClient.getLock("build")).thenReturn(lock);
        when(lock.tryLock(5, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service().getOrBuild(
                "result", "build", CachePayload.class, Duration.ofSeconds(15), () -> {
                    calls.incrementAndGet();
                    throw new IllegalStateException("database unavailable");
                })).isInstanceOf(IllegalStateException.class);
        assertThat(calls.get()).isEqualTo(1);
        verify(lock).unlock();
    }

    @Test
    void contestedBuildWithoutCacheNeverRunsLoader() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.<String>getBucket("result")).thenReturn(bucket);
        when(redissonClient.getLock("build")).thenReturn(lock);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service().getOrBuild(
                "result", "build", CachePayload.class, Duration.ofSeconds(15),
                () -> { throw new AssertionError("contending requests must not query"); }))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
        verify(lock, never()).unlock();
    }

    @Test
    void redisOutageLimitsConcurrentFallbacksAndReleasesPermitsAfterFailure() throws Exception {
        HotspotCacheService cache = service();
        var entered = new java.util.concurrent.CountDownLatch(2);
        var release = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.function.Supplier<CachePayload> loader = () -> {
                entered.countDown();
                try { release.await(5, TimeUnit.SECONDS); }
                catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
                throw new IllegalStateException("database failed");
            };
            var first = executor.submit(() -> cache.getOrBuild("a", "la", CachePayload.class, Duration.ofSeconds(15), loader));
            var second = executor.submit(() -> cache.getOrBuild("b", "lb", CachePayload.class, Duration.ofSeconds(15), loader));
            try {
                assertThat(entered.await(3, TimeUnit.SECONDS)).isTrue();
                org.assertj.core.api.Assertions.assertThatThrownBy(() -> cache.getOrBuild("c", "lc",
                        CachePayload.class, Duration.ofSeconds(15), () -> { throw new AssertionError("overload"); }))
                        .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
            } finally { release.countDown(); }
            org.assertj.core.api.Assertions.assertThatThrownBy(first::get).hasCauseInstanceOf(IllegalStateException.class);
            org.assertj.core.api.Assertions.assertThatThrownBy(second::get).hasCauseInstanceOf(IllegalStateException.class);
            assertThat(cache.getOrBuild("d", "ld", CachePayload.class, Duration.ofSeconds(15),
                    () -> new CachePayload("recovered", 1)).name()).isEqualTo("recovered");
        }
    }

    @Test
    void queryHashIsStableForSameLogicalMapRegardlessOfFieldOrder() {
        Map<String, Object> first = new LinkedHashMap<>();
        first.put("platformKey", "zhihu");
        first.put("industryKey", "ai");
        first.put("limit", 20);

        Map<String, Object> second = new LinkedHashMap<>();
        second.put("limit", 20);
        second.put("industryKey", "ai");
        second.put("platformKey", "zhihu");

        assertThat(service().queryHash(first)).isEqualTo(service().queryHash(second));
    }

    @Test
    void queryHashIsStableForEquivalentNestedMapRegardlessOfNestedFieldOrder() {
        Map<String, Object> firstNested = new LinkedHashMap<>();
        firstNested.put("sort", "heatScore");
        firstNested.put("timeRange", "24h");
        Map<String, Object> first = new LinkedHashMap<>();
        first.put("query", firstNested);
        first.put("offset", 0);

        Map<String, Object> secondNested = new LinkedHashMap<>();
        secondNested.put("timeRange", "24h");
        secondNested.put("sort", "heatScore");
        Map<String, Object> second = new LinkedHashMap<>();
        second.put("offset", 0);
        second.put("query", secondNested);

        assertThat(service().queryHash(first)).isEqualTo(service().queryHash(second));
    }

    @Test
    void listQueryHashIgnoresLegacySortValuesBecauseRankingIsFixed() {
        HotspotListForm first = new HotspotListForm();
        first.setChannelKey("  hacker-news ");
        first.setPlatformKey(" hacker-news ");
        first.setIndustryKey(" ai ");
        first.setPublishedStart(LocalDateTime.of(2026, 7, 20, 8, 0));
        first.setPublishedEnd(LocalDateTime.of(2026, 7, 21, 8, 0));
        first.setSort("heatChange");

        HotspotListForm second = new HotspotListForm();
        second.setChannelKey("hacker-news");
        second.setPlatformKey("hacker-news");
        second.setIndustryKey("ai");
        second.setPublishedStart(LocalDateTime.of(2026, 7, 20, 8, 0));
        second.setPublishedEnd(LocalDateTime.of(2026, 7, 21, 8, 0));
        second.setSort("publishTime");

        assertThat(service().listQueryHash(first)).isEqualTo(service().listQueryHash(second));
    }

    @Test
    void listQueryHashSeparatesPublishedRanges() {
        HotspotListForm all = new HotspotListForm();
        HotspotListForm scoped = new HotspotListForm();
        scoped.setPublishedStart(LocalDateTime.of(2026, 7, 20, 8, 0));
        scoped.setPublishedEnd(LocalDateTime.of(2026, 7, 21, 8, 0));

        assertThat(service().listQueryHash(scoped)).isNotEqualTo(service().listQueryHash(all));
    }

    @Test
    void listQueryHashNormalizesFullWidthCharactersAndConsecutiveWhitespace() {
        HotspotListForm fullWidth = new HotspotListForm();
        fullWidth.setKeyword("　ＯｐｅｎＡＩ　　热点　");
        HotspotListForm normalized = new HotspotListForm();
        normalized.setKeyword("OpenAI\t\n热点");

        assertThat(service().listQueryHash(fullWidth)).isEqualTo(service().listQueryHash(normalized));
    }

    @Test
    void listQueryHashSeparatesGlobalPlatformAndChannelScopes() {
        HotspotListForm global = new HotspotListForm();
        HotspotListForm platform = new HotspotListForm();
        platform.setPlatformId(301L);
        HotspotListForm firstChannel = new HotspotListForm();
        firstChannel.setPlatformId(301L);
        firstChannel.setChannelId(501L);
        HotspotListForm secondChannel = new HotspotListForm();
        secondChannel.setPlatformId(301L);
        secondChannel.setChannelId(502L);

        assertThat(service().listQueryHash(global))
                .isNotEqualTo(service().listQueryHash(platform))
                .isNotEqualTo(service().listQueryHash(firstChannel))
                .isNotEqualTo(service().listQueryHash(secondChannel));
        assertThat(service().listQueryHash(platform))
                .isNotEqualTo(service().listQueryHash(firstChannel))
                .isNotEqualTo(service().listQueryHash(secondChannel));
        assertThat(service().listQueryHash(firstChannel))
                .isNotEqualTo(service().listQueryHash(secondChannel));
    }

    @Test
    void getJsonReturnsParsedObjectWhenRedisContainsJson() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.<String>getBucket("hotspot:list:test")).thenReturn(bucket);
        when(bucket.get()).thenReturn("{\"name\":\"热点\",\"score\":90}");

        Optional<CachePayload> result = service().getJson("hotspot:list:test", CachePayload.class);

        assertThat(result).contains(new CachePayload("热点", 90));
    }

    @Test
    void getJsonReturnsEmptyWhenRedisClientIsUnavailable() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(null);

        Optional<CachePayload> result = service().getJson("hotspot:list:test", CachePayload.class);

        assertThat(result).isEmpty();
    }

    @Test
    void getJsonReturnsEmptyWhenRedisReadOrJsonParseFails() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.<String>getBucket("hotspot:list:test")).thenReturn(bucket);
        when(bucket.get()).thenReturn("{broken-json");

        Optional<CachePayload> result = service().getJson("hotspot:list:test", CachePayload.class);

        assertThat(result).isEmpty();
    }

    @Test
    void setJsonWritesSerializedPayloadWithTtlSeconds() throws Exception {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.<String>getBucket("hotspot:list:test")).thenReturn(bucket);

        service().setJson("hotspot:list:test", new CachePayload("热点", 90), Duration.ofMinutes(3));

        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(bucket).set(payloadCaptor.capture(), eq(180L), eq(TimeUnit.SECONDS));
        JsonNode json = objectMapper.readTree(payloadCaptor.getValue());
        assertThat(json.path("name").asText()).isEqualTo("热点");
        assertThat(json.path("score").asInt()).isEqualTo(90);
    }

    @Test
    void setJsonDoesNothingWhenRedisClientIsUnavailable() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(null);

        service().setJson("hotspot:list:test", new CachePayload("热点", 90), Duration.ofMinutes(3));

        verifyNoInteractions(redissonClient);
    }

    @Test
    void tryBuildLockReturnsTrueWhenLockIsAcquired() throws Exception {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getLock("hotspot:cache-build-lock:test")).thenReturn(lock);
        when(lock.tryLock(0L, 30L, TimeUnit.SECONDS)).thenReturn(true);

        boolean acquired = service().tryBuildLock("hotspot:cache-build-lock:test", Duration.ofSeconds(30));

        assertThat(acquired).isTrue();
    }

    @Test
    void tryBuildLockReturnsFalseWhenLockIsNotAcquiredOrRedisUnavailable() throws Exception {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient, null);
        when(redissonClient.getLock("hotspot:cache-build-lock:test")).thenReturn(lock);
        when(lock.tryLock(0L, 30L, TimeUnit.SECONDS)).thenReturn(false);

        assertThat(service().tryBuildLock("hotspot:cache-build-lock:test", Duration.ofSeconds(30))).isFalse();
        assertThat(service().tryBuildLock("hotspot:cache-build-lock:test", Duration.ofSeconds(30))).isFalse();
    }

    @Test
    void tryBuildLockHonorsBoundedWaitWithoutChangingLease() throws Exception {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getLock("overview:lock")).thenReturn(lock);
        when(lock.tryLock(5L, 30L, TimeUnit.SECONDS)).thenReturn(true);

        assertThat(service().tryBuildLock("overview:lock", Duration.ofSeconds(5), Duration.ofSeconds(30)))
                .isTrue();
        verify(lock).tryLock(5L, 30L, TimeUnit.SECONDS);
    }

    @Test
    void tryBuildLockFallsBackWhenRedisLockFails() throws Exception {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getLock("overview:lock")).thenReturn(lock);
        when(lock.tryLock(5L, 30L, TimeUnit.SECONDS)).thenThrow(new IllegalStateException("Redis unavailable"));

        assertThat(service().tryBuildLock("overview:lock", Duration.ofSeconds(5), Duration.ofSeconds(30)))
                .isFalse();
    }

    @Test
    void tryBuildLockPreservesInterruptOnInterruptedWait() throws Exception {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getLock("overview:lock")).thenReturn(lock);
        when(lock.tryLock(5L, 30L, TimeUnit.SECONDS)).thenThrow(new InterruptedException("cancelled"));

        try {
            assertThat(service().tryBuildLock("overview:lock", Duration.ofSeconds(5), Duration.ofSeconds(30)))
                    .isFalse();
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void releaseBuildLockUnlocksOnlyWhenHeldByCurrentThread() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getLock("hotspot:cache-build-lock:test")).thenReturn(lock);
        when(lock.isHeldByCurrentThread()).thenReturn(true);

        service().releaseBuildLock("hotspot:cache-build-lock:test");

        verify(lock).unlock();
    }

    @Test
    void releaseBuildLockIgnoresNotHeldLock() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getLock("hotspot:cache-build-lock:test")).thenReturn(lock);
        when(lock.isHeldByCurrentThread()).thenReturn(false);

        service().releaseBuildLock("hotspot:cache-build-lock:test");

        verify(lock, never()).unlock();
    }

    @Test
    void invalidateHotspotViewCachesDeletesOnlyListAndItemPatterns() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getKeys()).thenReturn(keys);
        when(keys.deleteByPattern("pip-studio:hotspot:list:*")).thenReturn(4L);
        when(keys.deleteByPattern("pip-studio:hotspot:item:*")).thenReturn(3L);

        long deleted = service().invalidateHotspotViewCaches();

        assertThat(deleted).isEqualTo(7L);
        verify(keys).deleteByPattern("pip-studio:hotspot:list:*");
        verify(keys).deleteByPattern("pip-studio:hotspot:item:*");
    }

    @Test
    void invalidateHotspotViewCachesDoesNothingWhenRedisIsUnavailable() {
        when(redissonClientProvider.getIfAvailable()).thenReturn(null);

        assertThat(service().invalidateHotspotViewCaches()).isZero();

        verifyNoInteractions(redissonClient, keys);
    }

    private HotspotCacheService service() {
        return new HotspotCacheService(objectMapper, redissonClientProvider, new HotspotCacheTtlPolicy());
    }

    private record CachePayload(String name, int score) {
    }
}
