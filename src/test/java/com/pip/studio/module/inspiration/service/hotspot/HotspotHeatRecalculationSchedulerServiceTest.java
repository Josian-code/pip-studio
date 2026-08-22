package com.pip.studio.module.inspiration.service.hotspot;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HotspotHeatRecalculationSchedulerServiceTest {

    @Test
    void schedulerDelegatesToGlobalHeatRecalculationService() {
        HotspotIncrementalHeatRecalculationService service = mock(HotspotIncrementalHeatRecalculationService.class);
        when(service.recalculateScheduled()).thenReturn(
                new HotspotIncrementalHeatRecalculationService.RecalculationResult(
                        LocalDateTime.of(2026, 7, 19, 8, 0),
                        20,
                        20,
                        false,
                        "none"
                )
        );

        new HotspotHeatRecalculationSchedulerService(service).recalculateGlobalHeat();

        verify(service).recalculateScheduled();
    }

    @Test
    void schedulerDelegatesDecayToIncrementalService() {
        HotspotIncrementalHeatRecalculationService service = mock(HotspotIncrementalHeatRecalculationService.class);
        when(service.recalculateDecay()).thenReturn(
                new HotspotIncrementalHeatRecalculationService.RecalculationResult(
                        LocalDateTime.of(2026, 7, 19, 8, 0),
                        4,
                        2,
                        false,
                        "none"
                )
        );

        new HotspotHeatRecalculationSchedulerService(service).recalculateDecay();

        verify(service).recalculateDecay();
    }
}
