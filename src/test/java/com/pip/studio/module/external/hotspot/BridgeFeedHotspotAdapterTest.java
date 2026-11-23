package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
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

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void retriesOnlyPlainPublicTimelineWithoutProviderCredentials(boolean unavailable) {
        var adapter = BridgeFeedHotspotAdapter.withRequestLoader(request -> {
            if (request.url().startsWith("https://rsshub.example/")) {
                if (unavailable) throw new HotspotFetchEvidenceException(null, null, 503);
                return new HotspotConfiguredRequest.Response("<rss version='2.0'><channel/></rss>", Map.of(), request.url());
            }
            assertThat(request.url()).isEqualTo("https://fxtwitter.com/example/feed.xml");
            assertThat(request.trustedPrivateNetworkOrigin()).isEmpty();
            assertThat(request.headers()).doesNotContainKey("X-Provider");
            assertThat(request.runtimeHeaders()).doesNotContainKey("If-None-Match");
            return new HotspotConfiguredRequest.Response("""
                    <rss version="2.0"><channel><item><title>Timeline post</title>
                    <link>https://x.com/example/status/123</link></item></channel></rss>
                    """, Map.of(), request.url());
        }, HotspotFeedParsingClient.localDefault());
        var channel = new HotspotFetchChannelDTO("example", "Example", "rss", "", """
                {"bridgeBaseUrl":"https://rsshub.example","bridgeType":"rsshub","route":"/twitter/user/example",
                 "headers":{"X-Provider":"private"},"fetchCheckpoint":{"parserRevision":"feed-parser-compat-v5","etag":"private"}}
                """, "", "https://rsshub.example:443");
        var result = adapter.fetch(channel, 5);
        assertThat(result.items()).extracting(HotspotFetchedItem::title).containsExactly("Timeline post");
        var diagnostic = JsonPayloads.parseJson(result.diagnosticJson());
        assertThat(diagnostic.path("failoverUsed").asBoolean()).isTrue();
        assertThat(diagnostic.path("usedEndpoint").asText()).isEqualTo("https://fxtwitter.com/example/feed.xml");
    }

    @ParameterizedTest
    @CsvSource({"/twitter/user/example,403", "/twitter/user/example/onlyMedia=true,503",
            "/twitter/list/123,503"})
    void doesNotRetryAccessDenialsOrChangeRouteSemantics(String route, int status) {
        var failure = new HotspotFetchEvidenceException(null, null, status);
        var adapter = BridgeFeedHotspotAdapter.withBodyLoader((url, referer) -> {
            assertThat(url).isEqualTo("https://rsshub.example" + route);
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
