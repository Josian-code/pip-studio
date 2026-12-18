package com.pip.studio.module.inspiration.service.ops;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotSubscriptionProviderPropertiesTest {
    @Test
    void bindsOnlyTheConfiguredOriginAndRetainsTheRoute() {
        var props = new HotspotSubscriptionProviderProperties();
        props.setRsshubBaseUrl("http://rsshub:1200/");
        String stored = HotspotSubscriptionProviderProperties.sourceConfig("rsshub://github/trending/daily/any?limit=10", "GitHub").toString();
        var result = props.resolveRuntimeProviderConfig(stored);
        assertThat(result.trustedPrivateNetworkOrigin()).isEqualTo("http://rsshub:1200");
        assertThat(result.configJson()).contains("http://rsshub:1200/github/trending/daily/any?limit=10");
        assertThat(stored).doesNotContain("http://");
    }

    @Test
    void rejectsDirectEndpointsAndUnrenderedTemplatesEvenWithAnInstance() {
        var props = new HotspotSubscriptionProviderProperties();
        props.setRsshubBaseUrl("https://hub.example");
        for (String invalid : java.util.List.of(
                "{\"feedUrl\":\"https://example.com\"}",
                "{\"providerType\":\"rsshub\",\"route\":\"/foo\",\"feedUrl\":\"https://example.com\"}",
                "{\"providerType\":\"rsshub\",\"route\":\"//another.example/foo\"}",
                "{\"providerType\":\"rsshub\",\"route\":\"/foo/:id\"}",
                "{\"providerType\":\"rsshub\",\"route\":\"/foo/%2e%2e/admin\"}",
                "{\"providerType\":\"direct\",\"route\":\"/foo\"}")) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> props.resolveRuntimeProviderConfig(invalid))
                    .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
        }
    }
}
