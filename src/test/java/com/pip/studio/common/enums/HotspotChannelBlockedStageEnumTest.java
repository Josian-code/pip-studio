package com.pip.studio.common.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotChannelBlockedStageEnumTest {

    @Test
    void exposesDesignBlockedStageVocabulary() {
        assertThat(HotspotChannelBlockedStageEnum.allowedValues())
                .containsExactly(
                        "discover_url",
                        "fetch",
                        "parse",
                        "auth",
                        "login",
                        "cookie",
                        "signature",
                        "rate_limit",
                        "captcha",
                        "render",
                        "session_expired",
                        "credential_invalid",
                        "proxy_failed",
                        "bridge_instance_down",
                        "bridge_route_failed",
                        "bridge_route_forbidden",
                        "source_blocked",
                        "source_auth_required",
                        "legal",
                        "legal_blocked",
                        "human_required",
                        "license",
                        "stability"
                );
        assertThat(HotspotChannelBlockedStageEnum.defaultValue()).isEqualTo("fetch");
    }

    @Test
    void validatesAndNormalizesBlockedStageValues() {
        assertThat(HotspotChannelBlockedStageEnum.normalizeOrDefault(" auth ")).isEqualTo("auth");
        assertThat(HotspotChannelBlockedStageEnum.normalizeOrDefault(" session_expired ")).isEqualTo("session_expired");
        assertThat(HotspotChannelBlockedStageEnum.normalizeOrDefault("")).isEqualTo("fetch");
        assertThat(HotspotChannelBlockedStageEnum.isAllowedValue("captcha")).isTrue();
        assertThat(HotspotChannelBlockedStageEnum.isAllowedValue("proxy_failed")).isTrue();
        assertThat(HotspotChannelBlockedStageEnum.isAllowedValue("bridge_route_forbidden")).isTrue();
        assertThat(HotspotChannelBlockedStageEnum.isAllowedValue("network")).isFalse();
        assertThat(HotspotChannelBlockedStageEnum.isAllowedValue("anti_bot")).isFalse();
    }
}
