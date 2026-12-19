package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;
import com.pip.studio.module.inspiration.service.subscription.InspirationSubscriptionSourceScopePolicy;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RssHubPublicFeedTest {
    @Test
    void listsDistinctPublicFeedsAndSkipsInvalidChoices() {
        var page = new HotspotConfiguredRequest.Response("""
                <html><head>
                <link rel="alternate" type="application/rss+xml" href="http://localhost/feed">
                <link rel="alternate" type="application/rss+xml" href="/articles">
                <link rel="alternate" type="application/atom+xml" href="podcast.xml">
                <link rel="alternate" type="application/rss+xml" href="/articles">
                </head></html>
                """, java.util.Map.of(), "https://example.org/blog/");
        assertThat(RssHubPublicFeed.discover(page))
                .containsExactly("https://example.org/articles", "https://example.org/blog/podcast.xml");
    }

    @Test
    void resolvesOneDeclaredFeedFromTheFinalPageAndReadsRealItems() {
        var requests = new ArrayList<String>();
        var adapter = FeedHotspotAdapter.withRequestLoader(request -> {
            requests.add(request.url());
            assertThat(request.trustedPrivateNetworkOrigin()).isEmpty();
            if (requests.size() == 1) {
                return new HotspotConfiguredRequest.Response("""
                        <!doctype html><head><link rel="alternate" type="application/atom+xml" href="updates.xml"></head>
                        """, java.util.Map.of(), "https://example.org/blog/");
            }
            return new HotspotConfiguredRequest.Response("""
                    <feed xmlns="http://www.w3.org/2005/Atom"><title>Example</title><id>urn:sample</id>
                    <updated>2025-05-01T00:00:00Z</updated>
                    <entry><title>New post</title><id>urn:post</id><link href="https://example.org/post"/>
                    <updated>2025-05-01T00:00:00Z</updated></entry></feed>
                    """, java.util.Map.of(), request.url());
        });
        String url = RssHubPublicFeed.subscriptionUrl("https://example.org");
        var props = new HotspotSubscriptionProviderProperties();
        props.setRsshubBaseUrl("http://rsshub:1200");
        var runtime = props.resolveRuntimeProviderConfig(
                HotspotSubscriptionProviderProperties.sourceConfig(url, "Test").toString());
        assertThat(runtime.trustedPrivateNetworkOrigin()).isEmpty();
        var result = adapter.fetch(new HotspotFetchChannelDTO("custom-rss-validation", "Test", "rss", "",
                runtime.configJson()), 10);
        assertThat(requests).containsExactly("https://example.org", "https://example.org/blog/updates.xml");
        assertThat(result.items()).hasSize(1);
        assertThat(result.diagnosticJson()).contains("https://example.org/blog/updates.xml");
    }

    @Test
    void treatsEmbeddedCredentialsAndInternalDestinationsAsUntrusted() {
        for (String input : List.of("http://127.0.0.1", "http://localhost/", "http://[::1]/",
                "https://user:pass@www.example.com", "https://site.example:9999", "file:///etc",
                "rsshub://rss/http%3A%2F%2F127.0.0.1", "rsshub://rsshub/transform/html/http%3A%2F%2Flocalhost/item=a")) {
            assertThatThrownBy(() -> HotspotSubscriptionProviderProperties.sourceConfig(
                    RssHubPublicFeed.subscriptionUrl(input), "")).isInstanceOf(BusinessException.class);
        }
        String signed = RssHubPublicFeed.subscriptionUrl("https://example.org/feed?token=private&tag=a%2Bb");
        assertThat(new InspirationSubscriptionSourceScopePolicy().requiresWorkspaceScope(signed)).isTrue();
        assertThat(RssHubPublicFeed.target(signed.substring("rsshub:/".length())))
                .isEqualTo("https://example.org/feed?token=private&tag=a%2Bb");
    }
}
