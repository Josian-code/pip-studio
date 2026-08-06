package com.pip.studio.module.inspiration.service.hotspot;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HotspotHeatRecalculationSchedulerServiceTest {

    @Test
    void schedulerDelegatesToGlobalHeatRecalculationService() {
        HotspotHeatRecalculationService service = mock(HotspotHeatRecalculationService.class);
        when(service.recalculateScheduled()).thenReturn(
                new HotspotHeatRecalculationService.RecalculationResult(
                        LocalDateTime.of(2026, 7, 19, 8, 0),
                        20,
                        false,
                        "none"
                )
        );

        new HotspotHeatRecalculationSchedulerService(service).recalculateGlobalHeat();

        verify(service).recalculateScheduled();
    }
}
