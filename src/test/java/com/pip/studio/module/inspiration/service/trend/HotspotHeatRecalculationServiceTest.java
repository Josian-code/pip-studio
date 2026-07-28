package com.pip.studio.module.inspiration.service.trend;

import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.service.cache.HotspotCacheService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotHeatRecalculationServiceTest {

    @Mock
    private TbHotspotItemMapper hotspotItemMapper;

    @Mock
    private HotspotCacheService hotspotCacheService;

    @Test
    void scheduledRecalculationSkipsWhenAnotherInstanceOwnsTheDatabaseLock() {
        when(hotspotItemMapper.tryLockGlobalHeatRecalculation()).thenReturn(false);

        HotspotHeatRecalculationService.RecalculationResult result =
                service().recalculateScheduled(LocalDateTime.of(2026, 7, 19, 8, 3, 47));

        assertThat(result.skipped()).isTrue();
        assertThat(result.skipReason()).isEqualTo("lock_busy");
        verify(hotspotItemMapper, never()).hasGlobalHeatRecalculationDue(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any()
        );
        verifyNoInteractions(hotspotCacheService);
    }

    @Test
    void scheduledRecalculationSkipsCompletedFiveMinuteWindow() {
        when(hotspotItemMapper.tryLockGlobalHeatRecalculation()).thenReturn(true);
        when(hotspotItemMapper.hasGlobalHeatRecalculationDue(
                LocalDateTime.of(2026, 7, 12, 8, 3, 47),
                LocalDateTime.of(2026, 7, 19, 8, 0),
                HotspotTrendSnapshotCalculator.HEAT_ALGORITHM_VERSION
        )).thenReturn(false);

        HotspotHeatRecalculationService.RecalculationResult result =
                service().recalculateScheduled(LocalDateTime.of(2026, 7, 19, 8, 3, 47));

        assertThat(result.skipped()).isTrue();
        assertThat(result.skipReason()).isEqualTo("window_completed");
        verify(hotspotItemMapper, never()).recalculateGlobalHeat(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any()
        );
        verifyNoInteractions(hotspotCacheService);
    }

    @Test
    void scheduledRecalculationUpdatesGlobalHeatAndInvalidatesViewCaches() {
        LocalDateTime calculatedAt = LocalDateTime.of(2026, 7, 19, 8, 3, 47);
        LocalDateTime cutoffTime = LocalDateTime.of(2026, 7, 12, 8, 3, 47);
        when(hotspotItemMapper.tryLockGlobalHeatRecalculation()).thenReturn(true);
        when(hotspotItemMapper.hasGlobalHeatRecalculationDue(
                cutoffTime,
                LocalDateTime.of(2026, 7, 19, 8, 0),
                HotspotTrendSnapshotCalculator.HEAT_ALGORITHM_VERSION
        )).thenReturn(true);
        when(hotspotItemMapper.recalculateGlobalHeat(
                cutoffTime,
                calculatedAt,
                HotspotTrendSnapshotCalculator.HEAT_ALGORITHM_VERSION
        )).thenReturn(2384);

        HotspotHeatRecalculationService.RecalculationResult result =
                service().recalculateScheduled(calculatedAt);

        assertThat(result.skipped()).isFalse();
        assertThat(result.updatedCount()).isEqualTo(2384);
        verify(hotspotCacheService).invalidateHotspotViewCaches();
    }

    @Test
    void forceRecalculationBypassesWindowDueCheck() {
        when(hotspotItemMapper.tryLockGlobalHeatRecalculation()).thenReturn(true);
        when(hotspotItemMapper.recalculateGlobalHeat(
                LocalDateTime.of(2026, 7, 12, 8, 0),
                LocalDateTime.of(2026, 7, 19, 8, 0),
                HotspotTrendSnapshotCalculator.HEAT_ALGORITHM_VERSION
        )).thenReturn(5);

        HotspotHeatRecalculationService.RecalculationResult result = service().forceRecalculate();

        assertThat(result.updatedCount()).isEqualTo(5);
        verify(hotspotItemMapper, never()).hasGlobalHeatRecalculationDue(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any()
        );
        verify(hotspotCacheService).invalidateHotspotViewCaches();
    }

    private HotspotHeatRecalculationService service() {
        return new HotspotHeatRecalculationService(
                hotspotItemMapper,
                hotspotCacheService,
                Clock.fixed(Instant.parse("2026-07-19T08:00:00Z"), ZoneOffset.UTC)
        );
    }
}
