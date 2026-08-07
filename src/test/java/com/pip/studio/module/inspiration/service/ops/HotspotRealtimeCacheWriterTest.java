package com.pip.studio.module.inspiration.service.ops;

import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.model.vo.HotspotItemVO;
import com.pip.studio.module.inspiration.model.vo.HotspotListVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotLightIndexQueryService;
import com.pip.studio.module.inspiration.support.HotspotTestFixtures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotRealtimeCacheWriterTest {

    @Mock
    private HotspotCacheService cacheService;

    @Mock
    private HotspotLightIndexQueryService lightIndexQueryService;

    @Test
    @SuppressWarnings("unchecked")
    void writeChannelLatestCacheKeepsRawHeatEvidenceSeparateFromRankFallbackScore() {
        HotspotFetchedItem row = HotspotTestFixtures.sourceItem(
                "排名弱信号不应冒充平台热度",
                "测试来源",
                "https://example.com/rank-fallback",
                "https://example.com/cover.jpg",
                75D,
                0D,
                HotspotFetchedItem.HEAT_SIGNAL_RANK_FALLBACK,
                0.35D,
                "summary",
                "2026-07-01T12:30:00Z",
                false,
                "rank-fallback",
                5,
                "",
                "{}",
                "author",
                "https://m.example.com/rank-fallback",
                "digest"
        );

        int updated = writer().writeChannelLatestCache(channel(), List.of(row));

        ArgumentCaptor<Object> payloadCaptor = ArgumentCaptor.forClass(Object.class);
        assertThat(updated).isEqualTo(1);
        verify(cacheService).setJson(eq(HotspotRedisKeyPolicy.channelLatestKey("rank-channel")), payloadCaptor.capture(), any());
        Map<String, Object> payload = (Map<String, Object>) payloadCaptor.getValue();
        List<Map<String, Object>> items = (List<Map<String, Object>>) payload.get("items");
        Map<String, Object> item = items.getFirst();
        assertThat(item.get("rawHeatValue")).isEqualTo(0D);
        assertThat(item.get("hot")).isEqualTo(75D);
        assertThat(item.get("heatSignalType")).isEqualTo("rankFallback");
        assertThat(item.get("heatConfidence")).isEqualTo(0.35D);
    }

    @Test
    @SuppressWarnings("unchecked")
    void authoritativeEmptyResultOverwritesPreviousChannelCache() {
        int updated = writer().writeChannelLatestCache(channel(), List.of());

        ArgumentCaptor<Object> payloadCaptor = ArgumentCaptor.forClass(Object.class);
        assertThat(updated).isEqualTo(1);
        verify(cacheService).setJson(
                eq(HotspotRedisKeyPolicy.channelLatestKey("rank-channel")),
                payloadCaptor.capture(),
                any()
        );
        Map<String, Object> payload = (Map<String, Object>) payloadCaptor.getValue();
        assertThat(payload.get("itemCount")).isEqualTo(0);
        assertThat((List<?>) payload.get("items")).isEmpty();
    }

    @Test
    void subscriptionOnlyChannelDoesNotPreheatHotlistCaches() {
        TbInspirationChannel channel = channel();
        channel.setHotlistEnabled(false);

        int updated = writer().preheatCommonListCaches(channel);

        assertThat(updated).isZero();
        verifyNoInteractions(lightIndexQueryService);
    }

    @Test
    void existingNonEmptyListCacheSkipsRepeatedDatabasePreheat() {
        TbInspirationChannel channel = channel();
        channel.setHotlistEnabled(true);
        HotspotListVO cached = HotspotListVO.builder()
                .ok(true)
                .items(List.of(HotspotItemVO.builder().build()))
                .build();
        when(cacheService.listQueryHash(any())).thenReturn("shared-query");
        when(cacheService.getJson(
                HotspotRedisKeyPolicy.listCacheKey("shared-query"),
                HotspotListVO.class
        )).thenReturn(Optional.of(cached));

        int updated = writer().preheatCommonListCaches(channel);

        assertThat(updated).isZero();
        verify(lightIndexQueryService, never()).listHotspotsFromPostgres(any());
        verify(cacheService, never()).tryBuildLock(any(), any());
    }

    @Test
    void existingEmptyListCacheIsRebuiltAfterCollectionSucceeds() {
        TbInspirationChannel channel = channel();
        channel.setHotlistEnabled(true);
        HotspotListVO empty = HotspotListVO.builder().ok(true).items(List.of()).build();
        HotspotListVO fresh = HotspotListVO.builder()
                .ok(true)
                .items(List.of(HotspotItemVO.builder().build()))
                .build();
        String cacheKey = HotspotRedisKeyPolicy.listCacheKey("shared-query");
        String lockKey = HotspotRedisKeyPolicy.cacheBuildLockKey("shared-query");
        when(cacheService.listQueryHash(any())).thenReturn("shared-query");
        when(cacheService.getJson(cacheKey, HotspotListVO.class)).thenReturn(Optional.of(empty));
        when(cacheService.tryBuildLock(any(), any())).thenReturn(true);
        when(lightIndexQueryService.listHotspotsFromPostgres(any())).thenReturn(fresh);

        int updated = writer().preheatCommonListCaches(channel);

        assertThat(updated).isEqualTo(1);
        verify(cacheService).setJson(eq(cacheKey), any(HotspotListVO.class), any());
        verify(cacheService).releaseBuildLock(lockKey);
    }

    @Test
    void cacheMissUsesDistributedBuildLockAndWritesOnce() {
        TbInspirationChannel channel = channel();
        channel.setHotlistEnabled(true);
        HotspotListVO payload = HotspotListVO.builder().ok(true).items(List.of()).build();
        String cacheKey = HotspotRedisKeyPolicy.listCacheKey("shared-query");
        String lockKey = HotspotRedisKeyPolicy.cacheBuildLockKey("shared-query");
        when(cacheService.listQueryHash(any())).thenReturn("shared-query");
        when(cacheService.getJson(cacheKey, HotspotListVO.class)).thenReturn(Optional.empty());
        when(cacheService.tryBuildLock(any(), any())).thenReturn(true);
        when(lightIndexQueryService.listHotspotsFromPostgres(any())).thenReturn(payload);

        int updated = writer().preheatCommonListCaches(channel);

        assertThat(updated).isEqualTo(1);
        verify(cacheService).setJson(eq(cacheKey), any(HotspotListVO.class), any());
        verify(cacheService).releaseBuildLock(lockKey);
    }

    private HotspotRealtimeCacheWriter writer() {
        return new HotspotRealtimeCacheWriter(cacheService, lightIndexQueryService, new HotspotCacheTtlPolicy());
    }

    private TbInspirationChannel channel() {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setChannelKey("rank-channel");
        channel.setChannelName("测试渠道");
        return channel;
    }
}
