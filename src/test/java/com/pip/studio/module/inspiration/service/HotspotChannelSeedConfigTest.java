package com.pip.studio.module.inspiration.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.HashSet;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotChannelSeedConfigTest {
    @Test
    void everyExecutableSeedResolvesAgainstTheConfiguredInstanceAndTemplatesRemainUnscheduled() throws Exception {
        var catalog = new ObjectMapper().readTree(Path.of(
                "docs/product-planning/data/hotspot-reference-coverage/canonical-channel-catalog.json").toFile());
        var provider = new HotspotSubscriptionProviderProperties();
        provider.setRsshubBaseUrl("http://rsshub:1200");
        var platforms = new HashSet<Long>();
        var hotlistPlatforms = new HashSet<Long>();
        var primaryPlatforms = new HashSet<Long>();
        var xTemplates = new HashSet<String>();
        var routes = new HashSet<String>();
        for (var channel : catalog.path("channels")) {
            long platform = channel.path("f_platform_id").asLong();
            platforms.add(platform);
            var config = channel.path("f_config_json");
            String key = channel.path("f_channel_key").asText();
            assertThat(channel.path("f_collect_mode").asText()).as(key).isEqualTo("rss");
            assertThat(channel.path("f_source_kind").asText()).as(key).isEqualTo("rss");
            if (config.path("requiresInstantiation").asBoolean()) {
                assertThat(channel.path("f_collect_policy").asText()).as(key).isEqualTo("manual");
                if ("fxtwitter".equals(config.path("providerType").asText())) {
                    assertThat(platform).isEqualTo(1102337722156660L);
                    assertThat(config.path("feedUrlTemplate").asText()).matches("https://(api[.])?fxtwitter[.]com/.*");
                    xTemplates.add(key);
                } else {
                    assertThat(config.path("providerType").asText()).isEqualTo("rsshub");
                    assertThat(config.path("routeTemplate").asText()).startsWith("/");
                }
                continue;
            }
            String route = config.path("route").asText();
            assertThat(routes.add(route)).as(key).isTrue();
            var runtime = provider.resolveRuntimeProviderConfig(config.toString());
            assertThat(runtime.trustedPrivateNetworkOrigin()).isEqualTo("http://rsshub:1200");
            if (channel.path("f_hotlist_enabled").asBoolean()) {
                hotlistPlatforms.add(platform);
                assertThat(config.path("rankingOrder").asText()).as(key).isEqualTo("feed_order");
                if (channel.path("f_is_primary_hotlist").asBoolean()) {
                    assertThat(primaryPlatforms.add(platform)).as(key).isTrue();
                }
            }
        }
        assertThat(xTemplates).hasSize(11);
        assertThat(primaryPlatforms).isNotEmpty().isEqualTo(hotlistPlatforms);
        assertThat(platforms).hasSize(catalog.path("platforms").size());
    }
}
