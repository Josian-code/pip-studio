package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotFetchClient;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HotspotSourceFetchServiceTest {

    @Test
    void firstFollowReusesPreviewButOrdinaryRefreshFetchesAgain() {
        var client = mock(HotspotFetchClient.class);
        var service = new HotspotSourceFetchService(client);
        var cache = mock(com.pip.studio.module.inspiration.service.ops.HotspotCacheService.class);
        service.setPreviewCache(cache);
        var stored = new java.util.HashMap<String, com.pip.studio.module.external.hotspot.HotspotFetchResult>();
        when(cache.queryHash(any())).thenReturn("same-config");
        when(cache.getJson(any(), eq(com.pip.studio.module.external.hotspot.HotspotFetchResult.class)))
                .thenAnswer(call -> java.util.Optional.ofNullable(stored.get(call.getArgument(0))));
        org.mockito.Mockito.doAnswer(call -> {
            stored.put(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(cache).setJson(any(), any(), any());
        var channel = channel("rss", "{\"feedUrl\":\"https://example.com/feed\"}");
        var response = com.pip.studio.module.external.hotspot.HotspotFetchResult.success(
                externalRequest(channel), List.of(externalItem()), "", false);
        when(client.fetchFeed(any(), eq(30))).thenReturn(response);
        when(client.fetchFeed(any(), eq(0))).thenReturn(response);
        var context = com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext.builder()
                .workspaceId(10L).operatorUserId(20L).build();

        service.previewResult(context, channel, 30);
        assertThat(service.fetchFirstFollow(channel, 10L, 20L).items()).hasSize(1);
        verify(client, never()).fetchFeed(any(), eq(0));
        service.fetchFirstFollow(channel, 11L, 20L);
        service.fetchResult(channel, 0);
        verify(client, org.mockito.Mockito.times(2)).fetchFeed(any(), eq(0));
    }

    @Test
    void rejectsAdapterModeBeforeCallingExternalClient() {
        HotspotFetchClient client = mock(HotspotFetchClient.class);
        HotspotSourceFetchService service = new HotspotSourceFetchService(client);
        HotspotFetchChannelDTO channel = new HotspotFetchChannelDTO(
                "builtin",
                "Builtin",
                "adapter",
                "",
                "{\"apiUrl\":\"https://example.com/hot\"}"
        );

        assertThatThrownBy(() -> service.fetchResult(channel, 10))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("adapter 模式渠道");
        verify(client, never()).fetchFeed(any(), eq(10));
        verify(client, never()).fetchJsonApi(any(), eq(10));
        verify(client, never()).fetchHtml(any(), eq(10));
        verify(client, never()).fetchBridgeFeed(any(), eq(10));
    }

    @Test
    void rejectsMissingExecutableConfigBeforeCallingExternalClient() {
        HotspotFetchClient client = mock(HotspotFetchClient.class);
        HotspotSourceFetchService service = new HotspotSourceFetchService(client);
        HotspotFetchChannelDTO channel = new HotspotFetchChannelDTO(
                "missing",
                "Missing",
                "json",
                "",
                "{}"
        );

        assertThat(service.hasExecutableConfig(channel)).isFalse();
        assertThatThrownBy(() -> service.fetchResult(channel, 10))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("缺少可执行 rawConfigJson");
        verify(client, never()).fetchJsonApi(any(), eq(10));
    }

    @Test
    void partialSuccessStillPreservesResponseEvidence() {
        HotspotFetchClient client = mock(HotspotFetchClient.class);
        var request = channel("json", "{\"apiUrl\":\"https://example.com/api/hot\"}");
        when(client.fetchJsonApi(any(), eq(12))).thenReturn(
                com.pip.studio.module.external.hotspot.HotspotFetchResult.success(
                        externalRequest(request), List.of(externalItem()), "parse", true));
        byte[] bytes = "partial response".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        when(client.takeFailureEvidencePayload()).thenReturn(
                new com.pip.studio.module.external.hotspot.HotspotFailureEvidencePayload(bytes, "application/json"));

        var result = new HotspotSourceFetchService(client).fetchResult(request, 12);

        assertThat(result.failureEvidenceCandidate().payloadBytes()).isEqualTo(bytes);
        verify(client).takeFailureEvidencePayload();
        verify(client, never()).clearResponseEvidence();
    }

    @Test
    void routesJsonAndAttachesBusinessContextOutsideExternal() {
        HotspotFetchClient client = mock(HotspotFetchClient.class);
        HotspotSourceFetchService service = new HotspotSourceFetchService(client);
        HotspotFetchChannelDTO channel = channel(
                "json",
                """
                        {
                          "apiUrl":"https://example.com/api/hot",
                          "platformKey":"example",
                          "boardKey":"daily",
                          "collectionMode":"hot_list",
                          "timeWindow":"24h",
                          "region":"global",
                          "language":"en",
                          "mediaType":"article",
                          "sourceTopN":30,
                          "sourceTimezone":"UTC",
                          "queryMatched":true
                        }
                        """
        );
        com.pip.studio.module.external.hotspot.HotspotFetchedItem externalItem = externalItem();
        when(client.fetchJsonApi(any(), eq(12))).thenReturn(
                com.pip.studio.module.external.hotspot.HotspotFetchResult.success(
                        externalRequest(channel),
                        List.of(externalItem),
                        "",
                        false
                )
        );

        HotspotFetchResult result = service.fetchResult(channel, 12);

        verify(client).clearResponseEvidence();
        verify(client, never()).takeFailureEvidencePayload();
        assertThat(result.channelId()).isEqualTo(901L);
        assertThat(result.sourceKind()).isEqualTo("json");
        assertThat(result.hotlistEnabled()).isFalse();
        assertThat(result.subscriptionEnabled()).isTrue();
        assertThat(result.inspirationType()).isEqualTo("article");
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.platformKey()).isEqualTo("example");
        assertThat(item.sourceKey()).isEqualTo("example-source");
        assertThat(item.boardKey()).isEqualTo("daily");
        assertThat(item.timeWindow()).isEqualTo("24h");
        assertThat(item.region()).isEqualTo("global");
        assertThat(item.language()).isEqualTo("en");
        assertThat(item.mediaType()).isEqualTo("article");
        assertThat(item.sourceTopN()).isEqualTo(30);
        assertThat(item.sourceTimezone()).isEqualTo("UTC");
        assertThat(item.queryMatched()).isTrue();
        assertThat(item.sourceItemKey()).startsWith("example-source:external:");
        verify(client).fetchJsonApi(
                org.mockito.ArgumentMatchers.argThat(request ->
                        "example-source".equals(request.sourceKey())
                                && "json".equals(request.collectMode())
                                && "UTC".equals(request.sourceTimezone())
                ),
                eq(12)
        );
    }

    @Test
    void routesBridgeFeedInBusinessService() {
        HotspotFetchClient client = mock(HotspotFetchClient.class);
        HotspotSourceFetchService service = new HotspotSourceFetchService(client);
        HotspotFetchChannelDTO channel = channel(
                "rss",
                """
                        {
                          "bridgeBaseUrl":"https://rsshub.example.com",
                          "route":"/example/hot"
                        }
                        """
        );
        when(client.fetchBridgeFeed(any(), eq(5))).thenReturn(
                com.pip.studio.module.external.hotspot.HotspotFetchResult.success(
                        externalRequest(channel),
                        List.of(),
                        "",
                        false
                )
        );

        service.fetchResult(channel, 5);

        verify(client).fetchBridgeFeed(
                org.mockito.ArgumentMatchers.argThat(request ->
                        "example-source".equals(request.sourceKey())
                                && "rss".equals(request.collectMode())
                ),
                eq(5)
        );
        verify(client, never()).fetchFeed(any(), eq(5));
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://rsshub.example/twitter/user/example", "https://fxtwitter.com/example/feed.xml"})
    void previewsAndRefreshesPlainXTimelinesDirectlyWithOnlyMatchingFeedCheckpoints(String previousFeed) {
        var client = mock(HotspotFetchClient.class);
        var service = new HotspotSourceFetchService(client);
        String publicFeed = "https://fxtwitter.com/example/feed.xml";
        var channel = channel("rss", """
                {"providerType":"rsshub","route":"/twitter/user/example","sourceName":"X account",
                 "headers":{"X-Provider":"private"},
                 "fetchCheckpoint":{"resolvedFeedUrl":"%s","etag":"previous"}}
                """.formatted(previousFeed));
        var context = WorkspaceRequestContext.builder().workspaceId(10L).operatorUserId(20L).build();
        when(client.fetchFeed(any(), eq(5))).thenAnswer(call -> {
            com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO request = call.getArgument(0);
            var config = JsonPayloads.parseJson(request.rawConfigJson());
            assertThat(config.path("feedUrl").asText()).isEqualTo(publicFeed);
            assertThat(config.path("headers").has("X-Provider")).isFalse();
            assertThat(request.trustedPrivateNetworkOrigin()).isEmpty();
            assertThat(config.has("fetchCheckpoint")).isEqualTo(publicFeed.equals(previousFeed));
            return com.pip.studio.module.external.hotspot.HotspotFetchResult.success(request, List.of(externalItem()), "", false);
        });
        assertThat(service.previewResult(context, channel, 5).items()).hasSize(1);
        assertThat(service.fetchResult(channel, 5).items()).hasSize(1);
        verify(client, never()).fetchBridgeFeed(any(), eq(5));
    }

    @Test
    void compilesSystemRssHubRouteAgainstConfiguredProviderAtRuntime() {
        HotspotFetchClient client = mock(HotspotFetchClient.class);
        HotspotSubscriptionProviderProperties properties = new HotspotSubscriptionProviderProperties();
        properties.setRsshubBaseUrl("https://rsshub.example.com");
        HotspotSourceFetchService service = new HotspotSourceFetchService(client, properties);
        HotspotFetchChannelDTO channel = channel(
                "rss",
                """
                        {
                          "providerType":"rsshub",
                          "route":"/github/trending/daily",
                          "feedKind":"hotlist",
                          "bridgeType":"rsshub"
                        }
                        """
        );
        when(client.fetchBridgeFeed(any(), eq(5))).thenReturn(
                com.pip.studio.module.external.hotspot.HotspotFetchResult.success(
                        externalRequest(channel),
                        List.of(),
                        "",
                        false
                )
        );

        service.fetchResult(channel, 5);

        verify(client).fetchBridgeFeed(
                org.mockito.ArgumentMatchers.argThat(request ->
                        request.rawConfigJson().contains(
                                "\"feedUrl\":\"https://rsshub.example.com/github/trending/daily\""
                        ) && "https://rsshub.example.com:443".equals(
                                request.trustedPrivateNetworkOrigin()
                        )
                                && request.trustedProviderResponseTimeoutMillis() == 75000
                                && request.trustedProviderRequestTimeoutMillis() == 90000
                ),
                eq(5)
        );
    }

    @Test
    void doesNotTrustUserSuppliedDirectFeedEvenWhenBridgeTypeIsSpoofed() {
        HotspotFetchClient client = mock(HotspotFetchClient.class);
        HotspotSubscriptionProviderProperties properties = new HotspotSubscriptionProviderProperties();
        properties.setRsshubBaseUrl("http://127.0.0.1:1200");
        HotspotSourceFetchService service = new HotspotSourceFetchService(client, properties);
        HotspotFetchChannelDTO channel = channel(
                "rss",
                """
                        {
                          "providerType":"rsshub",
                          "bridgeType":"rsshub",
                          "feedUrl":"http://127.0.0.1:1200/github/trending/daily"
                        }
                        """
        );
        when(client.fetchBridgeFeed(any(), eq(5))).thenReturn(
                com.pip.studio.module.external.hotspot.HotspotFetchResult.success(
                        externalRequest(channel),
                        List.of(),
                        "",
                        false
                )
        );

        service.fetchResult(channel, 5);

        verify(client).fetchBridgeFeed(
                org.mockito.ArgumentMatchers.argThat(request ->
                        request.trustedPrivateNetworkOrigin().isBlank()
                                && request.trustedProviderResponseTimeoutMillis() == 0
                                && request.trustedProviderRequestTimeoutMillis() == 0
                ),
                eq(5)
        );
    }

    private HotspotFetchChannelDTO channel(String collectMode, String config) {
        return new HotspotFetchChannelDTO(
                "example-source",
                "Example",
                collectMode,
                "https://example.com/",
                config,
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                null,
                "",
                901L,
                collectMode,
                false,
                true,
                "article"
        );
    }

    private com.pip.studio.module.external.hotspot.HotspotFetchedItem externalItem() {
        return com.pip.studio.module.external.hotspot.HotspotFetchedItem.sourceItem(
                "Example item",
                "Example",
                "https://example.com/items/1",
                "",
                10D,
                "summary",
                "2026-07-14T00:00:00Z",
                "item-1",
                1,
                "10",
                "{\"views\":10}",
                "",
                "",
                "digest"
        );
    }

    private com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO externalRequest(
            HotspotFetchChannelDTO channel
    ) {
        return new com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO(
                channel.sourceKey(),
                channel.sourceName(),
                channel.collectMode(),
                channel.homeUrl(),
                channel.rawConfigJson(),
                channel.sourceTimezone()
        );
    }
}
