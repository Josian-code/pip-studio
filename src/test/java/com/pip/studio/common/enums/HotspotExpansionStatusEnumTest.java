package com.pip.studio.common.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotExpansionStatusEnumTest {

    @Test
    void allowedValuesCoverSessionPersistedAndRateLimitedResponseStates() {
        assertThat(HotspotExpansionStatusEnum.allowedValues()).containsExactly(
                "queued",
                "running",
                "completed",
                "failed",
                "rate_limited"
        );
    }

    @Test
    void persistableValuesExcludeRateLimitedResponseState() {
        assertThat(HotspotExpansionStatusEnum.persistableValues()).containsExactly(
                "queued",
                "running",
                "completed",
                "failed"
        );
        assertThat(HotspotExpansionStatusEnum.isPersistableValue("rate_limited")).isFalse();
    }

    @Test
    void activeAndTerminalValuesAreExplicitForReuseAndSelectionRules() {
        assertThat(HotspotExpansionStatusEnum.reusableValues()).containsExactly("running", "completed");
        assertThat(HotspotExpansionStatusEnum.isCompleted(" completed ")).isTrue();
        assertThat(HotspotExpansionStatusEnum.isCompleted("rate_limited")).isFalse();
        assertThat(HotspotExpansionStatusEnum.isTerminalValue("failed")).isTrue();
        assertThat(HotspotExpansionStatusEnum.isTerminalValue("queued")).isFalse();
    }

    @Test
    void normalizeFallsBackWithoutLeakingUnknownGenerationStatus() {
        assertThat(HotspotExpansionStatusEnum.normalizeOrDefault(" completed ", "failed")).isEqualTo("completed");
        assertThat(HotspotExpansionStatusEnum.normalizeOrDefault("stuck", "failed")).isEqualTo("failed");
        assertThat(HotspotExpansionStatusEnum.normalizeOrDefault("stuck", "also-stuck")).isEqualTo("failed");
    }
}
