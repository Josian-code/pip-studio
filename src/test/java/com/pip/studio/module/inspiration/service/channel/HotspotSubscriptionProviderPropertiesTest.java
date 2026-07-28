package com.pip.studio.module.inspiration.service.channel;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotSubscriptionProviderPropertiesTest {

    @Test
    void resolvesZeroInputRssHubRouteWithoutPersistingProviderBaseUrl() {
        HotspotSubscriptionProviderProperties properties = new HotspotSubscriptionProviderProperties();
        properties.setRsshubBaseUrl("http://rsshub.internal:1200/");

        HotspotSubscriptionProviderProperties.ResolvedProviderConfig resolved =
                properties.resolveRuntimeProviderConfig("""
                {
                  "providerType": "rsshub",
                  "routeTemplate": "/github/trending/daily",
                  "route": "/github/trending/daily",
                  "feedKind": "hotlist"
                }
                """);
        String runtimeConfig = resolved.configJson();

        assertThat(JsonPayloads.textField(JsonPayloads.parseJson(runtimeConfig), "feedUrl"))
                .isEqualTo("http://rsshub.internal:1200/github/trending/daily");
        assertThat(runtimeConfig).contains("\"bridgeType\":\"rsshub\"");
        assertThat(resolved.trustedPrivateNetworkOrigin())
                .isEqualTo("http://rsshub.internal:1200");
        assertThat(resolved.responseTimeoutMillis()).isEqualTo(75000);
        assertThat(resolved.requestTimeoutMillis()).isEqualTo(90000);
    }

    @Test
    void resolvesRssBridgeAtomFeedAndLeavesParameterizedRouteUnresolved() {
        HotspotSubscriptionProviderProperties properties = new HotspotSubscriptionProviderProperties();
        properties.setRssBridgeBaseUrl("http://rssbridge.internal:3000");

        String bridgeConfig = properties.resolveRuntimeConfig("""
                {
                  "providerType": "rss-bridge",
                  "bridgeName": "ReutersBridge",
                  "bridgeContext": "default"
                }
                """);
        String parameterizedConfig = properties.resolveRuntimeConfig("""
                {
                  "providerType": "rsshub",
                  "routeTemplate": "/youtube/user/:id"
                }
                """);

        assertThat(JsonPayloads.textField(JsonPayloads.parseJson(bridgeConfig), "feedUrl"))
                .isEqualTo("http://rssbridge.internal:3000/?action=display&bridge=ReutersBridge&format=Atom");
        assertThat(JsonPayloads.textField(JsonPayloads.parseJson(parameterizedConfig), "feedUrl"))
                .isBlank();
    }

    @Test
    void omitsSharedAndNumericRssBridgeContexts() {
        HotspotSubscriptionProviderProperties properties = new HotspotSubscriptionProviderProperties();
        properties.setRssBridgeBaseUrl("http://rssbridge.internal:3000");

        String sharedContext = properties.resolveRuntimeConfig("""
                {
                  "providerType": "rss-bridge",
                  "bridgeName": "YoutubeBridge",
                  "bridgeContext": "global"
                }
                """);
        String numericContext = properties.resolveRuntimeConfig("""
                {
                  "providerType": "rss-bridge",
                  "bridgeName": "GelbooruBridge",
                  "bridgeContext": "0"
                }
                """);

        assertThat(JsonPayloads.textField(JsonPayloads.parseJson(sharedContext), "feedUrl"))
                .isEqualTo("http://rssbridge.internal:3000/?action=display&bridge=YoutubeBridge&format=Atom");
        assertThat(JsonPayloads.textField(JsonPayloads.parseJson(numericContext), "feedUrl"))
                .isEqualTo("http://rssbridge.internal:3000/?action=display&bridge=GelbooruBridge&format=Atom");
    }

    @Test
    void usesRuntimeProviderTypeForRepairedRssBridgeSource() {
        HotspotSubscriptionProviderProperties properties = new HotspotSubscriptionProviderProperties();
        properties.setRsshubBaseUrl("http://rsshub.internal:1200");
        properties.setRssBridgeBaseUrl("http://rssbridge.internal:3000");

        HotspotSubscriptionProviderProperties.ResolvedProviderConfig resolved =
                properties.resolveRuntimeProviderConfig("""
                        {
                          "providerType":"rss-bridge",
                          "runtimeProviderType":"rsshub",
                          "routeTemplate":"/blizzard/news/en-US"
                        }
                        """);
        JsonNode config = JsonPayloads.parseJson(resolved.configJson());

        assertThat(JsonPayloads.textField(config, "feedUrl"))
                .isEqualTo("http://rsshub.internal:1200/blizzard/news/en-US");
        assertThat(JsonPayloads.textField(config, "bridgeType")).isEqualTo("rsshub");
        assertThat(resolved.trustedPrivateNetworkOrigin()).isEqualTo("http://rsshub.internal:1200");
    }

    @Test
    void doesNotTrustPersistedFeedUrlOrUnconfiguredProviderBaseUrl() {
        HotspotSubscriptionProviderProperties properties = new HotspotSubscriptionProviderProperties();
        properties.setRsshubBaseUrl("http://127.0.0.1:1200");

        HotspotSubscriptionProviderProperties.ResolvedProviderConfig directFeed =
                properties.resolveRuntimeProviderConfig("""
                        {
                          "providerType":"rsshub",
                          "bridgeType":"rsshub",
                          "feedUrl":"http://127.0.0.1:1200/github/trending/daily"
                        }
                        """);
        HotspotSubscriptionProviderProperties.ResolvedProviderConfig foreignBase =
                properties.resolveRuntimeProviderConfig("""
                        {
                          "providerType":"rsshub",
                          "providerBaseUrl":"http://127.0.0.1:1300",
                          "route":"/github/trending/daily"
                        }
                        """);

        assertThat(directFeed.trustedPrivateNetworkOrigin()).isBlank();
        assertThat(foreignBase.trustedPrivateNetworkOrigin()).isBlank();
        assertThat(directFeed.responseTimeoutMillis()).isZero();
        assertThat(foreignBase.requestTimeoutMillis()).isZero();
    }
}
