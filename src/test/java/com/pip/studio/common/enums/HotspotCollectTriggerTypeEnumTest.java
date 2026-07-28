package com.pip.studio.common.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 热点采集触发方式枚举测试。
 */
class HotspotCollectTriggerTypeEnumTest {

    @Test
    void allowedValuesCoverCurrentCollectEntryPoints() {
        assertThat(HotspotCollectTriggerTypeEnum.allowedValues())
                .containsExactly(
                        "manual",
                        "schedule",
                        "retry",
                        "first_follow",
                        "viewing",
                        "websub"
                );
    }

    @Test
    void normalizeFallsBackToManualForUnknownValues() {
        assertThat(HotspotCollectTriggerTypeEnum.normalizeOrDefault(" first_follow ")).isEqualTo("first_follow");
        assertThat(HotspotCollectTriggerTypeEnum.normalizeOrDefault(" viewing ")).isEqualTo("viewing");
        assertThat(HotspotCollectTriggerTypeEnum.normalizeOrDefault("validate")).isEqualTo("manual");
        assertThat(HotspotCollectTriggerTypeEnum.normalizeOrDefault("worker")).isEqualTo("manual");
        assertThat(HotspotCollectTriggerTypeEnum.normalizeOrDefault("unknown")).isEqualTo("manual");
        assertThat(HotspotCollectTriggerTypeEnum.normalizeOrDefault("")).isEqualTo("manual");
    }

    @Test
    void allPersistedTriggersRepresentBusinessCollectionRuns() {
        assertThat(HotspotCollectTriggerTypeEnum.allowsChannelStatusTransition("manual")).isTrue();
        assertThat(HotspotCollectTriggerTypeEnum.allowsChannelStatusTransition("schedule")).isTrue();
        assertThat(HotspotCollectTriggerTypeEnum.allowsChannelStatusTransition("retry")).isTrue();
        assertThat(HotspotCollectTriggerTypeEnum.allowsChannelStatusTransition("first_follow")).isTrue();
        assertThat(HotspotCollectTriggerTypeEnum.allowsChannelStatusTransition("viewing")).isTrue();
        assertThat(HotspotCollectTriggerTypeEnum.allowsChannelStatusTransition("websub")).isTrue();
    }
}
