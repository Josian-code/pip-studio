package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotObservationRankMaterializationServiceTest {

    private static final LocalDateTime CALCULATED_AT = LocalDateTime.of(2026, 8, 21, 8, 3, 47);
    private static final LocalDateTime CUTOFF_TIME = CALCULATED_AT.minusDays(7);
    private static final LocalDateTime WINDOW_START = LocalDateTime.of(2026, 8, 21, 8, 0);

    @Mock
    private TbInspirationItemObservationMapper observationMapper;

    @Mock
    private HotspotCacheService hotspotCacheService;

    @Test
    void materializesOnlyClosedWindowsAndInvalidatesOnlyTrendCaches() {
        when(observationMapper.listPendingHeatRankWindows(
                CUTOFF_TIME,
                WINDOW_START,
                5,
                24
        )).thenReturn(List.of(WINDOW_START));
        when(observationMapper.tryLockHeatRankMaterialization()).thenReturn(true);
        when(observationMapper.materializeHeatRanks(
                WINDOW_START,
                WINDOW_START.plusMinutes(5)
        )).thenReturn(3);

        HotspotObservationRankMaterializationService.MaterializationResult result = service()
                .materializeScheduled(CALCULATED_AT);

        assertThat(result.skipped()).isFalse();
        assertThat(result.processedWindows()).isEqualTo(1);
        assertThat(result.updatedCount()).isEqualTo(3);
        verify(hotspotCacheService).invalidateTrendViewCaches();
        verify(hotspotCacheService, never()).invalidateHotspotViewCaches();
    }

    @Test
    void lockConflictLeavesWindowForTheNextRun() {
        when(observationMapper.listPendingHeatRankWindows(
                CUTOFF_TIME,
                WINDOW_START,
                5,
                24
        )).thenReturn(List.of(WINDOW_START));
        when(observationMapper.tryLockHeatRankMaterialization()).thenReturn(false);

        HotspotObservationRankMaterializationService.MaterializationResult result = service()
                .materializeScheduled(CALCULATED_AT);

        assertThat(result.skipped()).isTrue();
        assertThat(result.skipReason()).isEqualTo("lock_busy");
        verify(observationMapper, never()).materializeHeatRanks(eq(WINDOW_START), eq(WINDOW_START.plusMinutes(5)));
        verify(hotspotCacheService, never()).invalidateTrendViewCaches();
    }

    private HotspotObservationRankMaterializationService service() {
        return new HotspotObservationRankMaterializationService(
                observationMapper,
                hotspotCacheService,
                Clock.fixed(Instant.parse("2026-08-21T08:03:47Z"), ZoneOffset.UTC)
        );
    }
}
