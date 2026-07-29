package com.pip.studio.common.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotTrendStatusEnumTest {

    @Test
    void allowedValuesKeepTrendStatusAndSurgeAsSeparateConcepts() {
        assertThat(HotspotTrendStatusEnum.allowedValues())
                .containsExactly("new", "rising", "burst", "stable", "falling", "expired", "unknown");
        assertThat(HotspotTrendStatusEnum.persistableValues())
                .containsExactly("new", "rising", "burst", "stable", "falling", "expired");
    }

    @Test
    void normalizeKeepsOnlyCurrentTrendStatuses() {
        assertThat(HotspotTrendStatusEnum.normalizeOrDefault(" stable ", "new")).isEqualTo("stable");
        assertThat(HotspotTrendStatusEnum.normalizeOrDefault("burst", "new")).isEqualTo("burst");
        assertThat(HotspotTrendStatusEnum.normalizeOrDefault("unknown", "new")).isEqualTo("unknown");
        assertThat(HotspotTrendStatusEnum.normalizePersistableOrDefault("unknown", "new")).isEqualTo("new");
        assertThat(HotspotTrendStatusEnum.normalizePersistableOrDefault("invalid", "stable")).isEqualTo("stable");
    }

    @Test
    void heatDeltaClassificationReturnsBurstAndSeparateSurgeFlag() {
        assertThat(HotspotTrendStatusEnum.statusByHeatDelta(80D)).isEqualTo("burst");
        assertThat(HotspotTrendStatusEnum.statusByHeatDelta(20D)).isEqualTo("burst");
        assertThat(HotspotTrendStatusEnum.statusByHeatDelta(3D)).isEqualTo("rising");
        assertThat(HotspotTrendStatusEnum.statusByHeatDelta(1D)).isEqualTo("stable");
        assertThat(HotspotTrendStatusEnum.statusByHeatDelta(0D)).isEqualTo("stable");
        assertThat(HotspotTrendStatusEnum.statusByHeatDelta(-1D)).isEqualTo("stable");
        assertThat(HotspotTrendStatusEnum.statusByHeatDelta(-3D)).isEqualTo("falling");

        assertThat(HotspotTrendStatusEnum.isSurgeHeatDelta(80D)).isTrue();
        assertThat(HotspotTrendStatusEnum.isSurgeHeatDelta(20D)).isFalse();
    }

    @Test
    void preferUsesDesignPriorityAndCurrentStatuses() {
        assertThat(HotspotTrendStatusEnum.prefer("rising", "burst")).isEqualTo("burst");
        assertThat(HotspotTrendStatusEnum.prefer("stable", "falling")).isEqualTo("stable");
        assertThat(HotspotTrendStatusEnum.prefer("expired", "unknown")).isEqualTo("expired");
        assertThat(HotspotTrendStatusEnum.prefer("invalid", "rising")).isEqualTo("rising");
    }
}
