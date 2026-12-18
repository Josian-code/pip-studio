package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BridgeFeedHotspotAdapterTest {

    private static final String POST = """
            <rss version="2.0"><channel><item><title>Timeline post</title>
            <link>https://x.com/example/status/123</link></item></channel></rss>
            """;

    @ParameterizedTest
    @CsvSource({
            "rss,https://fxtwitter.com/NASA/feed.xml?count=1&safe=0&with_replies=0,/twitter/user/NASA",
            "rss,https://fxtwitter.com/NASA/feed.xml?with_replies=1,/twitter/user/NASA/includeReplies=true",
            "rss,https://fxtwitter.com/NASA/media.xml?count=1,/twitter/media/NASA",
            "trends,https://api.fxtwitter.com/2/trends?count=1,/twitter/trends"
    })
    void mapsFxTemplateToEquivalentRssHubRouteWithoutChangingNextRefresh(String kind, String fx, String route) {
        var properties = new HotspotSubscriptionProviderProperties();
        properties.setRsshubBaseUrl("http://127.0.0.1:1200/");
        var config = JsonPayloads.objectNode().put("feedUrl", fx).put("fxTwitterFeed", kind).put("fxTwitterCount", 1);
        config.putObject("fetchCheckpoint").put("resolvedFeedUrl", "http://127.0.0.1:1200" + route);
        var runtime = properties.resolveRuntimeProviderConfig(config.toString());
        var channel = new HotspotFetchChannelDTO("example", "Example", "rss", "", runtime.configJson(), "",
                runtime.trustedPrivateNetworkOrigin(), runtime.responseTimeoutMillis(), runtime.requestTimeoutMillis());
        var calls = new java.util.ArrayList<String>();
        var adapter = BridgeFeedHotspotAdapter.withRequestLoader(request -> {
            calls.add(request.url());
            if (request.url().equals(fx)) {
                assertThat(request.trustedPrivateNetworkOrigin()).isEmpty();
                throw new HotspotFetchEvidenceException(null, null, 500);
            }
            assertThat(request.trustedPrivateNetworkOrigin()).isEqualTo("http://127.0.0.1:1200");
            String body = POST.replace("</channel>", "<item><title>Two</title><link>https://x.com/example/status/456</link></item></channel>");
            return new HotspotConfiguredRequest.Response(body, Map.of(), request.url());
        }, HotspotFeedParsingClient.localDefault());
        for (int limit : new int[]{5, 0}) {
            var result = adapter.fetch(channel, limit);
            assertThat(result.items()).hasSize(1);
            assertThat(result.diagnosticJson()).doesNotContain("127.0.0.1");
        }
        String fallback = "http://127.0.0.1:1200" + route;
        assertThat(calls).containsExactly(fx, fallback, fx, fallback);
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://fxtwitter.com/NASA/feed.xml?safe=1", "https://fxtwitter.com/NASA/feed.xml?lang=zh",
            "https://fxtwitter.com/NASA/media.xml?with_replies=1", "https://other.example/NASA/feed.xml"})
    void doesNotDiscardUnsupportedFiltersOrTrustUnrelatedFeeds(String url) {
        var properties = new HotspotSubscriptionProviderProperties();
        properties.setRsshubBaseUrl("http://127.0.0.1:1200");
        var config = JsonPayloads.objectNode().put("feedUrl", url).put("fxTwitterFeed", "rss");
        var runtime = properties.resolveRuntimeProviderConfig(config.toString());
        assertThat(runtime.configJson()).isEqualTo(config.toString());
        assertThat(runtime.trustedPrivateNetworkOrigin()).isEmpty();
    }

    @Test
    void propagatesRssHubFailureWithoutRetryingFxAgain() {
        var calls = new java.util.ArrayList<String>();
        var failed = new HotspotFetchEvidenceException(null, null, 503);
        var adapter = BridgeFeedHotspotAdapter.withBodyLoader((url, referer) -> {
            calls.add(url);
            if (calls.size() == 1) throw new HotspotFetchEvidenceException(null, null, 404);
            throw failed;
        });
        var channel = new HotspotFetchChannelDTO("example", "Example", "rss", "", """
                {"bridgeBaseUrl":"https://rsshub.example","bridgeType":"rsshub","route":"/twitter/user/example"}
                """, "", "https://rsshub.example:443");
        assertThatThrownBy(() -> adapter.fetch(channel, 5)).isSameAs(failed);
        assertThat(calls).containsExactly("https://fxtwitter.com/example/feed.xml", "https://rsshub.example/twitter/user/example");
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 404, 429, 500, 503, 0})
    void triesFxFirstAndFallsBackOnceWithIsolatedHeaders(int status) {
        var calls = new java.util.ArrayList<String>();
        var adapter = BridgeFeedHotspotAdapter.withRequestLoader(request -> {
            calls.add(request.url());
            if (calls.size() == 1) {
                assertThat(request.trustedPrivateNetworkOrigin()).isEmpty();
                assertThat(request.headers()).doesNotContainKey("X-Provider");
                assertThat(request.runtimeHeaders()).doesNotContainKey("If-None-Match");
                if (status == 429) throw new HotspotUpstreamRateLimitException(429, 10, "");
                if (status == 0) throw new com.pip.studio.common.exception.BusinessException(
                        com.pip.studio.common.code.Code.HOTSPOT_SOURCE_REQUEST_FAILED);
                if (status != 200) throw new HotspotFetchEvidenceException(null, null, status);
                return new HotspotConfiguredRequest.Response("<rss version='2.0'><channel/></rss>", Map.of(), request.url());
            }
            assertThat(request.trustedPrivateNetworkOrigin()).isEqualTo("https://rsshub.example:443");
            assertThat(request.runtimeHeaders()).doesNotContainKey("If-None-Match");
            return new HotspotConfiguredRequest.Response(POST, Map.of(), request.url());
        }, HotspotFeedParsingClient.localDefault());
        var channel = new HotspotFetchChannelDTO("example", "Example", "rss", "", """
                {"bridgeBaseUrl":"https://rsshub.example","bridgeType":"rsshub","route":"/twitter/user/example",
                 "headers":{"X-Provider":"private"},"fetchCheckpoint":{"parserRevision":"feed-parser-compat-v5","etag":"private"}}
                """, "", "https://rsshub.example:443");
        var result = adapter.fetch(channel, 5);
        assertThat(calls).containsExactly("https://fxtwitter.com/example/feed.xml", "https://rsshub.example/twitter/user/example");
        assertThat(result.items()).extracting(HotspotFetchedItem::title).containsExactly("Timeline post");
        var diagnostic = JsonPayloads.parseJson(result.diagnosticJson());
        assertThat(diagnostic.path("failoverUsed").asBoolean()).isTrue();
        assertThat(diagnostic.path("usedEndpoint").asText()).isEqualTo("rsshub://twitter/user/example");
        assertThat(diagnostic.path("resolvedFeedUrl").asText()).isEqualTo("https://fxtwitter.com/example/feed.xml");
        assertThat(diagnostic.has("outputCheckpoint")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 304})
    void doesNotFetchRssHubWhenFxSucceededOrWasNotModified(int status) {
        var adapter = BridgeFeedHotspotAdapter.withRequestLoader(request -> {
            assertThat(request.url()).isEqualTo("https://fxtwitter.com/example/feed.xml");
            assertThat(request.runtimeHeaders()).containsEntry("If-None-Match", "fx");
            return new HotspotConfiguredRequest.Response(status == 304 ? new byte[0] : POST.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    status, Map.of(), request.url(), 1, List.of());
        }, HotspotFeedParsingClient.localDefault());
        var channel = new HotspotFetchChannelDTO("example", "Example", "rss", "", """
                {"bridgeBaseUrl":"https://rsshub.example","bridgeType":"rsshub","route":"/twitter/user/example",
                 "fetchCheckpoint":{"resolvedFeedUrl":"https://fxtwitter.com/example/feed.xml","parserRevision":"feed-parser-compat-v5","etag":"fx"}}
                """, "", "https://rsshub.example:443");
        var result = adapter.fetch(channel, 5);
        assertThat(result.notModified()).isEqualTo(status == 304);
        assertThat(result.items()).hasSize(status == 304 ? 0 : 1);
    }

    @ParameterizedTest
    @CsvSource({"/twitter/user/example,403", "/twitter/user/example/onlyMedia=true,503",
            "/twitter/list/123,503"})
    void doesNotRetryAccessDenialsOrChangeRouteSemantics(String route, int status) {
        var failure = new HotspotFetchEvidenceException(null, null, status);
        var adapter = BridgeFeedHotspotAdapter.withBodyLoader((url, referer) -> {
            assertThat(url).isEqualTo(status == 403 ? "https://fxtwitter.com/example/feed.xml" : "https://rsshub.example" + route);
            throw failure;
        });
        var config = JsonPayloads.objectNode().put("route", route).put("bridgeType", "rsshub")
                .put("bridgeBaseUrl", "https://rsshub.example");
        var channel = new HotspotFetchChannelDTO("example", "Example", "rss", "", config.toString(), "", "https://rsshub.example:443");
        assertThatThrownBy(() -> adapter.fetch(channel, 5)).isSameAs(failure);
    }

    @Test
    void preservesFeedTransportControlsWhenDelegatingBridgeRoute() {
        AtomicReference<HotspotConfiguredRequest> capturedRequest = new AtomicReference<>();
        BridgeFeedHotspotAdapter adapter = BridgeFeedHotspotAdapter.withRequestLoader(request -> {
            capturedRequest.set(request);
            return new HotspotConfiguredRequest.Response(
                    """
                            <?xml version="1.0" encoding="UTF-8"?>
                            <rss version="2.0"><channel><item>
                              <title>Large bridge feed</title>
                              <link>https://example.com/large-feed</link>
                            </item></channel></rss>
                            """,
                    Map.of("Content-Type", List.of("application/rss+xml")),
                    request.url()
            );
        }, HotspotFeedParsingClient.localDefault());

        adapter.fetch(
                new HotspotFetchChannelDTO(
                        "large-rsshub-feed",
                        "Large RSSHub Feed",
                        "rss",
                        "https://example.com/",
                        """
                                {
                                  "bridgeBaseUrl": "https://rsshub.example.com",
                                  "route": "/example/large",
                                  "sourceName": "Large RSSHub Feed",
                                  "queryMatched": true,
                                  "maxResponseBytes": 33554432,
                                  "headers": {"User-Agent": "Pip-Studio/1.0"},
                                  "fetchCheckpoint": {
                                    "parserRevision": "feed-parser-compat-v5",
                                    "etag": "bridge-etag"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(capturedRequest.get()).isNotNull();
        assertThat(capturedRequest.get().maxResponseBytes()).isEqualTo(32 * 1024 * 1024);
        assertThat(capturedRequest.get().headers()).containsEntry("User-Agent", "Pip-Studio/1.0");
        assertThat(capturedRequest.get().runtimeHeaders())
                .containsEntry("If-None-Match", "bridge-etag");
    }

    @Test
    void fetchesRssHubRouteThroughFeedParser() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>Bridge adapter resolves RSSHub route</title>
                      <link>https://www.reddit.com/r/technology/comments/bridge</link>
                      <description>RSSHub route output is still a normal feed.</description>
                      <pubDate>Wed, 01 Jul 2026 09:45:00 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;
        BridgeFeedHotspotAdapter adapter = BridgeFeedHotspotAdapter.withBodyLoader((url, referer) -> {
            assertThat(url).isEqualTo("https://rsshub.example.com/reddit/r/technology");
            assertThat(referer).isEqualTo("https://www.reddit.com/r/technology/");
            return body;
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "reddit-technology",
                        "Reddit Technology",
                        "rss",
                        "https://www.reddit.com/r/technology/",
                        """
                                {
                                  "bridgeBaseUrl": "https://rsshub.example.com",
                                  "route": "/reddit/r/technology",
                                  "sourceName": "Reddit Technology",
                                  "queryMatched": true
                                }
                                """
                ),
                5
        );

        assertThat(result.partial()).isFalse();
        assertThat(result.items()).hasSize(1);
        assertThat(result.items().getFirst().source()).isEqualTo("Reddit Technology");
        assertThat(result.items().getFirst().title()).isEqualTo("Bridge adapter resolves RSSHub route");
        assertThat(result.items().getFirst().publishedAt()).isEqualTo("2026-07-01T09:45:00Z");
    }

    @Test
    void fetchesRssBridgeFeedUrlThroughFeedParser() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <feed xmlns="http://www.w3.org/2005/Atom">
                  <entry>
                    <title>RSS bridge emits Atom update</title>
                    <link rel="alternate" href="https://www.reuters.com/markets/example" />
                    <updated>2026-07-01T09:55:00Z</updated>
                    <summary>Market update from an rss-bridge instance.</summary>
                  </entry>
                </feed>
                """;
        BridgeFeedHotspotAdapter adapter = BridgeFeedHotspotAdapter.withBodyLoader((url, referer) -> {
            assertThat(url).isEqualTo("https://rssbridge.example.com/?action=display&bridge=ReutersBridge&format=Atom");
            assertThat(referer).isEqualTo("https://www.reuters.com/");
            return body;
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "reuters-world",
                        "Reuters World",
                        "rss",
                        "https://www.reuters.com/",
                        """
                                {
                                  "feedUrl": "https://rssbridge.example.com/?action=display&bridge=ReutersBridge&format=Atom",
                                  "sourceName": "Reuters World"
                                }
                                """
                ),
                5
        );

        assertThat(result.partial()).isFalse();
        assertThat(result.items()).hasSize(1);
        assertThat(result.items().getFirst().source()).isEqualTo("Reuters World");
        assertThat(result.items().getFirst().title()).isEqualTo("RSS bridge emits Atom update");
        assertThat(result.items().getFirst().url()).isEqualTo("https://www.reuters.com/markets/example");
        assertThat(result.items().getFirst().publishedAt()).isEqualTo("2026-07-01T09:55:00Z");
    }

    @Test
    void fetchesV2BridgeProfileAndWritesBridgeDiagnostic() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>GitHub trending via RSSHub</title>
                      <link>https://github.com/openai/example</link>
                      <pubDate>Tue, 07 Jul 2026 03:00:00 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;
        BridgeFeedHotspotAdapter adapter = BridgeFeedHotspotAdapter.withBodyLoader((url, referer) -> {
            assertThat(url).isEqualTo("https://rsshub.example.com/github/trending/daily");
            assertThat(referer).isEqualTo("https://github.com/trending");
            return body;
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "github-trending",
                        "GitHub Trending",
                        "rss",
                        "https://github.com/trending",
                        """
                                {
                                  "profile": "bridge_feed",
                                  "schemaVersion": "hotspot-source-profile-v2",
                                  "bridge": {
                                    "bridgeKey": "rsshub-primary",
                                    "bridgeType": "rsshub",
                                    "baseUrl": "https://rsshub.example.com",
                                    "routeTemplate": "/github/trending/daily",
                                    "format": "rss",
                                    "routeWhitelist": ["/github/trending/daily"]
                                  }
                                }
                                """
                ),
                5
        );

        JsonNode diagnostic = JsonPayloads.parseJson(result.diagnosticJson());
        assertThat(result.partial()).isFalse();
        assertThat(result.items()).hasSize(1);
        assertThat(diagnostic.path("bridgeKey").asText()).isEqualTo("rsshub-primary");
        assertThat(diagnostic.path("bridgeType").asText()).isEqualTo("rsshub");
        assertThat(diagnostic.path("bridgeRoute").asText()).isEqualTo("/github/trending/daily");
        assertThat(diagnostic.path("bridgeInstanceUrl").asText()).isEqualTo("https://rsshub.example.com");
        assertThat(diagnostic.path("routeStatus").asText()).isEqualTo("allowed");
        assertThat(diagnostic.path("failoverUsed").asBoolean()).isFalse();
    }

    @Test
    void rejectsBridgeRouteOutsideWhitelistWithoutRequestingInstance() {
        AtomicBoolean called = new AtomicBoolean(false);
        BridgeFeedHotspotAdapter adapter = BridgeFeedHotspotAdapter.withBodyLoader((url, referer) -> {
            called.set(true);
            return "";
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "github-trending",
                        "GitHub Trending",
                        "rss",
                        "https://github.com/trending",
                        """
                                {
                                  "profile": "bridge_feed",
                                  "schemaVersion": "hotspot-source-profile-v2",
                                  "bridge": {
                                    "bridgeKey": "rsshub-primary",
                                    "bridgeType": "rsshub",
                                    "baseUrl": "https://rsshub.example.com",
                                    "routeTemplate": "/forbidden/route",
                                    "routeWhitelist": ["/github/trending/daily"]
                                  }
                                }
                                """
                ),
                5
        );

        JsonNode diagnostic = JsonPayloads.parseJson(result.diagnosticJson());
        assertThat(called).isFalse();
        assertThat(result.partial()).isTrue();
        assertThat(result.retryable()).isFalse();
        assertThat(result.blockedStage()).isEqualTo("bridge_route_forbidden");
        assertThat(result.errorCode()).isEqualTo("bridge.route_forbidden");
        assertThat(diagnostic.path("routeStatus").asText()).isEqualTo("forbidden");
        assertThat(diagnostic.path("bridgeRoute").asText()).isEqualTo("/forbidden/route");
    }
}
