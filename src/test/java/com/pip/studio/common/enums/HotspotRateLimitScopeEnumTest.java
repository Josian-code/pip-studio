package com.pip.studio.common.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotRateLimitScopeEnumTest {

    @Test
    void allowedValuesCoverRefreshRateLimitScopes() {
        assertThat(HotspotRateLimitScopeEnum.allowedValues()).containsExactly(
                "workspace_refresh",
                "source_refresh",
                "refresh_global_concurrency",
                "refresh_platform_concurrency",
                "refresh_domain_concurrency",
                "refresh_proxy_exit_concurrency",
                "refresh_bridge_concurrency",
                "refresh_adapter_concurrency"
        );
    }

    @Test
    void normalizeFallsBackToWorkspaceRefresh() {
        assertThat(HotspotRateLimitScopeEnum.normalizeOrDefault(
                " source_refresh ",
                HotspotRateLimitScopeEnum.WORKSPACE_REFRESH.getValue()
        )).isEqualTo("source_refresh");
        assertThat(HotspotRateLimitScopeEnum.normalizeOrDefault(
                "bad-scope",
                HotspotRateLimitScopeEnum.WORKSPACE_REFRESH.getValue()
        )).isEqualTo("workspace_refresh");
    }
}
