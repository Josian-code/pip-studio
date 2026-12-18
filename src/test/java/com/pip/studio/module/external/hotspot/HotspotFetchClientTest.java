package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HotspotFetchClientTest {

    @Test
    void parsesNestedYouTubeMediaThumbnailAsCover() {
        List<HotspotFetchedItem> items = HotspotFeedParser.parse("""
                <?xml version="1.0" encoding="UTF-8"?>
                <feed xmlns="http://www.w3.org/2005/Atom"
                      xmlns:yt="http://www.youtube.com/xml/schemas/2015"
                      xmlns:media="http://search.yahoo.com/mrss/">
                  <title>Apple</title>
                  <entry>
                    <id>yt:video:P5GxUjU4uBI</id>
                    <yt:videoId>P5GxUjU4uBI</yt:videoId>
                    <title>Apple video</title>
                    <link rel="alternate" href="https://www.youtube.com/shorts/P5GxUjU4uBI"/>
                    <published>2026-07-28T16:00:55Z</published>
                    <media:group>
                      <media:content url="https://www.youtube.com/v/P5GxUjU4uBI?version=3"
                                     type="application/x-shockwave-flash" width="640" height="390"/>
                      <media:thumbnail url="https://i.ytimg.com/vi/P5GxUjU4uBI/hqdefault.jpg"
                                       width="480" height="360"/>
                    </media:group>
                  </entry>
                </feed>
                """, "Apple", 5);

        assertThat(items).singleElement().satisfies(item -> {
            assertThat(item.imageUrl()).isEqualTo("https://i.ytimg.com/vi/P5GxUjU4uBI/hqdefault.jpg");
            assertThat(item.media())
                    .extracting(media -> media.sourceUrl())
                    .contains("https://i.ytimg.com/vi/P5GxUjU4uBI/hqdefault.jpg");
        });
    }

    @Test
    void recordsRedirectChainAndOnlyPromotesPermanentFeedRedirects() throws Exception {
        HttpServer server = createLoopbackServer();
        server.createContext("/permanent", exchange -> {
            exchange.getResponseHeaders().add("Location", "/feed.xml");
            exchange.sendResponseHeaders(301, -1);
            exchange.close();
        });
        server.createContext("/temporary", exchange -> {
            exchange.getResponseHeaders().add("Location", "/feed.xml?expires=123");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/feed.xml", exchange -> {
            byte[] body = """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <rss version="2.0">
                      <channel>
                        <item>
                          <title>Redirect-aware feed</title>
                          <link>https://example.com/item</link>
                          <guid>redirect-aware-feed</guid>
                        </item>
                      </channel>
                    </rss>
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/rss+xml; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        HotspotFetchClient service = new HotspotFetchClient(true);
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            HotspotFetchResult permanent = service.fetchFeed(new HotspotFetchChannelDTO(
                    "permanent-feed",
                    "Permanent Feed",
                    "rss",
                    baseUrl,
                    "{\"feedUrl\":\"" + baseUrl + "/permanent\"}"
            ), 5);
            HotspotFetchResult temporary = service.fetchFeed(new HotspotFetchChannelDTO(
                    "temporary-feed",
                    "Temporary Feed",
                    "rss",
                    baseUrl,
                    "{\"feedUrl\":\"" + baseUrl + "/temporary\"}"
            ), 5);

            assertThat(permanent.diagnosticJson())
                    .contains("\"statusCode\":301")
                    .contains("\"resolvedFeedUrl\":\"" + baseUrl + "/permanent\"");
            assertThat(temporary.diagnosticJson())
                    .contains("\"statusCode\":302")
                    .contains("\"resolvedFeedUrl\":\"" + baseUrl + "/temporary\"");
        } finally {
            service.closeHttpRuntime();
            server.stop(0);
        }
    }

    @Test
    void cancelsWholeRequestAtConfiguredHardDeadline() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/slow.xml", exchange -> {
            try {
                Thread.sleep(2000L);
                byte[] body = """
                        <rss version="2.0">
                          <channel>
                            <item><title>Too slow</title></item>
                          </channel>
                        </rss>
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            } catch (Exception ignored) {
                // 客户端达到硬截止后会主动取消连接。
            } finally {
                exchange.close();
            }
        });
        server.start();
        com.pip.studio.module.external.hotspot.config.HotspotFetchProperties properties =
                new com.pip.studio.module.external.hotspot.config.HotspotFetchProperties();
        properties.setRequestTimeoutMillis(150);
        properties.setResponseTimeoutMillis(5000);
        HotspotFetchClient service = new HotspotFetchClient(properties, true);
        long startedNanos = System.nanoTime();
        try {
            String feedUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/slow.xml";
            HotspotFetchChannelDTO channel = new HotspotFetchChannelDTO(
                    "slow-feed",
                    "Slow Feed",
                    "rss",
                    feedUrl,
                    "{\"feedUrl\":\"" + feedUrl + "\"}"
            );

            assertThatThrownBy(() -> service.fetchFeed(channel, 5))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("总超时");
            assertThat((System.nanoTime() - startedNanos) / 1_000_000L)
                    .isLessThan(1000L);
        } finally {
            service.closeHttpRuntime();
            server.stop(0);
        }
    }

    @Test
    void trustedProviderUsesIndependentLongTimeoutWithoutRelaxingOrdinaryRequests() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/trusted.xml", exchange -> delayedFeed(exchange, 300L, "Trusted slow feed"));
        server.createContext("/ordinary.xml", exchange -> delayedFeed(exchange, 300L, "Ordinary slow feed"));
        server.start();
        com.pip.studio.module.external.hotspot.config.HotspotFetchProperties properties =
                new com.pip.studio.module.external.hotspot.config.HotspotFetchProperties();
        properties.setResponseTimeoutMillis(100);
        properties.setRequestTimeoutMillis(150);
        HotspotFetchClient service = new HotspotFetchClient(properties, true);
        try {
            String origin = "http://127.0.0.1:" + server.getAddress().getPort();
            HotspotFetchResult trusted = service.fetchFeed(new HotspotFetchChannelDTO(
                    "trusted-slow-feed",
                    "Trusted Slow Feed",
                    "rss",
                    origin,
                    "{\"feedUrl\":\"" + origin + "/trusted.xml\"}",
                    "",
                    origin,
                    800,
                    1000
            ), 5);

            assertThat(trusted.items()).singleElement()
                    .satisfies(item -> assertThat(item.title()).isEqualTo("Trusted slow feed"));
            assertThatThrownBy(() -> service.fetchFeed(new HotspotFetchChannelDTO(
                    "ordinary-slow-feed",
                    "Ordinary Slow Feed",
                    "rss",
                    origin,
                    "{\"feedUrl\":\"" + origin + "/ordinary.xml\"}"
            ), 5))
                    .isInstanceOf(BusinessException.class);
        } finally {
            service.closeHttpRuntime();
            server.stop(0);
        }
    }

    @Test
    void preservesHttpStatusWhenFailureResponseHasNoBody() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/missing.xml", exchange -> {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.start();
        HotspotFetchClient service = new HotspotFetchClient(true);
        try {
            String feedUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/missing.xml";
            HotspotFetchChannelDTO channel = new HotspotFetchChannelDTO(
                    "missing-feed",
                    "Missing Feed",
                    "rss",
                    feedUrl,
                    "{\"feedUrl\":\"" + feedUrl + "\",\"sourceName\":\"Missing Feed\"}"
            );

            assertThatThrownBy(() -> service.fetchFeed(channel, 5))
                    .isInstanceOfSatisfying(
                            HotspotFetchEvidenceException.class,
                            error -> {
                                assertThat(error.statusCode()).isEqualTo(404);
                                assertThat(error.codeInt()).isEqualTo(Code.HOTSPOT_SOURCE_REQUEST_FAILED.getCode());
                                assertThat(error.evidencePayload().available()).isFalse();
                            }
                    );
        } finally {
            service.closeHttpRuntime();
            server.stop(0);
        }
    }

    private void delayedFeed(
            com.sun.net.httpserver.HttpExchange exchange,
            long delayMillis,
            String title
    ) {
        try {
            Thread.sleep(delayMillis);
            byte[] body = ("""
                    <rss version="2.0">
                      <channel>
                        <item>
                          <title>%s</title>
                          <link>https://example.com/%s</link>
                          <guid>%s</guid>
                        </item>
                      </channel>
                    </rss>
                    """).formatted(
                    title,
                    title.toLowerCase().replace(' ', '-'),
                    title.toLowerCase().replace(' ', '-')
            ).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/rss+xml; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        } catch (Exception ignored) {
            // 普通请求会在短超时到达后主动断开。
        } finally {
            exchange.close();
        }
    }

    @Test
    void parsesAtomFeedEntries() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <feed xmlns="http://www.w3.org/2005/Atom" xmlns:thr="http://purl.org/syndication/thread/1.0">
                  <entry>
                    <author><name>The Verge Staff</name></author>
                    <title type="html"><![CDATA[Meta adds AI limits to smart glasses]]></title>
                    <link rel="alternate" type="text/html" href="https://www.theverge.com/gadgets/meta-ai-glasses" />
                    <id>https://www.theverge.com/?p=1</id>
                    <updated>2026-07-01T03:05:26-04:00</updated>
                    <published>2026-06-30T20:51:03-04:00</published>
                    <summary type="html"><![CDATA[Would you pay for access to AI hardware?]]></summary>
                    <content type="html"><![CDATA[
                      <figure><img src="https://cdn.example.com/meta.jpg" /></figure>
                      <p>Would you pay for access to AI hardware?</p>
                    ]]></content>
                    <thr:total>42</thr:total>
                  </entry>
                </feed>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "The Verge", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().title()).isEqualTo("Meta adds AI limits to smart glasses");
        assertThat(result.getFirst().source()).isEqualTo("The Verge");
        assertThat(result.getFirst().url()).isEqualTo("https://www.theverge.com/gadgets/meta-ai-glasses");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://cdn.example.com/meta.jpg");
        assertThat(result.getFirst().description()).isEqualTo("Would you pay for access to AI hardware?");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T00:51:03Z");
        assertThat(result.getFirst().author()).isEqualTo("The Verge Staff");
        assertThat(result.getFirst().rawHeatText()).isEqualTo("42 comments");
        assertThat(result.getFirst().metricJson()).contains("\"comments\":42");
        assertThat(result.getFirst().rawPayloadDigest()).hasSize(24);
    }

    @Test
    void removesInvalidXml10ControlCharactersBeforeParsingFeed() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <title>Invalid control character feed</title>
                    <item>
                      <title>Control character is healed</title>
                      <link>https://example.com/posts/control-character</link>
                      <description>before%safter</description>
                    </item>
                  </channel>
                </rss>
                """.formatted("\u001D");

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(
                body.getBytes(StandardCharsets.UTF_8),
                "application/xml; charset=UTF-8",
                "Invalid XML Feed",
                "https://example.com/",
                "https://example.com/feed.xml",
                10
        );

        assertThat(result).singleElement().satisfies(item -> {
            assertThat(item.title()).isEqualTo("Control character is healed");
            assertThat(item.description()).contains("before").contains("after");
        });
    }

    @Test
    void parsesAtomContentOnlyFeedWithBoundedSummary() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <feed xmlns="http://www.w3.org/2005/Atom">
                  <entry>
                    <title>Secure internal communication between services</title>
                    <link href="https://vercel.com/changelog/secure-internal-communication-between-services"/>
                    <updated>2026-07-01T19:00:00.000Z</updated>
                    <content type="xhtml">
                      <div xmlns="http://www.w3.org/1999/xhtml">
                        <p>Service Bindings make it easy for one Vercel service to securely call another within the same deployment.</p>
                        <p>When a service declares a binding for another service, Vercel automatically injects the configured environment variable. That means user code can fetch that URL normally, while Vercel handles the internal rewrite, routing, authentication, and TLS behind the scenes.</p>
                        <p>This enables multi-service applications on Vercel, like a Next.js frontend calling a FastAPI backend, while preserving service isolation and keeping routing configuration simple.</p>
                      </div>
                    </content>
                  </entry>
                </feed>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "Vercel News", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().description()).startsWith("Service Bindings make it easy");
        assertThat(result.getFirst().description()).hasSizeLessThanOrEqualTo(240);
    }

    @Test
    void parsesRssFeedWithBareAmpersandInTitle() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0" xmlns:dc="http://purl.org/dc/elements/1.1/">
                  <channel>
                    <item>
                      <title>Apple Workshop on Privacy-Preserving Machine Learning & AI 2026</title>
                      <link>https://machinelearning.apple.com/updates/privacy-preserving-machine-learning-ai-2026</link>
                      <dc:creator>Apple Machine Learning Research</dc:creator>
                      <description>Workshop updates from Apple Machine Learning Research.</description>
                      <pubDate>Tue, 23 Jun 2026 00:00:00 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "Apple ML", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().title()).isEqualTo("Apple Workshop on Privacy-Preserving Machine Learning & AI 2026");
        assertThat(result.getFirst().url()).isEqualTo("https://machinelearning.apple.com/updates/privacy-preserving-machine-learning-ai-2026");
        assertThat(result.getFirst().author()).isEqualTo("Apple Machine Learning Research");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-06-23T00:00:00Z");
    }

    @Test
    void parsesRssExtensionMetricsAndRawPayloadDigestForTrendEvidence() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0"
                     xmlns:slash="http://purl.org/rss/1.0/modules/slash/"
                     xmlns:media="http://search.yahoo.com/mrss/">
                  <channel>
                    <item>
                      <title>AI creator platforms add trend evidence panels</title>
                      <link>https://example.com/ai-trend-evidence</link>
                      <description>Trend evidence now includes source metrics.</description>
                      <slash:comments>128</slash:comments>
                      <media:statistics views="42000" favorites="320" />
                      <media:community>
                        <media:starRating average="4.5" count="18" />
                      </media:community>
                      <pubDate>Wed, 01 Jul 2026 10:00:00 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "Metrics Feed", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().rawHeatText()).isEqualTo("128 comments");
        assertThat(result.getFirst().metricJson()).contains("\"comments\":128");
        assertThat(result.getFirst().metricJson()).contains("\"views\":42000");
        assertThat(result.getFirst().metricJson()).contains("\"favorites\":320");
        assertThat(result.getFirst().metricJson()).contains("\"ratingAverage\":4.5");
        assertThat(result.getFirst().metricJson()).contains("\"ratingCount\":18");
        assertThat(result.getFirst().rawPayloadDigest()).hasSize(24);
    }

    @Test
    void parsesRssMediaThumbnailAndLoosePublishedDate() {
        String body = """
                \uFEFF<?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/">
                  <channel>
                    <title>UPI Top News</title>
                    <item>
                      <title>Global health agencies expand clean energy push</title>
                      <link>https://example.com/global-health-energy</link>
                      <description><![CDATA[Clean energy access becomes a public health priority.]]></description>
                      <media:thumbnail url="https://cdn.example.com/health-energy-thumb.jpg" />
                      <media:content url="https://cdn.example.com/health-energy.jpg" type="image/jpeg" />
                      <pubDate>Wed, 1 Jul 2026 8:12:25 -0400</pubDate>
                    </item>
                    <item>
                      <title>WHO publishes emergency health guidance</title>
                      <link>https://example.com/who-guidance</link>
                      <description>Health emergency guidance update.</description>
                      <pubDate>Wed, 24 Jun 2026 11:57:55 Z</pubDate>
                    </item>
                  </channel>
                </rss>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "UPI Top News", 10);

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://cdn.example.com/health-energy-thumb.jpg");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T12:12:25Z");
        assertThat(result.get(1).publishedAt()).isEqualTo("2026-06-24T11:57:55Z");
    }

    @Test
    void parsesRssMediaImageWithoutUsingVideoContentAsCover() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/">
                  <channel>
                    <item>
                      <title>Creator teams test short video commerce</title>
                      <link>https://example.com/creator-video-commerce</link>
                      <description>Video commerce teams compare production workflows.</description>
                      <media:content medium="video" type="video/mp4" url="https://cdn.example.com/video/story.mp4" />
                      <media:thumbnail url="https://cdn.example.com/thumbs/story.jpg" />
                      <pubDate>Wed, 1 Jul 2026 10:12:25 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "Media Feed", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://cdn.example.com/thumbs/story.jpg");
    }

    @Test
    void skipsRelativeDescriptionImageWhenUnconfiguredFeedHasAbsoluteMediaFallback() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/">
                  <channel>
                    <item>
                      <title>Retail teams update creator workflow playbooks</title>
                      <link>https://example.com/creator-workflow-playbooks</link>
                      <description><![CDATA[
                        <p>Creator workflow playbooks now include fresher trend monitoring.</p>
                        <img src="/relative/cover.jpg" />
                      ]]></description>
                      <media:thumbnail url="https://cdn.example.com/thumbs/creator-workflow.jpg" />
                      <pubDate>Wed, 1 Jul 2026 10:12:25 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "Retail Feed", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://cdn.example.com/thumbs/creator-workflow.jpg");
    }

    @Test
    void stripsInvisibleFormatCharactersFromFeedText() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>Why intent prediction needs more than an LLM\u200c\u2060</title>
                      <link>https://stackoverflow.blog/2026/06/30/why-intent-prediction-needs-more-than-an-llm/</link>
                      <description><![CDATA[<p>Forecasting\u200d human behavior needs clean signals.</p>]]></description>
                      <pubDate>Tue, 30 Jun 2026 07:40:00 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "Stack Overflow Blog", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().title()).isEqualTo("Why intent prediction needs more than an LLM");
        assertThat(result.getFirst().description()).isEqualTo("Forecasting human behavior needs clean signals.");
    }

    @Test
    void parsesRssDescriptionWithBoundedSummary() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>Retail operators rethink creator commerce workflows</title>
                      <link>https://example.com/creator-commerce-workflows</link>
                      <description><![CDATA[
                        <p>Retail operators are rethinking creator commerce workflows as marketplaces push richer storefront, short video, affiliate, and live shopping formats.</p>
                        <p>The shift gives brands more places to test product narratives, but it also means teams need fresher signals, faster creative iteration, and clearer attribution between content, traffic, conversion, and retention.</p>
                        <p>Several operators said the practical bottleneck is no longer idea generation alone, but deciding which platform signal deserves production time this week.</p>
                      ]]></description>
                      <pubDate>Wed, 01 Jul 2026 10:00:00 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "Retail Feed", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().description()).startsWith("Retail operators are rethinking creator commerce workflows");
        assertThat(result.getFirst().description()).hasSizeLessThanOrEqualTo(240);
    }

    @Test
    void parsesBingNewsOriginalUrlAndImageNode() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0" xmlns:News="https://www.bing.com/news/search?q=AI">
                  <channel>
                    <item>
                      <title>UN Report Sees Enormous Potential Benefits And Big Risks From AI</title>
                      <link>http://www.bing.com/news/apiclick.aspx?ref=FexRss&amp;url=https%3a%2f%2fwww.ndtv.com%2fartificial-intelligence%2fun-report-sees-enormous-potential-benefits-and-big-risks-from-ai-11712041&amp;c=1602529518099308743</link>
                      <description>AI adoption has accelerated broadly across countries and sectors.</description>
                      <pubDate>Wed, 01 Jul 2026 02:43:00 GMT</pubDate>
                      <News:Source>NDTV</News:Source>
                      <News:Image>http://www.bing.com/th?id=ONUT.UXnt9ah608B_cB43emSZ1w&amp;pid=News</News:Image>
                    </item>
                  </channel>
                </rss>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "Bing News", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().url()).isEqualTo("https://www.ndtv.com/artificial-intelligence/un-report-sees-enormous-potential-benefits-and-big-risks-from-ai-11712041");
        assertThat(result.getFirst().imageUrl()).isEqualTo("http://www.bing.com/th?id=ONUT.UXnt9ah608B_cB43emSZ1w&pid=News");
        assertThat(result.getFirst().description()).isEqualTo("NDTV");
    }

    @Test
    void parsesRssImageEnclosureWhenDescriptionHasNoImage() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <title>InsideEVs - News</title>
                    <item>
                      <title>Tesla battery supply story develops</title>
                      <description><![CDATA[Battery supply and factory logistics are in focus.]]></description>
                      <pubDate>Tue, 30 Jun 2026 19:37:01 +0000</pubDate>
                      <link>https://insideevs.com/news/battery-supply/</link>
                      <enclosure type="image/jpeg" length="18857" url="https://cdn.example.com/tesla-battery.jpg"/>
                    </item>
                  </channel>
                </rss>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "InsideEVs", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://cdn.example.com/tesla-battery.jpg");
        assertThat(result.getFirst().description()).isEqualTo("Battery supply and factory logistics are in focus.");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-06-30T19:37:01Z");
    }

    @Test
    void parsesRdfDublinCoreDateWhenPubDateIsMissing() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rdf:RDF
                    xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
                    xmlns:dc="http://purl.org/dc/elements/1.1/">
                  <item rdf:about="https://example.com/world/climate-transition">
                    <title>Climate transition funds expand in Europe</title>
                    <link>https://example.com/world/climate-transition</link>
                    <description>Policy and finance coverage from an RDF feed.</description>
                    <dc:date>2026-07-01T13:45:00+02:00</dc:date>
                  </item>
                </rdf:RDF>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "RDF Feed", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T11:45:00Z");
    }

    @Test
    void parsesRssDateWithUnitedStatesTimezoneAbbreviation() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>Scientists discover a different way to fight viruses</title>
                      <link>https://www.sciencedaily.com/releases/2026/06/260630020534.htm</link>
                      <description>ScienceDaily summary.</description>
                      <pubDate>Tue, 30 Jun 2026 16:18:00 EDT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "ScienceDaily", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-06-30T20:18:00Z");
    }

    @Test
    void parsesRdfDateOnlyDublinCoreDate() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rdf:RDF
                    xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
                    xmlns:dc="http://purl.org/dc/elements/1.1/">
                  <item rdf:about="https://www.nature.com/articles/s41586-026-10720-3">
                    <title>Backreaction of stimulated Hawking radiation in an optical analogue</title>
                    <link>https://www.nature.com/articles/s41586-026-10720-3</link>
                    <dc:date>2026-07-01</dc:date>
                  </item>
                </rdf:RDF>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "Nature", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T00:00:00Z");
    }

    @Test
    void usesCleanedRssContentEncodedAsSummaryWhenDescriptionIsMissing() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rdf:RDF
                    xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
                    xmlns:content="http://purl.org/rss/1.0/modules/content/"
                    xmlns:dc="http://purl.org/dc/elements/1.1/">
                  <item rdf:about="https://www.nature.com/articles/s41586-026-10574-9">
                    <title>Towards the construction of a virtual yeast</title>
                    <link>https://www.nature.com/articles/s41586-026-10574-9</link>
                    <content:encoded><![CDATA[
                      <p>Nature, Published online: 01 July 2026; <a href="https://www.nature.com/articles/s41586-026-10574-9">doi:10.1038/s41586-026-10574-9</a></p>
                      A virtual yeast, an artificial intelligence-driven agent for modelling eukaryotic cellular behaviours, is described.
                    ]]></content:encoded>
                    <dc:date>2026-07-01</dc:date>
                  </item>
                </rdf:RDF>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "Nature", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().description())
                .isEqualTo("A virtual yeast, an artificial intelligence-driven agent for modelling eukaryotic cellular behaviours, is described.");
    }

    @Test
    void fallsBackToTitleWhenFeedItemOmitsSummary() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>Node.js 26.4.0 Current</title>
                      <link>https://nodejs.org/en/blog/release/v26.4.0</link>
                      <pubDate>Wed, 24 Jun 2026 23:39:07 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "Node.js Blog", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().description()).isEqualTo("Node.js 26.4.0 Current");
    }

    @Test
    void fallsBackToTitleWhenAtomEntryOmitsSummary() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <feed xmlns="http://www.w3.org/2005/Atom">
                  <entry>
                    <title>Hugging Face and Cerebras bring Gemma 4 to real-time voice AI</title>
                    <link rel="alternate" href="https://huggingface.co/blog/cerebras-gemma4-voice-ai" />
                    <published>2026-07-01T00:00:00Z</published>
                  </entry>
                </feed>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "Hugging Face Blog", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().description()).isEqualTo("Hugging Face and Cerebras bring Gemma 4 to real-time voice AI");
    }

    @Test
    void usesRssGuidPermalinkWhenLinkIsMissing() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>Open source project releases a major update</title>
                      <guid isPermaLink="true">https://example.com/releases/open-source-major-update</guid>
                      <description>Release notes from a feed that omits link.</description>
                      <pubDate>Wed, 01 Jul 2026 09:00:00 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "Release Feed", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().url()).isEqualTo("https://example.com/releases/open-source-major-update");
    }

    @Test
    void normalizesNestedAbsoluteImageUrlsFromDiscuzFeeds() {
        String body = """
                <?xml version="1.0" encoding="GBK"?>
                <rss version="2.0">
                  <channel>
                    <title>Discuz Hot</title>
                    <item>
                      <title>Excel 批量替换工具 V1.0</title>
                      <link>https://www.52pojie.cn/forum.php?mod=viewthread&amp;tid=2114586</link>
                      <description><![CDATA[工具发布帖。]]></description>
                      <enclosure url="https://www.52pojie.cn/https://attach.52pojie.cn/forum/202606/27/113356o2pnyik4qt2dvtns.png" length="152195" type="image/jpeg" />
                      <pubDate>Sat, 27 Jun 2026 03:46:12 +0000</pubDate>
                    </item>
                  </channel>
                </rss>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "吾爱破解", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://attach.52pojie.cn/forum/202606/27/113356o2pnyik4qt2dvtns.png");
    }

    @Test
    void parsesVerticalRssDescriptionImageAndMediaContentShapes() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/">
                  <channel>
                    <title>Vertical Feeds</title>
                    <item>
                      <title>Financial aid administrators adapt to loan changes</title>
                      <link>https://www.insidehighered.com/news/example</link>
                      <description>
                        &lt;span&gt;Financial aid administrators adapt to loan changes&lt;/span&gt;
                        &lt;img loading="lazy" src="https://www.insidehighered.com/sites/default/files/2026-06/loan.jpg" width="1300" height="734"&gt;
                        &lt;p&gt;Loan limits are expected to reshape higher education.&lt;/p&gt;
                      </description>
                      <pubDate>Wed, 01 Jul 2026 07:00:00 +0000</pubDate>
                    </item>
                    <item>
                      <title>American Airlines adds three Chicago routes</title>
                      <link>https://thepointsguy.com/news/american-airlines-new-routes/</link>
                      <description><![CDATA[American Airlines is expanding from Chicago O'Hare.]]></description>
                      <pubDate>2026-07-01T15:15:30.000Z</pubDate>
                      <media:content medium="image" type="image/jpeg" url="https://runway-media-production.global.ssl.fastly.net/us/originals/2025/07/aircraft.jpg" />
                    </item>
                  </channel>
                </rss>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "Vertical Feeds", 10);

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://www.insidehighered.com/sites/default/files/2026-06/loan.jpg");
        assertThat(result.getFirst().description()).contains("Loan limits are expected to reshape higher education.");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T07:00:00Z");
        assertThat(result.get(1).imageUrl()).isEqualTo("https://runway-media-production.global.ssl.fastly.net/us/originals/2025/07/aircraft.jpg");
        assertThat(result.get(1).publishedAt()).isEqualTo("2026-07-01T15:15:30Z");
    }

    @Test
    void parsesFeedWithLeadingWhitespaceAndContentEncodedImage() {
        String body = """
                 <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/">
                  <channel>
                    <title>Architecture Feed</title>
                    <item>
                      <title><![CDATA[Fantastic showroom opens in Stockholm]]></title>
                      <link>https://www.archdaily.com/example/showroom</link>
                      <description><![CDATA[<p>A showroom renovation puts materiality in focus.</p>]]></description>
                      <content:encoded><![CDATA[
                        <figure>
                          <img src="https://images.example.com/showroom.jpg?1782808677" alt="Showroom" />
                        </figure>
                      ]]></content:encoded>
                      <enclosure url="https://images.example.com/showroom-fallback.jpg?1782808677" />
                      <pubDate>Wed, 01 Jul 2026 10:00:00 +0000</pubDate>
                    </item>
                  </channel>
                </rss>
                """;

        List<HotspotFetchedItem> result = HotspotFeedParser.parse(body, "Architecture Feed", 10);

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().title()).isEqualTo("Fantastic showroom opens in Stockholm");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://images.example.com/showroom.jpg?1782808677");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T10:00:00Z");
    }

    @Test
    void fetchesConfiguredRssSourceFromChannelConfig() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <title>Example Tech</title>
                    <item>
                      <title>Config driven source expansion ships</title>
                      <link>https://example.com/config-source</link>
                      <description><![CDATA[Generic RSS sources should be collected without hardcoded switch cases.]]></description>
                      <pubDate>Wed, 01 Jul 2026 08:15:00 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://example.com/feed.xml");
            assertThat(referer).isEqualTo("https://example.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "example-tech-rss",
                        "Example Tech",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed.xml\",\"referer\":\"https://example.com/\",\"queryMatched\":true}"
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().source()).isEqualTo("Example Tech");
        assertThat(result.getFirst().title()).isEqualTo("Config driven source expansion ships");
        assertThat(result.getFirst().url()).isEqualTo("https://example.com/config-source");
        assertThat(result.getFirst().description()).isEqualTo("Generic RSS sources should be collected without hardcoded switch cases.");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T08:15:00Z");
    }

    @Test
    void fetchesConfiguredRssSourceWithRelativeLinksResolvedAgainstSourceSite() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <title>Example Tech</title>
                    <item>
                      <title>AI workflow teams compare source freshness</title>
                      <link>/news/ai-workflow-source-freshness</link>
                      <description><![CDATA[
                        <p>Fresh source coverage becomes part of creator workflows.</p>
                        <img src="/assets/covers/ai-workflow.jpg" />
                      ]]></description>
                      <pubDate>Wed, 01 Jul 2026 08:30:00 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://example.com/feed.xml");
            assertThat(referer).isEqualTo("https://example.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "example-tech-relative-rss",
                        "Example Tech",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed.xml\",\"referer\":\"https://example.com/\",\"sourceName\":\"Example Tech\"}"
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().url()).isEqualTo("https://example.com/news/ai-workflow-source-freshness");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://example.com/assets/covers/ai-workflow.jpg");
    }

    @Test
    void rejectsBlankConfiguredRssResponseAsRequestFailure() {
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> "");

        assertThatThrownBy(() -> fetchItems(service, new HotspotFetchChannelDTO(
                        "waf-challenged-rss",
                        "WAF Challenged RSS",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed.xml\",\"sourceName\":\"WAF Challenged RSS\"}"
                ),
                5
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.HOTSPOT_SOURCE_REQUEST_FAILED.getCode());
    }

    @Test
    void configuredBingNewsFeedUsesSingleStableQueryForGlobalRefresh() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>AI infrastructure market expands again</title>
                      <link>https://example.com/ai-infrastructure</link>
                      <description>Cloud providers expand AI infrastructure capacity.</description>
                      <pubDate>Wed, 01 Jul 2026 10:00:00 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).contains("q=AI");
            assertThat(url).doesNotContain("OR");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "bing-news",
                        "Bing News",
                        "rss",
                        "https://www.bing.com/news/search?q=AI&format=RSS&setlang=en-US",
                        """
                                {
                                  "feedUrl": "https://www.bing.com/news/search?q=AI&format=RSS&setlang=en-US",
                                  "sourceName": "Bing News",
                                  "queryMatched": true
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().title()).isEqualTo("AI infrastructure market expands again");
    }

    @Test
    void rejectsPrivateNetworkEndpointByDefault() {
        HotspotFetchClient service = new HotspotFetchClient();

        assertThatThrownBy(() -> fetchItems(service, new HotspotFetchChannelDTO(
                        "private-json",
                        "Private JSON",
                        "rss",
                        "https://example.com/",
                        """
                                {
                                  "feedUrl": "http://127.0.0.1:1/hot",
                                  "sourceName": "Private JSON",
                                  "urlPath": "url"
                                }
                                """
                ),
                5
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.HOTSPOT_SOURCE_REQUEST_FAILED.getCode());
    }

    @Test
    void allowsOnlyTheRuntimeTrustedProviderOrigin() throws Exception {
        HttpServer server = createLoopbackServer();
        server.createContext("/github/trending/daily", exchange -> {
            byte[] body = """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <rss version="2.0">
                      <channel>
                        <item>
                          <title>Trusted provider feed</title>
                          <link>https://example.com/trusted-provider-feed</link>
                          <guid>trusted-provider-feed</guid>
                        </item>
                      </channel>
                    </rss>
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/rss+xml; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        HotspotFetchClient service = new HotspotFetchClient();
        try {
            String origin = "http://127.0.0.1:" + server.getAddress().getPort();
            HotspotFetchResult result = service.fetchFeed(new HotspotFetchChannelDTO(
                    "trusted-rsshub",
                    "Trusted RSSHub",
                    "rss",
                    "https://example.com/",
                    """
                            {
                              "providerType":"rsshub",
                              "feedUrl":"%s/github/trending/daily",
                              "route":"/github/trending/daily"
                            }
                            """.formatted(origin),
                    "",
                    origin
            ), 5);

            assertThat(result.items()).singleElement()
                    .satisfies(item -> assertThat(item.title()).isEqualTo("Trusted provider feed"));
        } finally {
            service.closeHttpRuntime();
            server.stop(0);
        }
    }

    @Test
    void trustedProviderRedirectCannotReachAnotherPrivateOrigin() throws Exception {
        HttpServer redirectServer = createLoopbackServer();
        HttpServer targetServer = createLoopbackServer();
        targetServer.createContext("/private-feed", exchange -> {
            byte[] body = "<rss version=\"2.0\"><channel/></rss>".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        targetServer.start();
        String targetUrl = "http://127.0.0.1:" + targetServer.getAddress().getPort() + "/private-feed";
        redirectServer.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", targetUrl);
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        redirectServer.start();
        HotspotFetchClient service = new HotspotFetchClient();
        try {
            String trustedOrigin = "http://127.0.0.1:" + redirectServer.getAddress().getPort();
            HotspotFetchChannelDTO channel = new HotspotFetchChannelDTO(
                    "trusted-provider-redirect",
                    "Trusted Provider Redirect",
                    "rss",
                    "https://example.com/",
                    "{\"feedUrl\":\"" + trustedOrigin + "/redirect\"}",
                    "",
                    trustedOrigin
            );

            assertThatThrownBy(() -> service.fetchFeed(channel, 5))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("内网或本机地址");
        } finally {
            service.closeHttpRuntime();
            redirectServer.stop(0);
            targetServer.stop(0);
        }
    }

    @Test
    void trustedProviderBypassesConfiguredProxy() throws Exception {
        AtomicInteger providerHits = new AtomicInteger();
        AtomicInteger proxyHits = new AtomicInteger();
        HttpServer provider = createLoopbackServer();
        provider.createContext("/trusted.xml", exchange -> {
            providerHits.incrementAndGet();
            delayedFeed(exchange, 0L, "Trusted direct feed");
        });
        HttpServer proxy = createLoopbackServer();
        proxy.createContext("/", exchange -> {
            proxyHits.incrementAndGet();
            delayedFeed(exchange, 0L, "Unexpected proxy feed");
        });
        provider.start();
        proxy.start();
        com.pip.studio.module.external.hotspot.config.HotspotFetchProperties properties =
                new com.pip.studio.module.external.hotspot.config.HotspotFetchProperties();
        properties.setProxyHost("127.0.0.1");
        properties.setProxyPort(proxy.getAddress().getPort());
        HotspotFetchClient service = new HotspotFetchClient(properties);
        try {
            String origin = "http://127.0.0.1:" + provider.getAddress().getPort();
            HotspotFetchResult result = service.fetchFeed(new HotspotFetchChannelDTO(
                    "trusted-direct-feed",
                    "Trusted Direct Feed",
                    "rss",
                    origin,
                    "{\"feedUrl\":\"" + origin + "/trusted.xml\"}",
                    "",
                    origin
            ), 5);

            assertThat(result.items()).singleElement()
                    .satisfies(item -> assertThat(item.title()).isEqualTo("Trusted direct feed"));
            assertThat(providerHits).hasValue(1);
            assertThat(proxyHits).hasValue(0);
        } finally {
            service.closeHttpRuntime();
            provider.stop(0);
            proxy.stop(0);
        }
    }

    @Test
    void trustedProviderRejectsCrossOriginRedirectBeforeProxyRequest() throws Exception {
        AtomicInteger providerHits = new AtomicInteger();
        AtomicInteger proxyHits = new AtomicInteger();
        HttpServer provider = createLoopbackServer();
        provider.createContext("/redirect", exchange -> {
            providerHits.incrementAndGet();
            exchange.getResponseHeaders().add("Location", "http://93.184.216.34/redirected.xml");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        HttpServer proxy = createLoopbackServer();
        proxy.createContext("/", exchange -> {
            proxyHits.incrementAndGet();
            delayedFeed(exchange, 0L, "Redirected proxy feed");
        });
        provider.start();
        proxy.start();
        com.pip.studio.module.external.hotspot.config.HotspotFetchProperties properties =
                new com.pip.studio.module.external.hotspot.config.HotspotFetchProperties();
        properties.setProxyHost("127.0.0.1");
        properties.setProxyPort(proxy.getAddress().getPort());
        HotspotFetchClient service = new HotspotFetchClient(properties);
        try {
            String origin = "http://127.0.0.1:" + provider.getAddress().getPort();
            assertThatThrownBy(() -> service.fetchFeed(new HotspotFetchChannelDTO(
                    "trusted-redirect-feed",
                    "Trusted Redirect Feed",
                    "rss",
                    origin,
                    "{\"feedUrl\":\"" + origin + "/redirect\"}",
                    "",
                    origin
            ), 5)).isInstanceOf(BusinessException.class).hasMessageContaining("同源");
            assertThat(providerHits).hasValue(1);
            assertThat(proxyHits).hasValue(0);
        } finally {
            service.closeHttpRuntime();
            provider.stop(0);
            proxy.stop(0);
        }
    }

    @Test
    void bridgeTypeTextCannotBypassPrivateNetworkProtection() {
        HotspotFetchClient service = new HotspotFetchClient();
        HotspotFetchChannelDTO channel = new HotspotFetchChannelDTO(
                "spoofed-bridge",
                "Spoofed Bridge",
                "rss",
                "https://example.com/",
                """
                        {
                          "providerType":"rsshub",
                          "feedUrl":"http://127.0.0.1:1/github/trending/daily",
                          "route":"/github/trending/daily"
                        }
                        """
        );

        assertThatThrownBy(() -> service.fetchFeed(channel, 5))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("内网或本机地址");
    }

    @Test
    void createsHttpClientWithConfiguredProxy() {
        assertThat(HotspotFetchClient.isProxyConfigured("127.0.0.1", 7890)).isTrue();
        assertThat(HotspotFetchClient.isProxyConfigured("", 0)).isFalse();
    }

    @Test
    void allowsProxyFakeIpOnlyForDomainResolution() throws Exception {
        assertThat(HotspotFetchClient.isBlockedNetworkAddress(InetAddress.getByName("198.18.1.11"), false)).isTrue();
        assertThat(HotspotFetchClient.isBlockedNetworkAddress(InetAddress.getByName("198.18.1.11"), true)).isFalse();
        assertThat(HotspotFetchClient.isIpLiteralHost("198.18.1.11")).isTrue();
        assertThat(HotspotFetchClient.isIpLiteralHost("aihot.virxact.com")).isFalse();

        HotspotFetchClient service = new HotspotFetchClient();
        assertThatThrownBy(() -> fetchItems(service, new HotspotFetchChannelDTO(
                        "direct-fake-ip",
                        "Direct Fake IP",
                        "rss",
                        "https://example.com/",
                        """
                                {
                                  "feedUrl": "http://198.18.1.11:1/hot",
                                  "sourceName": "Direct Fake IP",
                                  "urlPath": "url"
                                }
                                """
                ),
                5
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.HOTSPOT_SOURCE_REQUEST_FAILED.getCode());
    }

    @Test
    void fetchesConfiguredSourceWithCustomPublicHeaders() throws Exception {
        AtomicReference<String> originHeader = new AtomicReference<>("");
        AtomicReference<String> testHeader = new AtomicReference<>("");
        HttpServer server = createLoopbackServer();
        server.createContext("/hot", exchange -> {
            originHeader.set(exchange.getRequestHeaders().getFirst("Origin"));
            testHeader.set(exchange.getRequestHeaders().getFirst("X-Hotspot-Test"));
            byte[] body = """
                    <rss version="2.0"><channel><title>Header</title><item><title>Header aware API source</title><link>https://example.com/header-source</link></item></channel></rss>
                    """.getBytes();
            exchange.getResponseHeaders().add("Content-Type", "application/rss+xml; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/hot";
            HotspotFetchClient service = new HotspotFetchClient(true);

            List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                            "example-headers-json",
                            "Example Headers JSON",
                            "rss",
                            "https://example.com/",
                            """
                                    {
                                      "feedUrl": "%s",
                                      "sourceName": "Example Headers JSON",
                                      "headers": {
                                        "Origin": "https://example.com",
                                        "X-Hotspot-Test": "enabled"
                                      }
                                    }
                                    """.formatted(url)
                    ),
                    5
            );

            assertThat(result).hasSize(1);
            assertThat(originHeader.get()).isEqualTo("https://example.com");
            assertThat(testHeader.get()).isEqualTo("enabled");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void honorsRetryAfterDeltaSecondsAndHttpDate() {
        Instant now = Instant.parse("2026-07-15T00:00:00Z");

        assertThat(HotspotFetchClient.retryAfterSeconds("120", now)).isEqualTo(120);
        assertThat(HotspotFetchClient.retryAfterSeconds(
                ZonedDateTime.ofInstant(now.plusSeconds(90), ZoneOffset.UTC)
                        .format(DateTimeFormatter.RFC_1123_DATE_TIME),
                now
        )).isEqualTo(90);
        assertThat(HotspotFetchClient.retryAfterSeconds("invalid", now)).isZero();
        assertThat(HotspotFetchClient.retryAfterSeconds("999999999", now)).isZero();
    }

    @Test
    void exposesUpstreamRateLimitWithoutParsingErrorBody() throws Exception {
        HttpServer server = createLoopbackServer();
        server.createContext("/limited", exchange -> {
            byte[] body = "rate limited".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Retry-After", "180");
            exchange.sendResponseHeaders(429, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/limited";
            HotspotFetchClient service = new HotspotFetchClient(true);

            assertThatThrownBy(() -> fetchItems(service, new HotspotFetchChannelDTO(
                            "limited-json",
                            "Limited JSON",
                            "rss",
                            "https://example.com/",
                            """
                                    {
                                      "feedUrl": "%s",
                                      "sourceName": "Limited JSON",
                                      "titlePath": "title"
                                    }
                                    """.formatted(url)
                    ),
                    5
            ))
                    .isInstanceOfSatisfying(HotspotUpstreamRateLimitException.class, ex -> {
                        assertThat(ex.statusCode()).isEqualTo(429);
                        assertThat(ex.retryAfterSeconds()).isEqualTo(180);
                        assertThat(ex.retryAfterAt()).isNotBlank();
                    });
        } finally {
            server.stop(0);
        }
    }

    @Test
    void exposesNonSuccessResponseBodyAsFailureEvidenceCandidate() throws Exception {
        HttpServer server = createLoopbackServer();
        server.createContext("/failure", exchange -> {
            byte[] body = """
                    {"error":"upstream schema changed","requestId":"request-500"}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(500, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/failure";
            HotspotFetchClient service = new HotspotFetchClient(true);

            assertThatThrownBy(() -> fetchItems(service, new HotspotFetchChannelDTO(
                            "failed-json",
                            "Failed JSON",
                            "rss",
                            "https://example.com/",
                            """
                                    {
                                      "feedUrl": "%s",
                                      "sourceName": "Failed JSON",
                                      "titlePath": "title"
                                    }
                                    """.formatted(url)
                    ),
                    5
            ))
                    .isInstanceOfSatisfying(HotspotFetchEvidenceException.class, ex -> {
                        assertThat(ex.codeInt()).isEqualTo(Code.HOTSPOT_SOURCE_REQUEST_FAILED.getCode());
                        assertThat(ex.getMessage()).contains("statusCode=500");
                        assertThat(ex.evidencePayload().contentType()).startsWith("application/json");
                        assertThat(new String(
                                ex.evidencePayload().payloadBytes(),
                                StandardCharsets.UTF_8
                        )).contains("upstream schema changed", "request-500");
                    });
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rejectsConfiguredSourceWhenContentLengthIsTooLarge() throws Exception {
        HttpServer server = createLoopbackServer();
        server.createContext("/huge", exchange -> {
            byte[] body = new byte[5 * 1024 * 1024 + 1];
            Arrays.fill(body, (byte) ' ');
            exchange.getResponseHeaders().add("Content-Type", "application/rss+xml; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/huge";
            HotspotFetchClient service = new HotspotFetchClient(true);

            assertThatThrownBy(() -> fetchItems(service, new HotspotFetchChannelDTO(
                            "huge-json",
                            "Huge JSON",
                            "rss",
                            "https://example.com/",
                            """
                                    {
                                      "feedUrl": "%s",
                                      "sourceName": "Huge JSON",
                                      "titlePath": "title"
                                    }
                                    """.formatted(url)
                    ),
                    5
            ))
                    .isInstanceOf(BusinessException.class)
                    .extracting("codeInt")
                    .isEqualTo(Code.HOTSPOT_SOURCE_REQUEST_FAILED.getCode());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rejectsConfiguredSourceWithSensitiveOrPrivateHeadersBeforeRequest() {
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            throw new AssertionError("sensitive headers must be rejected before external request");
        });

        assertThatThrownBy(() -> fetchItems(service, new HotspotFetchChannelDTO(
                            "example-private-headers-json",
                            "Example Private Headers JSON",
                            "rss",
                            "https://example.com/",
                            """
                                    {
                                      "feedUrl": "%s",
                                      "sourceName": "Example Private Headers JSON",
                                      "headers": {
                                        "Origin": "https://example.com",
                                        "X-Hotspot-Test": "enabled",
                                        "X-Sign": "private-signature",
                                        "X-Api-Key": "private-key",
                                        "Authorization": "Bearer private-token",
                                        "Cookie": "sid=private"
                                      }
                                    }
                                    """
                    ),
                    5
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.REQUEST_BODY_INVALID.getCode());
    }

    @Test
    void allowsReviewedFeedToRaiseResponseBudgetWithoutChangingGlobalLimit() throws Exception {
        byte[] body = ("""
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>Large podcast feed</title>
                      <link>https://example.com/episodes/1</link>
                      <guid>large-podcast-1</guid>
                      <description><![CDATA[%s]]></description>
                    </item>
                  </channel>
                </rss>
                """.formatted("x".repeat(5 * 1024 * 1024))).getBytes(StandardCharsets.UTF_8);
        HttpServer server = createLoopbackServer();
        server.createContext("/large-feed", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/rss+xml; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        HotspotFetchClient service = new HotspotFetchClient(true);
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/large-feed";
            assertThatThrownBy(() -> service.fetchFeed(new HotspotFetchChannelDTO(
                    "default-budget-feed",
                    "Default budget feed",
                    "rss",
                    "https://example.com/",
                    "{\"feedUrl\":\"" + url + "\"}"
            ), 5)).isInstanceOf(BusinessException.class)
                    .hasMessageContaining("响应体过大");

            HotspotFetchResult result = service.fetchFeed(new HotspotFetchChannelDTO(
                    "reviewed-large-feed",
                    "Reviewed large feed",
                    "rss",
                    "https://example.com/",
                    "{\"feedUrl\":\"" + url + "\",\"maxResponseBytes\":6291456}"
            ), 5);

            assertThat(result.items()).extracting(HotspotFetchedItem::title)
                    .containsExactly("Large podcast feed");
        } finally {
            service.closeHttpRuntime();
            server.stop(0);
        }
    }

    @Test
    void fetchesConfiguredRssWithResponseCharset() throws Exception {
        HttpServer server = createLoopbackServer();
        server.createContext("/feed", exchange -> {
            byte[] body = """
                    <?xml version="1.0" encoding="gbk"?>
                    <rss version="2.0">
                      <channel>
                        <item>
                          <title>吾爱破解热门工具</title>
                          <link>https://www.52pojie.cn/thread-1.html</link>
                          <description><![CDATA[软件工具更新。]]></description>
                          <pubDate>Wed, 01 Jul 2026 16:12:11 +0000</pubDate>
                        </item>
                      </channel>
                    </rss>
                    """.getBytes(Charset.forName("GBK"));
            exchange.getResponseHeaders().add("Content-Type", "application/xml; charset=GBK");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/feed";
            HotspotFetchClient service = new HotspotFetchClient(true);

            List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                            "52pojie-hot",
                            "吾爱破解",
                            "rss",
                            "https://www.52pojie.cn/",
                            """
                                    {
                                      "feedUrl": "%s",
                                      "sourceName": "吾爱破解"
                                    }
                                    """.formatted(url)
                    ),
                    5
            );

            assertThat(result).hasSize(1);
            assertThat(result.getFirst().title()).isEqualTo("吾爱破解热门工具");
            assertThat(result.getFirst().description()).isEqualTo("软件工具更新。");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void fetchesBrotliCompressedFeedWithHttpClientDecoder() throws Exception {
        byte[] compressedBody = Base64.getDecoder().decode(
                "H8QAAESd7np7PKPoHTLwOkXBss1JW1CfHgeqVVRbUAskO377LnCTgO82xOcRsf0VXajf6FJ7jPUlewNcwaESHkGEtYi7jZOwPAd1981ndpOoWg6LNE2/vNNbPBz7oNvdeGU+oyhNRTnUXSCgJMVFgxHuskChhBp0dWCpRxA="
        );
        AtomicReference<String> acceptEncoding = new AtomicReference<>("");
        HttpServer server = createLoopbackServer();
        server.createContext("/brotli-feed", exchange -> {
            acceptEncoding.set(exchange.getRequestHeaders().getFirst("Accept-Encoding"));
            exchange.getResponseHeaders().add("Content-Type", "application/rss+xml; charset=UTF-8");
            exchange.getResponseHeaders().add("Content-Encoding", "br");
            exchange.sendResponseHeaders(200, compressedBody.length);
            exchange.getResponseBody().write(compressedBody);
            exchange.close();
        });
        server.start();
        HotspotFetchClient service = new HotspotFetchClient(true);
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/brotli-feed";
            List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                            "brotli-feed",
                            "Brotli Feed",
                            "rss",
                            "https://example.com/",
                            """
                                    {
                                      "feedUrl": "%s",
                                      "sourceName": "Brotli Feed"
                                    }
                                    """.formatted(url)
                    ),
                    5
            );

            assertThat(acceptEncoding.get()).contains("br");
            assertThat(result).extracting(HotspotFetchedItem::title)
                    .containsExactly("Brotli feed discovery works");
        } finally {
            service.closeHttpRuntime();
            server.stop(0);
        }
    }

    private List<HotspotFetchedItem> fetchItems(
            HotspotFetchClient service,
            HotspotFetchChannelDTO channel,
            int limit
    ) {
        return service.fetchFeed(channel, limit).items();
    }

    private HttpServer createLoopbackServer() throws IOException {
        try {
            return HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException ex) {
            Assumptions.assumeFalse(
                    String.valueOf(ex.getMessage()).contains("Operation not permitted"),
                    "current sandbox blocks local HttpServer port binding"
            );
            throw ex;
        }
    }
}
