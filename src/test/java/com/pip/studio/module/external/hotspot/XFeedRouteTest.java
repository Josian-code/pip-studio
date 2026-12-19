package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class XFeedRouteTest {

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
        var adapter = FeedHotspotAdapter.withRequestLoader(request -> {
            calls.add(request.url());
            if (request.url().equals(fx)) {
                assertThat(request.trustedPrivateNetworkOrigin()).isEmpty();
                throw new HotspotFetchEvidenceException(null, null, 500);
            }
            assertThat(request.trustedPrivateNetworkOrigin()).isEqualTo("http://127.0.0.1:1200");
            String body = POST.replace("</channel>", "<item><title>Two</title><link>https://x.com/example/status/456</link></item></channel>");
            return new HotspotConfiguredRequest.Response(body, Map.of(), request.url());
        });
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
        if (url.startsWith("https://other.example")) {
            assertThatThrownBy(() -> properties.resolveRuntimeProviderConfig(config.toString()))
                    .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
            return;
        }
        var runtime = properties.resolveRuntimeProviderConfig(config.toString());
        assertThat(JsonPayloads.parseJson(runtime.configJson()).path("feedUrl").asText()).isEqualTo(url);
        assertThat(runtime.trustedPrivateNetworkOrigin()).isEmpty();
    }

    @Test
    void propagatesRssHubFailureWithoutRetryingFxAgain() {
        var calls = new java.util.ArrayList<String>();
        var failed = new HotspotFetchEvidenceException(null, null, 503);
        var adapter = FeedHotspotAdapter.withBodyLoader((url, referer) -> {
            calls.add(url);
            if (calls.size() == 1) throw new HotspotFetchEvidenceException(null, null, 404);
            throw failed;
        });
        var channel = new HotspotFetchChannelDTO("example", "Example", "rss", "", """
                {"feedUrl":"https://rsshub.example/twitter/user/example","providerType":"rsshub","route":"/twitter/user/example"}
                """, "", "https://rsshub.example:443");
        assertThatThrownBy(() -> adapter.fetch(channel, 5)).isSameAs(failed);
        assertThat(calls).containsExactly("https://fxtwitter.com/example/feed.xml", "https://rsshub.example/twitter/user/example");
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 404, 429, 500, 503, 0})
    void triesFxFirstAndFallsBackOnceWithIsolatedHeaders(int status) {
        var calls = new java.util.ArrayList<String>();
        var adapter = FeedHotspotAdapter.withRequestLoader(request -> {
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
        });
        var channel = new HotspotFetchChannelDTO("example", "Example", "rss", "", """
                {"feedUrl":"https://rsshub.example/twitter/user/example","providerType":"rsshub","route":"/twitter/user/example",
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
        var adapter = FeedHotspotAdapter.withRequestLoader(request -> {
            assertThat(request.url()).isEqualTo("https://fxtwitter.com/example/feed.xml");
            assertThat(request.runtimeHeaders()).containsEntry("If-None-Match", "fx");
            return new HotspotConfiguredRequest.Response(status == 304 ? new byte[0] : POST.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    status, Map.of(), request.url(), 1, List.of());
        });
        var channel = new HotspotFetchChannelDTO("example", "Example", "rss", "", """
                {"feedUrl":"https://rsshub.example/twitter/user/example","providerType":"rsshub","route":"/twitter/user/example",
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
        var adapter = FeedHotspotAdapter.withBodyLoader((url, referer) -> {
            assertThat(url).isEqualTo(status == 403 ? "https://fxtwitter.com/example/feed.xml" : "https://rsshub.example" + route);
            throw failure;
        });
        var config = JsonPayloads.objectNode().put("route", route).put("providerType", "rsshub")
                .put("feedUrl", "https://rsshub.example" + route);
        var channel = new HotspotFetchChannelDTO("example", "Example", "rss", "", config.toString(), "", "https://rsshub.example:443");
        assertThatThrownBy(() -> adapter.fetch(channel, 5)).isSameAs(failure);
    }
}
