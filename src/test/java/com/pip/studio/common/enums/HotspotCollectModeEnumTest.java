package com.pip.studio.common.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotCollectModeEnumTest {

    @Test
    void allowedValuesShouldOnlyExposeV121CollectModes() {
        assertThat(HotspotCollectModeEnum.allowedValues())
                .containsExactly("rss", "json", "html", "adapter");
        assertThat(HotspotCollectModeEnum.defaultValue()).isEqualTo("rss");
    }

    @Test
    void normalizeShouldOnlyTrimAndLowercaseCurrentCollectModes() {
        assertThat(HotspotCollectModeEnum.normalize(" RSS ")).isEqualTo("rss");
        assertThat(HotspotCollectModeEnum.normalize("Json")).isEqualTo("json");
        assertThat(HotspotCollectModeEnum.normalize("HTML")).isEqualTo("html");
        assertThat(HotspotCollectModeEnum.normalize("Adapter")).isEqualTo("adapter");
        assertThat(HotspotCollectModeEnum.isAllowedValue("java_rss")).isFalse();
    }
}
