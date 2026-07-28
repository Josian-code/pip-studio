package com.pip.studio.module.external.hotspot;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 工作簿全量 Live Probe。默认跳过，显式开启后按基线断点续跑。
 */
class HotspotInventoryLiveProbeTest {

    @Test
    void probeExecutableInventoryChannelsWhenExplicitlyEnabled() throws Exception {
        Assumptions.assumeTrue(
                Boolean.getBoolean("hotspot.inventoryProbe"),
                "set -Dhotspot.inventoryProbe=true to run the bounded inventory Live Probe"
        );
        HotspotInventoryLiveProbeRunner.RunConfig config =
                HotspotInventoryLiveProbeRunner.RunConfig.fromSystemProperties();
        try (HotspotInventoryLiveProbeRunner.ProbeFetcher fetcher =
                     HotspotInventoryLiveProbeRunner.productionFetcher(config)) {
            HotspotInventoryLiveProbeRunner.RunSummary summary =
                    new HotspotInventoryLiveProbeRunner(fetcher).run(config);
            System.out.println("Hotspot inventory Live Probe: " + summary);
            assertThat(summary.completedCount()).isEqualTo(summary.submittedCount());
        }
    }
}
