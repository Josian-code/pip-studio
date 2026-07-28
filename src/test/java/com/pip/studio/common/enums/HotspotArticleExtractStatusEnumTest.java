package com.pip.studio.common.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotArticleExtractStatusEnumTest {

    @Test
    void allowedValuesCoverArticleExtractionResultAndResponseStates() {
        assertThat(HotspotArticleExtractStatusEnum.allowedValues()).containsExactly(
                "unknown",
                "success",
                "partial",
                "failed",
                "rate_limited"
        );
    }

    @Test
    void persistableValuesExcludeRateLimitedResponseState() {
        assertThat(HotspotArticleExtractStatusEnum.persistableValues()).containsExactly(
                "unknown",
                "success",
                "partial",
                "failed"
        );
        assertThat(HotspotArticleExtractStatusEnum.isPersistableValue("rate_limited")).isFalse();
        assertThat(HotspotArticleExtractStatusEnum.isResponseVisibleValue("rate_limited")).isTrue();
    }

    @Test
    void normalizeFallsBackWithoutLeakingUnknownAdapterStatus() {
        assertThat(HotspotArticleExtractStatusEnum.normalizeOrDefault(" success ", "failed")).isEqualTo("success");
        assertThat(HotspotArticleExtractStatusEnum.normalizeOrDefault("broken", "failed")).isEqualTo("failed");
        assertThat(HotspotArticleExtractStatusEnum.normalizeOrDefault("broken", "also-broken")).isEqualTo("unknown");
    }

    @Test
    void normalizePersistableRejectsRateLimitedWhenWritingSnapshot() {
        assertThat(HotspotArticleExtractStatusEnum.normalizePersistableOrDefault(" partial ", "failed")).isEqualTo("partial");
        assertThat(HotspotArticleExtractStatusEnum.normalizePersistableOrDefault("rate_limited", "failed")).isEqualTo("failed");
        assertThat(HotspotArticleExtractStatusEnum.normalizePersistableOrDefault("broken", "rate_limited")).isEqualTo("unknown");
    }
}
