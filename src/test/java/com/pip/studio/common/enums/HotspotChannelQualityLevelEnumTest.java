package com.pip.studio.common.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 热点渠道质量等级枚举测试。
 */
class HotspotChannelQualityLevelEnumTest {

    @Test
    void qualityLevelValuesMatchChannelGovernanceVocabulary() {
        assertThat(HotspotChannelQualityLevelEnum.allowedValues())
                .containsExactly("excellent", "stable", "warning", "risk", "pending", "blocked", "disabled");
    }

    @Test
    void qualityLevelGroupsSupportChannelQualityStatistics() {
        assertThat(HotspotChannelQualityLevelEnum.isStableValue("excellent")).isTrue();
        assertThat(HotspotChannelQualityLevelEnum.isStableValue("stable")).isTrue();
        assertThat(HotspotChannelQualityLevelEnum.isWarningValue("warning")).isTrue();
        assertThat(HotspotChannelQualityLevelEnum.isWarningValue("pending")).isTrue();
        assertThat(HotspotChannelQualityLevelEnum.isRiskValue("risk")).isTrue();
        assertThat(HotspotChannelQualityLevelEnum.isBlockedValue("blocked")).isTrue();
        assertThat(HotspotChannelQualityLevelEnum.isBlockedValue("disabled")).isTrue();
    }

    @Test
    void qualityLevelCanBeDerivedFromChannelStatusAndScore() {
        assertThat(HotspotChannelQualityLevelEnum.fromChannelStatusAndScore("disabled", 100)).isEqualTo("disabled");
        assertThat(HotspotChannelQualityLevelEnum.fromChannelStatusAndScore("restricted", 100)).isEqualTo("blocked");
        assertThat(HotspotChannelQualityLevelEnum.fromChannelStatusAndScore("requires_auth", 100)).isEqualTo("blocked");
        assertThat(HotspotChannelQualityLevelEnum.fromChannelStatusAndScore("candidate", 54)).isEqualTo("risk");
        assertThat(HotspotChannelQualityLevelEnum.fromChannelStatusAndScore("candidate", 55)).isEqualTo("pending");
        assertThat(HotspotChannelQualityLevelEnum.fromChannelStatusAndScore("active", 85)).isEqualTo("excellent");
        assertThat(HotspotChannelQualityLevelEnum.fromChannelStatusAndScore("active", 70)).isEqualTo("stable");
        assertThat(HotspotChannelQualityLevelEnum.fromChannelStatusAndScore("active", 55)).isEqualTo("warning");
        assertThat(HotspotChannelQualityLevelEnum.fromChannelStatusAndScore("active", 54)).isEqualTo("risk");
        assertThat(HotspotChannelQualityLevelEnum.fromChannelStatusAndScore("enabled", 85)).isEqualTo("excellent");
    }
}
