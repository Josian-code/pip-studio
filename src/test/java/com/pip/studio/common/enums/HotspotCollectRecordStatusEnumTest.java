package com.pip.studio.common.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotCollectRecordStatusEnumTest {

    @Test
    void allowedValuesCoverRunLifecycleStates() {
        assertThat(HotspotCollectRecordStatusEnum.allowedValues()).containsExactly(
                "pending",
                "running",
                "succeeded",
                "failed",
                "partial_failed",
                "skipped",
                "timeout",
                "canceled"
        );
    }

    @Test
    void failedAndPartialChecksKeepRefreshRetryAndQualityRulesConsistent() {
        assertThat(HotspotCollectRecordStatusEnum.failedValues()).containsExactly("failed", "timeout");
        assertThat(HotspotCollectRecordStatusEnum.isFailedValue(" failed ")).isTrue();
        assertThat(HotspotCollectRecordStatusEnum.isFailedValue("timeout")).isTrue();
        assertThat(HotspotCollectRecordStatusEnum.isFailedValue("canceled")).isFalse();
        assertThat(HotspotCollectRecordStatusEnum.isFailedValue("success")).isFalse();
        assertThat(HotspotCollectRecordStatusEnum.isSuccessValue("success")).isTrue();
        assertThat(HotspotCollectRecordStatusEnum.isSuccessValue("succeeded")).isTrue();
        assertThat(HotspotCollectRecordStatusEnum.isPartialFailureValue("partial_failed")).isTrue();
        assertThat(HotspotCollectRecordStatusEnum.isPartialFailureValue("success")).isFalse();
    }

    @Test
    void normalizeFallsBackToFailedForUnknownTerminalRunStatus() {
        assertThat(HotspotCollectRecordStatusEnum.normalizeOrDefault(" success ", "failed")).isEqualTo("succeeded");
        assertThat(HotspotCollectRecordStatusEnum.normalizeOrDefault(" succeeded ", "failed")).isEqualTo("succeeded");
        assertThat(HotspotCollectRecordStatusEnum.normalizeOrDefault("broken", "failed")).isEqualTo("failed");
        assertThat(HotspotCollectRecordStatusEnum.normalizeOrDefault("broken", "also-broken")).isEqualTo("failed");
    }
}
