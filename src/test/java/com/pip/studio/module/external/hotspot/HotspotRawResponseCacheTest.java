package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RBucket;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 热点原始响应短缓存测试。
 */
class HotspotRawResponseCacheTest {

    private ObjectProvider<RedissonClient> redissonClientProvider;
    private RedissonClient redissonClient;
    private RBucket<String> bucket;
    private RLock lock;
    private HotspotRawResponseCache service;
    private AtomicReference<String> payload;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redissonClientProvider = mock(ObjectProvider.class);
        redissonClient = mock(RedissonClient.class);
        bucket = mock(RBucket.class);
        lock = mock(RLock.class);
        payload = new AtomicReference<>();
        when(redissonClientProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.<String>getBucket(anyString())).thenReturn(bucket);
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        try {
            when(lock.tryLock(
                    org.mockito.ArgumentMatchers.anyLong(),
                    org.mockito.ArgumentMatchers.anyLong(),
                    org.mockito.ArgumentMatchers.eq(TimeUnit.SECONDS)
            )).thenReturn(true);
        } catch (InterruptedException ex) {
            throw new IllegalStateException(ex);
        }
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        when(bucket.get()).thenAnswer(invocation -> payload.get());
        doAnswer(invocation -> {
            payload.set(invocation.getArgument(0));
            return null;
        }).when(bucket).set(anyString(), org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.eq(TimeUnit.SECONDS));
        service = new HotspotRawResponseCache(
                new ObjectMapper(),
                redissonClientProvider
        );
    }

    @Test
    void reusesSuccessfulGetResponseAcrossRepeatedRequests() {
        HotspotConfiguredRequest request = HotspotConfiguredRequest.get(
                "https://example.com:443/feed.xml",
                "https://example.com/",
                Map.of("Accept-Language", "zh-CN")
        );
        AtomicInteger loads = new AtomicInteger();

        HotspotConfiguredRequest.Response first = service.getOrLoad(request, () -> {
            loads.incrementAndGet();
            return new HotspotConfiguredRequest.Response(
                    "<rss>first</rss>",
                    Map.of("Content-Type", java.util.List.of("application/rss+xml")),
                    "https://example.com/feed.xml"
            );
        });
        HotspotConfiguredRequest.Response second = service.getOrLoad(request, () -> {
            loads.incrementAndGet();
            return new HotspotConfiguredRequest.Response("<rss>second</rss>", Map.of(), request.url());
        });

        assertThat(loads).hasValue(1);
        assertThat(first.body()).isEqualTo("<rss>first</rss>");
        assertThat(second.body()).isEqualTo("<rss>first</rss>");
        assertThat(second.finalUrl()).isEqualTo("https://example.com/feed.xml");
    }

    @Test
    void isolatesCacheByConfiguredAndRuntimeHeaders() {
        HotspotConfiguredRequest base = HotspotConfiguredRequest.get(
                "https://example.com/feed.xml",
                "",
                Map.of("Accept-Language", "zh-CN")
        );
        HotspotConfiguredRequest differentLanguage = HotspotConfiguredRequest.get(
                "https://example.com/feed.xml",
                "",
                Map.of("Accept-Language", "en-US")
        );
        HotspotConfiguredRequest runtimeProfile = base.withRuntimeHeaders(Map.of("Cookie", "session=runtime-a"));
        HotspotConfiguredRequest trustedProvider = base.withTrustedPrivateNetworkOrigin(
                "http://127.0.0.1:1200"
        );

        assertThat(service.cacheKey(base)).isNotEqualTo(service.cacheKey(differentLanguage));
        assertThat(service.cacheKey(base)).isNotEqualTo(service.cacheKey(runtimeProfile));
        assertThat(service.cacheKey(base)).isNotEqualTo(service.cacheKey(trustedProvider));
        assertThat(service.cacheKey(runtimeProfile)).doesNotContain("runtime-a");
        assertThat(service.cacheKey(trustedProvider)).doesNotContain("127.0.0.1");
    }

    @Test
    void doesNotCachePostResponses() {
        HotspotConfiguredRequest request = new HotspotConfiguredRequest(
                "https://example.com/api",
                "",
                Map.of(),
                Map.of(),
                "POST",
                "{\"page\":1}",
                "application/json"
        );
        AtomicInteger loads = new AtomicInteger();

        service.getOrLoad(request, () -> response(loads.incrementAndGet()));
        service.getOrLoad(request, () -> response(loads.incrementAndGet()));

        assertThat(loads).hasValue(2);
        assertThat(payload).hasNullValue();
    }

    @Test
    void coalescesConcurrentRequestsIntoSingleLoaderExecution() throws Exception {
        HotspotConfiguredRequest request = HotspotConfiguredRequest.get(
                "https://example.com/feed.xml",
                ""
        );
        AtomicInteger loads = new AtomicInteger();
        CountDownLatch loaderStarted = new CountDownLatch(1);
        CountDownLatch releaseLoader = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(8);
        try {
            List<Future<HotspotConfiguredRequest.Response>> futures = new ArrayList<>();
            for (int index = 0; index < 8; index++) {
                futures.add(executor.submit(() -> service.getOrLoad(request, () -> {
                    loads.incrementAndGet();
                    loaderStarted.countDown();
                    try {
                        if (!releaseLoader.await(5, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("test loader release timeout");
                        }
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(ex);
                    }
                    return response(1);
                })));
            }
            assertThat(loaderStarted.await(5, TimeUnit.SECONDS)).isTrue();
            releaseLoader.countDown();
            for (Future<HotspotConfiguredRequest.Response> future : futures) {
                assertThat(future.get(5, TimeUnit.SECONDS).body()).isEqualTo("response-1");
            }
            assertThat(loads).hasValue(1);
        } finally {
            releaseLoader.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void clearsSingleflightStateAfterLoaderFailure() {
        HotspotConfiguredRequest request = HotspotConfiguredRequest.get(
                "https://example.com/failure.xml",
                ""
        );
        AtomicInteger loads = new AtomicInteger();

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.getOrLoad(request, () -> {
            loads.incrementAndGet();
            throw new IllegalStateException("upstream failed");
        })).isInstanceOf(IllegalStateException.class);

        HotspotConfiguredRequest.Response recovered = service.getOrLoad(
                request,
                () -> response(loads.incrementAndGet())
        );
        assertThat(recovered.body()).isEqualTo("response-2");
        assertThat(loads).hasValue(2);
    }

    private HotspotConfiguredRequest.Response response(int value) {
        return new HotspotConfiguredRequest.Response("response-" + value, Map.of(), "https://example.com/api");
    }
}
