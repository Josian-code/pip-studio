package com.pip.studio.common.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 热点渠道反爬等级枚举测试。
 */
class HotspotChannelAntiBotLevelEnumTest {

    @Test
    void antiBotLevelValuesMatchHotspotChannelVocabulary() {
        assertThat(HotspotChannelAntiBotLevelEnum.allowedValues())
                .containsExactly("none", "low", "medium", "high");
        assertThat(HotspotChannelAntiBotLevelEnum.defaultValue()).isEqualTo("none");
    }

    @Test
    void normalizeDefaultsUnknownOrBlankToNone() {
        assertThat(HotspotChannelAntiBotLevelEnum.normalizeOrDefault(" HIGH ")).isEqualTo("high");
        assertThat(HotspotChannelAntiBotLevelEnum.normalizeOrDefault("unknown")).isEqualTo("none");
        assertThat(HotspotChannelAntiBotLevelEnum.normalizeOrDefault("")).isEqualTo("none");
        assertThat(HotspotChannelAntiBotLevelEnum.normalizeOrDefault(null)).isEqualTo("none");
    }

    @Test
    void antiBotLevelDefinesDeferredHighAndWeightPenaltyRules() {
        assertThat(HotspotChannelAntiBotLevelEnum.isDeferredValue("none")).isFalse();
        assertThat(HotspotChannelAntiBotLevelEnum.isDeferredValue("low")).isFalse();
        assertThat(HotspotChannelAntiBotLevelEnum.isDeferredValue("medium")).isTrue();
        assertThat(HotspotChannelAntiBotLevelEnum.isDeferredValue("high")).isTrue();

        assertThat(HotspotChannelAntiBotLevelEnum.isHighValue("high")).isTrue();
        assertThat(HotspotChannelAntiBotLevelEnum.isHighValue("medium")).isFalse();
        assertThat(HotspotChannelAntiBotLevelEnum.channelWeightMultiplier("none")).isEqualTo(1D);
        assertThat(HotspotChannelAntiBotLevelEnum.channelWeightMultiplier("low")).isEqualTo(1D);
        assertThat(HotspotChannelAntiBotLevelEnum.channelWeightMultiplier("medium")).isEqualTo(0.85D);
        assertThat(HotspotChannelAntiBotLevelEnum.channelWeightMultiplier("high")).isEqualTo(0.70D);
    }
}
