package com.pip.studio.module.external.hotspot;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotWebSubDiscoveryTest {

    @Test
    void discoversMultipleHubsAndSelfFromHttpAndXmlLinks() {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <feed xmlns="http://www.w3.org/2005/Atom">
                  <link rel="self" href="/feed.xml"/>
                  <link rel="hub" href="https://hub-two.example.com/subscribe"/>
                  <entry><title>Example</title></entry>
                </feed>
                """;
        HotspotConfiguredRequest.Response response = new HotspotConfiguredRequest.Response(
                xml.getBytes(StandardCharsets.UTF_8),
                200,
                Map.of(
                        "Content-Type", List.of("application/atom+xml"),
                        "Link", List.of(
                                "<https://hub-one.example.com/>; rel=\"hub\", "
                                        + "<https://feeds.example.com/canonical.xml>; rel=\"self\""
                        )
                ),
                "https://feeds.example.com/current.xml",
                10L
        );

        HotspotWebSubDiscovery.Discovery discovery = HotspotWebSubDiscovery.discover(
                response,
                "https://feeds.example.com/current.xml"
        );

        assertThat(discovery.available()).isTrue();
        assertThat(discovery.hubUrls()).containsExactly(
                "https://hub-one.example.com/",
                "https://hub-two.example.com/subscribe"
        );
        assertThat(discovery.topicUrl()).isEqualTo("https://feeds.example.com/canonical.xml");
        assertThat(discovery.discoveryComplete()).isTrue();
        assertThat(discovery.topicSource()).isEqualTo("self_link");
    }

    @Test
    void keepsHeaderDiscoveryOnNotModifiedResponseWithoutClaimingBodyInspection() {
        HotspotConfiguredRequest.Response response = new HotspotConfiguredRequest.Response(
                new byte[0],
                304,
                Map.of("Link", List.of(
                        "<https://hub.example.com/>; rel=hub, </feed>; rel=self"
                )),
                "https://source.example.com/original",
                3L
        );

        HotspotWebSubDiscovery.Discovery discovery = HotspotWebSubDiscovery.discover(
                response,
                "https://source.example.com/original"
        );

        assertThat(discovery.hubUrls()).containsExactly("https://hub.example.com/");
        assertThat(discovery.topicUrl()).isEqualTo("https://source.example.com/feed");
        assertThat(discovery.discoveryComplete()).isFalse();
    }

    @Test
    void ignoresNonHttpHubLinksAndFallsBackToEffectiveFeedTopic() {
        HotspotConfiguredRequest.Response response = new HotspotConfiguredRequest.Response(
                """
                        <rss version="2.0" xmlns:atom="http://www.w3.org/2005/Atom">
                          <channel>
                            <atom:link rel="hub" href="javascript:alert(1)"/>
                          </channel>
                        </rss>
                        """,
                Map.of("Content-Type", List.of("application/rss+xml")),
                "https://source.example.com/feed"
        );

        HotspotWebSubDiscovery.Discovery discovery = HotspotWebSubDiscovery.discover(
                response,
                "https://source.example.com/feed"
        );

        assertThat(discovery.available()).isFalse();
        assertThat(discovery.hubUrls()).isEmpty();
        assertThat(discovery.topicUrl()).isEqualTo("https://source.example.com/feed");
    }
}
