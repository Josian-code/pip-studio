package com.pip.studio.common.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotChannelLifecycleStatusEnumTest {

    @Test
    void exposesDesignVocabularyAndOperationalStatusSets() {
        assertThat(HotspotChannelLifecycleStatusEnum.allowedValues())
                .containsExactly("candidate", "active", "paused", "restricted", "disabled");
        assertThat(HotspotChannelLifecycleStatusEnum.backendCollectableValues())
                .containsExactly("active");
        assertThat(HotspotChannelLifecycleStatusEnum.validationValues())
                .containsExactly("candidate", "active", "paused", "restricted");
        assertThat(HotspotChannelLifecycleStatusEnum.adminValidationFetchableValues())
                .containsExactly("candidate", "active");
        assertThat(HotspotChannelLifecycleStatusEnum.adminComplianceValues())
                .containsExactly("paused", "restricted", "disabled");
        assertThat(HotspotChannelLifecycleStatusEnum.defaultValue()).isEqualTo("candidate");
    }

    @Test
    void classifiesChannelStatusForCollectAndRiskBoundaries() {
        assertThat(HotspotChannelLifecycleStatusEnum.isBackendCollectableValue(" active ")).isTrue();
        assertThat(HotspotChannelLifecycleStatusEnum.isBackendCollectableValue("enabled")).isTrue();
        assertThat(HotspotChannelLifecycleStatusEnum.isBackendCollectableValue("restricted")).isFalse();
        assertThat(HotspotChannelLifecycleStatusEnum.isAdminValidationFetchableValue("candidate")).isTrue();
        assertThat(HotspotChannelLifecycleStatusEnum.isAdminValidationFetchableValue("requires_auth")).isFalse();
        assertThat(HotspotChannelLifecycleStatusEnum.isBlockedValue("restricted")).isTrue();
        assertThat(HotspotChannelLifecycleStatusEnum.isBlockedValue("requires_auth")).isTrue();
        assertThat(HotspotChannelLifecycleStatusEnum.isBlockedValue("active")).isFalse();
        assertThat(HotspotChannelLifecycleStatusEnum.isAllowedValue("unknown")).isFalse();
    }
}
