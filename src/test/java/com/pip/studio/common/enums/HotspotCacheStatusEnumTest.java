package com.pip.studio.common.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotCacheStatusEnumTest {

    @Test
    void allowedValuesCoverPublicCacheArticleAndExpansionSessionStates() {
        assertThat(HotspotCacheStatusEnum.allowedValues()).containsExactly(
                "fresh",
                "stale",
                "rebuilt",
                "fallback",
                "empty",
                "hit",
                "miss",
                "saved",
                "session",
                "persisted",
                "rate_limited"
        );
    }

    @Test
    void contextValuesKeepUserFacingContractsStable() {
        assertThat(HotspotCacheStatusEnum.listValues()).containsExactly("fresh", "stale", "rebuilt", "fallback", "empty");
        assertThat(HotspotCacheStatusEnum.trendValues()).containsExactly("fresh", "fallback", "empty");
        assertThat(HotspotCacheStatusEnum.articleValues()).containsExactly("hit", "miss", "saved", "rate_limited");
        assertThat(HotspotCacheStatusEnum.expansionValues()).containsExactly("session", "persisted", "rate_limited");
    }

    @Test
    void normalizeFallsBackToCallerDefaultInsteadOfLeakingUnknownValues() {
        assertThat(HotspotCacheStatusEnum.normalizeOrDefault(" fresh ", "fallback")).isEqualTo("fresh");
        assertThat(HotspotCacheStatusEnum.normalizeOrDefault("bad-cache-state", "fallback")).isEqualTo("fallback");
        assertThat(HotspotCacheStatusEnum.normalizeOrDefault("bad-cache-state", "bad-fallback")).isEqualTo("empty");
    }

    @Test
    void contextChecksRejectValuesFromOtherHotspotFlows() {
        assertThat(HotspotCacheStatusEnum.isListValue("rebuilt")).isTrue();
        assertThat(HotspotCacheStatusEnum.isListValue("session")).isFalse();
        assertThat(HotspotCacheStatusEnum.isTrendValue("fallback")).isTrue();
        assertThat(HotspotCacheStatusEnum.isTrendValue("rebuilt")).isFalse();
        assertThat(HotspotCacheStatusEnum.isArticleValue("saved")).isTrue();
        assertThat(HotspotCacheStatusEnum.isArticleValue("fresh")).isFalse();
        assertThat(HotspotCacheStatusEnum.isExpansionValue("persisted")).isTrue();
        assertThat(HotspotCacheStatusEnum.isExpansionValue("hit")).isFalse();
    }
}
