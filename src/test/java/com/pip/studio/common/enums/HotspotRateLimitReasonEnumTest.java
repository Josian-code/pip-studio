package com.pip.studio.common.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotRateLimitReasonEnumTest {

    @Test
    void allowedValuesCoverExpansionRateLimitReasons() {
        assertThat(HotspotRateLimitReasonEnum.allowedValues()).containsExactly(
                "same_hotspot_cooldown",
                "workspace_generation_concurrency"
        );
    }

    @Test
    void normalizeFallsBackToSameHotspotCooldown() {
        assertThat(HotspotRateLimitReasonEnum.normalizeOrDefault(
                " workspace_generation_concurrency ",
                HotspotRateLimitReasonEnum.SAME_HOTSPOT_COOLDOWN.getValue()
        )).isEqualTo("workspace_generation_concurrency");
        assertThat(HotspotRateLimitReasonEnum.normalizeOrDefault(
                "bad-reason",
                HotspotRateLimitReasonEnum.SAME_HOTSPOT_COOLDOWN.getValue()
        )).isEqualTo("same_hotspot_cooldown");
    }

    @Test
    void workspaceConcurrencyCanBeCheckedByValue() {
        assertThat(HotspotRateLimitReasonEnum.isWorkspaceGenerationConcurrency("workspace_generation_concurrency")).isTrue();
        assertThat(HotspotRateLimitReasonEnum.isWorkspaceGenerationConcurrency("same_hotspot_cooldown")).isFalse();
    }
}
