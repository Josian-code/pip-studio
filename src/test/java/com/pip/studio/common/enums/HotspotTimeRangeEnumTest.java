package com.pip.studio.common.enums;

import com.pip.studio.config.redis.RedisConstant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotTimeRangeEnumTest {

    @Test
    void trendValuesExposeOnlyHotspotDetailWindows() {
        assertThat(HotspotTimeRangeEnum.trendValues()).containsExactly("6h", "24h", "7d");
    }

    @Test
    void defaultTrendValueMatchesHotspotDetailContract() {
        assertThat(HotspotTimeRangeEnum.defaultTrendValue()).isEqualTo("24h");
    }

    @Test
    void normalizeTrendValueKeepsOnlyTrendWindows() {
        assertThat(HotspotTimeRangeEnum.normalizeTrendValue(" 6h ")).isEqualTo("6h");
        assertThat(HotspotTimeRangeEnum.normalizeTrendValue("24h")).isEqualTo("24h");
        assertThat(HotspotTimeRangeEnum.normalizeTrendValue("7d")).isEqualTo("7d");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "12h", "3d", "30d", "custom", "today", "week"})
    void normalizeTrendValueFallsBackToTwentyFourHoursForUnsupportedWindows(String timeRange) {
        assertThat(HotspotTimeRangeEnum.normalizeTrendValue(timeRange)).isEqualTo("24h");
    }

    @Test
    void trendRedisMetadataMatchesDesignWindows() {
        assertThat(HotspotTimeRangeEnum.trendRedisKeyPrefix("6h")).isEqualTo(RedisConstant.HOTSPOT_TREND_6H);
        assertThat(HotspotTimeRangeEnum.trendRedisKeyPrefix("24h")).isEqualTo(RedisConstant.HOTSPOT_TREND_24H);
        assertThat(HotspotTimeRangeEnum.trendRedisKeyPrefix("7d")).isEqualTo(RedisConstant.HOTSPOT_TREND_7D);
        assertThat(HotspotTimeRangeEnum.trendRedisKeyPrefix("30d")).isEqualTo(RedisConstant.HOTSPOT_TREND_24H);

        assertThat(HotspotTimeRangeEnum.trendTtl("6h")).isEqualTo(Duration.ofHours(12));
        assertThat(HotspotTimeRangeEnum.trendTtl("24h")).isEqualTo(Duration.ofHours(48));
        assertThat(HotspotTimeRangeEnum.trendTtl("7d")).isEqualTo(Duration.ofDays(8));
        assertThat(HotspotTimeRangeEnum.trendTtl("custom")).isEqualTo(Duration.ofHours(48));

        assertThat(HotspotTimeRangeEnum.trendMaxPoints("6h")).isEqualTo(72);
        assertThat(HotspotTimeRangeEnum.trendMaxPoints("24h")).isEqualTo(96);
        assertThat(HotspotTimeRangeEnum.trendMaxPoints("7d")).isEqualTo(168);
        assertThat(HotspotTimeRangeEnum.trendMaxPoints("12h")).isEqualTo(96);
    }
}
