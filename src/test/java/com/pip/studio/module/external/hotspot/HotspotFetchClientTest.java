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
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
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
                    .contains("\"resolvedFeedUrl\":\"" + baseUrl + "/feed.xml\"");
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
    void fetchesConfiguredJsonSourceFromEmbeddedJavaScriptArrayPayload() {
        String body = """
                <!doctype html>
                <html>
                  <head><title>示例地震数据</title></head>
                  <body>
                    <script>
                      const ignored = {"status":"ok"};
                      const newdata = [
                        {
                          "NEW_DID": "20260702090001",
                          "LOCATION_C": "新疆阿克苏地区库车市",
                          "M": "3.2",
                          "O_TIME": "2026-07-02 09:00:01",
                          "EPI_DEPTH": "10"
                        }
                      ];
                    </script>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://example.com/earthquakes.html");
            assertThat(referer).isEqualTo("https://example.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "example-earthquake",
                        "示例地震速报",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://example.com/earthquakes.html",
                                  "sourceName": "示例地震速报",
                                  "referer": "https://example.com/",
                                  "itemsPath": "",
                                  "externalIdPath": "NEW_DID",
                                  "titlePath": "LOCATION_C",
                                  "urlTemplate": "https://example.com/earthquakes/{NEW_DID}.html",
                                  "summaryPath": "LOCATION_C|M|O_TIME|EPI_DEPTH",
                                  "hotPath": "M",
                                  "rawHeatTextPath": "M|O_TIME",
                                  "metricPaths": {
                                    "magnitude": "M",
                                    "depthKm": "EPI_DEPTH"
                                  },
                                  "publishedAtPath": "O_TIME"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().title()).isEqualTo("新疆阿克苏地区库车市");
        assertThat(result.getFirst().url()).isEqualTo("https://example.com/earthquakes/20260702090001.html");
        assertThat(result.getFirst().hot()).isEqualTo(3.2D);
        assertThat(result.getFirst().externalId()).isEqualTo("20260702090001");
        assertThat(result.getFirst().rawHeatText()).isEqualTo("3.2");
        assertThat(result.getFirst().metricJson()).contains("\"magnitude\":3.2");
        assertThat(result.getFirst().metricJson()).contains("\"depthKm\":10");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-02T01:00:01Z");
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
    void fetchesRssHubBridgeSourceFromBridgeRouteConfig() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <title>Reddit Technology</title>
                    <item>
                      <title>Open source robotics project reaches production</title>
                      <link>https://www.reddit.com/r/technology/comments/robotics</link>
                      <description>Community discussion from a bridged Reddit feed.</description>
                      <pubDate>Wed, 01 Jul 2026 09:45:00 GMT</pubDate>
                    </item>
                  </channel>
                </rss>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://rsshub.example.com/reddit/r/technology");
            assertThat(referer).isEqualTo("https://www.reddit.com/r/technology/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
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

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().source()).isEqualTo("Reddit Technology");
        assertThat(result.getFirst().title()).isEqualTo("Open source robotics project reaches production");
        assertThat(result.getFirst().url()).isEqualTo("https://www.reddit.com/r/technology/comments/robotics");
        assertThat(result.getFirst().description()).isEqualTo("Community discussion from a bridged Reddit feed.");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T09:45:00Z");
    }

    @Test
    void fetchesRssBridgeSourceFromFeedUrlConfig() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <feed xmlns="http://www.w3.org/2005/Atom">
                  <entry>
                    <title>Reuters bridge publishes market update</title>
                    <link rel="alternate" href="https://www.reuters.com/markets/example" />
                    <updated>2026-07-01T09:55:00Z</updated>
                    <summary>Market update from an rss-bridge instance.</summary>
                  </entry>
                </feed>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://rssbridge.example.com/?action=display&bridge=ReutersBridge&format=Atom");
            assertThat(referer).isEqualTo("https://www.reuters.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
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

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().source()).isEqualTo("Reuters World");
        assertThat(result.getFirst().title()).isEqualTo("Reuters bridge publishes market update");
        assertThat(result.getFirst().url()).isEqualTo("https://www.reuters.com/markets/example");
        assertThat(result.getFirst().description()).isEqualTo("Market update from an rss-bridge instance.");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T09:55:00Z");
    }

    @Test
    void fetchesConfiguredJsonApiSourceFromChannelConfig() {
        String body = """
                {
                  "data": {
                    "items": [
                      {
                        "headline": "AI agents enter procurement workflows",
                        "href": "https://example.com/ai-agents",
                        "desc": "Enterprise buyers are testing agentic procurement assistants.",
                        "cover": "https://cdn.example.com/ai-agents.jpg",
                        "score": "128",
                        "published": "2026-07-01T06:30:00Z"
                      },
                      {
                        "headline": "",
                        "href": "https://example.com/skip",
                        "score": 999
                      },
                      {
                        "headline": "Open source workflow tools trend again",
                        "href": "https://example.com/workflow-tools",
                        "desc": "Developers compare workflow orchestration tools.",
                        "score": 64,
                        "published": "bad-date"
                      }
                    ]
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://api.example.com/hot");
            assertThat(referer).isEqualTo("https://example.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "example-json",
                        "Example JSON",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/hot",
                                  "sourceName": "Example JSON",
                                  "itemsPath": "data.items",
                                  "titlePath": "headline",
                                  "urlPath": "href",
                                  "summaryPath": "desc",
                                  "imagePath": "cover",
                                  "hotPath": "score",
                                  "publishedAtPath": "published",
                                  "queryMatched": true
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().source()).isEqualTo("Example JSON");
        assertThat(result.getFirst().title()).isEqualTo("AI agents enter procurement workflows");
        assertThat(result.getFirst().url()).isEqualTo("https://example.com/ai-agents");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://cdn.example.com/ai-agents.jpg");
        assertThat(result.getFirst().hot()).isEqualTo(128D);
        assertThat(result.getFirst().description()).isEqualTo("Enterprise buyers are testing agentic procurement assistants.");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T06:30:00Z");
        assertThat(result.getFirst().rawHeatText()).isEqualTo("128");
        assertThat(result.getFirst().metricJson()).isEqualTo("{\"hot\":128}");
        assertThat(result.get(1).title()).isEqualTo("Open source workflow tools trend again");
        assertThat(result.get(1).publishedAt()).isBlank();
    }

    @Test
    void fetchesHackerNewsFromConfiguredJsonApiSource() {
        String body = """
                {
                  "hits": [
                    {
                      "title": "",
                      "story_title": "Open source agents are getting practical",
                      "url": "",
                      "points": 42,
                      "num_comments": 7,
                      "author": "hn_author",
                      "objectID": "401",
                      "created_at": "2026-07-01T06:30:00Z"
                    },
                    {
                      "title": "Tiny model serving tricks",
                      "url": "https://example.com/model-serving",
                      "points": 9,
                      "num_comments": 1,
                      "author": "another_author",
                      "objectID": "402",
                      "created_at": "bad-date"
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://hn.algolia.com/api/v1/search?tags=front_page&hitsPerPage=50");
            assertThat(referer).isEqualTo("https://news.ycombinator.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "hacker-news",
                        "Hacker News",
                        "json",
                        "https://news.ycombinator.com/",
                        """
                                {
                                  "apiUrl": "https://hn.algolia.com/api/v1/search?tags=front_page&hitsPerPage=50",
                                  "sourceName": "Hacker News",
                                  "itemsPath": "hits",
                                  "externalIdPath": "objectID|story_id",
                                  "titlePath": "title|story_title",
                                  "urlPath": "url",
                                  "urlTemplate": "https://news.ycombinator.com/item?id={objectID}",
                                  "summaryPath": "story_text|comment_text|title",
                                  "hotPath": "points",
                                  "rawHeatTextPath": "points",
                                  "metricPaths": {
                                    "points": "points",
                                    "comments": "num_comments"
                                  },
                                  "authorPath": "author",
                                  "publishedAtPath": "created_at"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().source()).isEqualTo("Hacker News");
        assertThat(result.getFirst().externalId()).isEqualTo("401");
        assertThat(result.getFirst().title()).isEqualTo("Open source agents are getting practical");
        assertThat(result.getFirst().url()).isEqualTo("https://news.ycombinator.com/item?id=401");
        assertThat(result.getFirst().hot()).isEqualTo(42D);
        assertThat(result.getFirst().rawHeatText()).isEqualTo("42");
        assertThat(result.getFirst().metricJson()).contains("\"points\":42");
        assertThat(result.getFirst().metricJson()).contains("\"comments\":7");
        assertThat(result.getFirst().author()).isEqualTo("hn_author");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T06:30:00Z");
        assertThat(result.get(1).url()).isEqualTo("https://example.com/model-serving");
        assertThat(result.get(1).publishedAt()).isBlank();
    }

    @Test
    void fetchesConfiguredJsonApiSourceWithUrlTemplateAndEpochTimestamp() {
        String body = """
                {
                  "homepage_posts": [
                    {
                      "post": {
                        "id": "2026070101",
                        "title": "AI hardware companies race for inference edge",
                        "abstract": "Device makers are building creator-facing AI hardware around local inference.",
                        "cover_url": "https://img.example.com/inference.jpg",
                        "views": 1204,
                        "published_timestamp": 1782892800000
                      }
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://mainssl.example.com/api/v2");
            assertThat(referer).isEqualTo("https://www.example.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "example-template-json",
                        "Example Template JSON",
                        "json",
                        "https://www.example.com/",
                        """
                                {
                                  "apiUrl": "https://mainssl.example.com/api/v2",
                                  "sourceName": "Example Template JSON",
                                  "itemsPath": "homepage_posts",
                                  "titlePath": "post.title",
                                  "urlTemplate": "https://www.example.com/news/{post.id}",
                                  "summaryPath": "post.abstract",
                                  "imagePath": "post.cover_url",
                                  "hotPath": "post.views",
                                  "publishedAtPath": "post.published_timestamp"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().source()).isEqualTo("Example Template JSON");
        assertThat(result.getFirst().title()).isEqualTo("AI hardware companies race for inference edge");
        assertThat(result.getFirst().url()).isEqualTo("https://www.example.com/news/2026070101");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://img.example.com/inference.jpg");
        assertThat(result.getFirst().hot()).isEqualTo(1204D);
        assertThat(result.getFirst().description()).isEqualTo("Device makers are building creator-facing AI hardware around local inference.");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T08:00:00Z");
    }

    @Test
    void fetchesConfiguredJsonApiSourceWhenItemsPathPointsToObjectMap() {
        String body = """
                {
                  "data": {
                    "article-101": {
                      "id": "article-101",
                      "title": "Object map APIs can still feed hotspot sources",
                      "url": "https://example.com/object-map-101",
                      "summary": "Some public APIs return keyed objects instead of arrays.",
                      "score": 450,
                      "published_at": "2026-07-01T07:00:00Z"
                    },
                    "article-102": {
                      "id": "article-102",
                      "title": "Second object mapped item enters the feed",
                      "url": "https://example.com/object-map-102",
                      "summary": "The adapter should parse every object value.",
                      "score": 210,
                      "published_at": "2026-07-01T07:05:00Z"
                    }
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "object-map-json",
                        "Object Map JSON",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/object-map",
                                  "sourceName": "Object Map JSON",
                                  "itemsPath": "data",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "summaryPath": "summary",
                                  "hotPath": "score",
                                  "publishedAtPath": "published_at"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().externalId()).isEqualTo("article-101");
        assertThat(result.getFirst().title()).isEqualTo("Object map APIs can still feed hotspot sources");
        assertThat(result.getFirst().hot()).isEqualTo(450D);
        assertThat(result.getFirst().rankNo()).isEqualTo(1);
        assertThat(result.get(1).externalId()).isEqualTo("article-102");
        assertThat(result.get(1).rankNo()).isEqualTo(2);
    }

    @Test
    void fetchesConfiguredJsonApiSourceUsesObjectMapKeyAsExternalIdFallback() {
        String body = """
                {
                  "data": {
                    "story-20260701-a": {
                      "title": "Object map key should remain available as stable source id",
                      "url": "https://example.com/story-a",
                      "summary": "Some public APIs use object keys as the only stable item id.",
                      "score": 88
                    }
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "object-key-json",
                        "Object Key JSON",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/object-key",
                                  "sourceName": "Object Key JSON",
                                  "itemsPath": "data",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "summaryPath": "summary",
                                  "hotPath": "score"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().externalId()).isEqualTo("story-20260701-a");
        assertThat(result.getFirst().title()).isEqualTo("Object map key should remain available as stable source id");
    }

    @Test
    void configuredJsonParsesEnglishRelativeDurationTimes() {
        java.time.Instant before = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
        String body = """
                {
                  "data": [
                    {
                      "id": "relative-now",
                      "title": "Global source reports a story just now",
                      "url": "https://example.com/relative-now",
                      "published": "just now"
                    },
                    {
                      "id": "relative-minutes",
                      "title": "Global source reports a story five minutes ago",
                      "url": "https://example.com/relative-minutes",
                      "published": "5 minutes ago"
                    },
                    {
                      "id": "relative-hours",
                      "title": "Global source reports a story two hours ago",
                      "url": "https://example.com/relative-hours",
                      "published": "2 hours ago"
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "english-relative-json",
                        "English Relative JSON",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/english-relative",
                                  "sourceName": "English Relative JSON",
                                  "itemsPath": "data",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "publishedAtPath": "published"
                                }
                                """
                ),
                5
        );
        java.time.Instant after = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MINUTES);

        assertThat(result).hasSize(3);
        assertThat(result.get(0).publishedAt()).isNotBlank();
        assertThat(result.get(1).publishedAt()).isNotBlank();
        assertThat(result.get(2).publishedAt()).isNotBlank();
        assertThat(java.time.Instant.parse(result.get(0).publishedAt()))
                .isBetween(before, after);
        assertThat(java.time.Instant.parse(result.get(1).publishedAt()))
                .isBetween(before.minus(java.time.Duration.ofMinutes(5)), after.minus(java.time.Duration.ofMinutes(5)));
        assertThat(java.time.Instant.parse(result.get(2).publishedAt()))
                .isBetween(before.minus(java.time.Duration.ofHours(2)), after.minus(java.time.Duration.ofHours(2)));
    }

    @Test
    void fetchesConfiguredJsonApiSourceWrappedByJsonpOrAssignment() {
        AtomicReference<String> requestedUrl = new AtomicReference<>();
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            requestedUrl.set(url);
            if (url.contains("jsonp")) {
                return """
                        hotRankCallback({
                          "data": {
                            "items": [
                              {
                                "id": "jsonp-101",
                                "title": "JSONP hot list source can be collected",
                                "url": "https://example.com/jsonp-101",
                                "score": "1.8万",
                                "publishedAt": "2026-07-01T09:30:00Z"
                              }
                            ]
                          }
                        });
                        """;
            }
            return """
                    window.__HOT_RANK__ = {
                      "data": {
                        "items": [
                          {
                            "id": "assignment-201",
                            "title": "Assignment wrapped source is parseable",
                            "url": "/assignment-201",
                            "score": 260,
                            "publishedAt": "2026-07-01T10:00:00Z"
                          }
                        ]
                      }
                    };
                    """;
        });

        List<HotspotFetchedItem> jsonp = fetchItems(service, new HotspotFetchChannelDTO(
                        "jsonp-source",
                        "JSONP Source",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/jsonp",
                                  "sourceName": "JSONP Source",
                                  "itemsPath": "data.items",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "hotPath": "score",
                                  "publishedAtPath": "publishedAt"
                                }
                                """
                ),
                5
        );
        List<HotspotFetchedItem> assignment = fetchItems(service, new HotspotFetchChannelDTO(
                        "assignment-source",
                        "Assignment Source",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/assignment",
                                  "sourceName": "Assignment Source",
                                  "itemsPath": "data.items",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "hotPath": "score",
                                  "publishedAtPath": "publishedAt"
                                }
                                """
                ),
                5
        );

        assertThat(jsonp).hasSize(1);
        assertThat(jsonp.getFirst().externalId()).isEqualTo("jsonp-101");
        assertThat(jsonp.getFirst().title()).isEqualTo("JSONP hot list source can be collected");
        assertThat(jsonp.getFirst().hot()).isEqualTo(18000D);
        assertThat(jsonp.getFirst().metricJson()).isEqualTo("{\"hot\":18000}");

        assertThat(assignment).hasSize(1);
        assertThat(requestedUrl.get()).isEqualTo("https://api.example.com/assignment");
        assertThat(assignment.getFirst().externalId()).isEqualTo("assignment-201");
        assertThat(assignment.getFirst().url()).isEqualTo("https://example.com/assignment-201");
        assertThat(assignment.getFirst().hot()).isEqualTo(260D);
    }

    @Test
    void fetchesIfengHotNewsFromConfiguredHomepageAssignment() {
        String body = """
                <!doctype html>
                <html>
                  <body>
                    <script>
                      var unrelated = {"items": []};
                      var allData = {
                        "hotNews1": [
                          {
                            "url": "https://news.ifeng.com/c/8uQdG5qFYQJ",
                            "title": "中方愿意谈？立陶宛急着放风",
                            "newsTime": "2026-07-02 10:59:18",
                            "thumbnail": "//d.ifengimg.com/w175_h98_q90/x0.ifengimg.com/ucms/2026_27/demo.jpg"
                          },
                          {
                            "url": "https://news.ifeng.com/c/8uPyCzjbp9p",
                            "title": "霍尔木兹海峡，有了新变化"
                          }
                        ]
                      };
                    </script>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://www.ifeng.com/");
            assertThat(referer).isEqualTo("https://www.ifeng.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "ifeng-hot",
                        "凤凰网热点资讯",
                        "json",
                        "https://www.ifeng.com/",
                        """
                                {
                                  "apiUrl": "https://www.ifeng.com/",
                                  "sourceName": "凤凰网热点资讯",
                                  "referer": "https://www.ifeng.com/",
                                  "itemsPath": "hotNews1",
                                  "externalIdPath": "url",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "summaryPath": "title",
                                  "imagePath": "thumbnail",
                                  "rawHeatTextPath": "newsTime|title",
                                  "metricPaths": {"newsTime": "newsTime"},
                                  "publishedAtPath": "newsTime"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().title()).isEqualTo("中方愿意谈？立陶宛急着放风");
        assertThat(result.getFirst().source()).isEqualTo("凤凰网热点资讯");
        assertThat(result.getFirst().url()).isEqualTo("https://news.ifeng.com/c/8uQdG5qFYQJ");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://d.ifengimg.com/w175_h98_q90/x0.ifengimg.com/ucms/2026_27/demo.jpg");
        assertThat(result.getFirst().description()).isEqualTo("中方愿意谈？立陶宛急着放风");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-02T02:59:18Z");
        assertThat(result.getFirst().externalId()).isEqualTo("https://news.ifeng.com/c/8uQdG5qFYQJ");
        assertThat(result.getFirst().rankNo()).isEqualTo(1);
        assertThat(result.getFirst().rawHeatText()).isEqualTo("2026-07-02 10:59:18");
        assertThat(result.getFirst().metricJson()).contains("\"newsTime\":\"2026-07-02 10:59:18\"");
        assertThat(result.get(1).rawHeatText()).isEqualTo("霍尔木兹海峡，有了新变化");
    }

    @Test
    void fetchesConfiguredJsonApiSourceFromApplicationJsonScriptTag() {
        String body = """
                <!doctype html>
                <html>
                  <head>
                    <script id="__NEXT_DATA__" type="application/json">
                    {
                      "props": {
                        "pageProps": {
                          "hotItems": [
                            {
                              "id": "next-101",
                              "title": "Framework pages expose useful hot data in JSON script tags",
                              "url": "/stories/next-101",
                              "summary": "Many public sites hydrate rankings through application/json script payloads.",
                              "score": "2.4万",
                              "publishedAt": "2026-07-01T09:30:00Z"
                            }
                          ]
                        }
                      }
                    }
                    </script>
                  </head>
                  <body></body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "next-script-source",
                        "Next Script Source",
                        "json",
                        "https://news.example.com/",
                        """
                                {
                                  "apiUrl": "https://news.example.com/hot",
                                  "sourceName": "Next Script Source",
                                  "itemsPath": "missing.items|props.pageProps.hotItems",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "summaryPath": "summary",
                                  "hotPath": "score",
                                  "publishedAtPath": "publishedAt"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().externalId()).isEqualTo("next-101");
        assertThat(result.getFirst().url()).isEqualTo("https://news.example.com/stories/next-101");
        assertThat(result.getFirst().hot()).isEqualTo(24000D);
        assertThat(result.getFirst().metricJson()).isEqualTo("{\"hot\":24000}");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T09:30:00Z");
    }

    @Test
    void fetchesConfiguredJsonApiSourceWithDecodedPathTransforms() {
        String body = """
                {
                  "items": [
                    {
                      "id": "decoded-101",
                      "title": "Encoded source fields still become clean candidates",
                      "encodedUrl": "https%3A%2F%2Fexample.com%2Fnews%2Fdecoded-101%3Ffrom%3Dhot%26rank%3D1",
                      "mobileUrl": "https://m.example.com/news/decoded-101?from=hot&amp;rank=1",
                      "summaryHtml": "<p>Creator tools &amp; hotspot workflows are converging.</p>",
                      "score": "1.6万"
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "decoded-json-source",
                        "Decoded JSON Source",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/hot",
                                  "sourceName": "Decoded JSON Source",
                                  "itemsPath": "items",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlPath": "urlDecode:encodedUrl",
                                  "mobileUrlPath": "htmlDecode:mobileUrl",
                                  "summaryPath": "stripHtml:summaryHtml",
                                  "hotPath": "score"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().url()).isEqualTo("https://example.com/news/decoded-101?from=hot&rank=1");
        assertThat(result.getFirst().mobileUrl()).isEqualTo("https://m.example.com/news/decoded-101?from=hot&rank=1");
        assertThat(result.getFirst().description()).isEqualTo("Creator tools & hotspot workflows are converging.");
        assertThat(result.getFirst().hot()).isEqualTo(16000D);
    }

    @Test
    void fetchesConfiguredJsonApiSourceWithNestedJsonStringFields() {
        String body = """
                {
                  "data": [
                    {
                      "id": "nested-json-001",
                      "payload": "{\\"title\\":\\"Nested JSON string source becomes parseable\\",\\"url\\":\\"/news/nested-json\\",\\"cover\\":\\"/images/nested-json.jpg\\",\\"summary\\":\\"Some APIs store useful fields inside JSON strings.\\",\\"metrics\\":{\\"score\\":321,\\"comments\\":12},\\"published\\":\\"2026-07-01T08:30:00Z\\"}"
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "nested-json-string",
                        "Nested JSON String",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/nested-json",
                                  "sourceName": "Nested JSON String",
                                  "itemsPath": "data",
                                  "externalIdPath": "id",
                                  "titlePath": "payload.title",
                                  "urlPath": "payload.url",
                                  "summaryPath": "payload.summary",
                                  "imagePath": "payload.cover",
                                  "hotPath": "payload.metrics.score",
                                  "metricPaths": {
                                    "comments": "payload.metrics.comments"
                                  },
                                  "publishedAtPath": "payload.published"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().externalId()).isEqualTo("nested-json-001");
        assertThat(result.getFirst().title()).isEqualTo("Nested JSON string source becomes parseable");
        assertThat(result.getFirst().url()).isEqualTo("https://example.com/news/nested-json");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://example.com/images/nested-json.jpg");
        assertThat(result.getFirst().hot()).isEqualTo(321D);
        assertThat(result.getFirst().metricJson()).isEqualTo("{\"comments\":12}");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T08:30:00Z");
    }

    @Test
    void fetchesConfiguredJsonApiSourceWithExternalIdForStableSourceIdentity() {
        String body = """
                {
                  "data": {
                    "items": [
                      {
                        "article": {
                          "uuid": "article-2026070101",
                          "title": "AI content teams require stable source ids",
                          "url": "/news/stable-source-ids"
                        },
                        "score": 88
                      },
                      {
                        "objectID": "fallback-object-2026070102",
                        "title": "Default id fields still populate external identity",
                        "url": "https://example.com/news/default-id",
                        "score": 61
                      }
                    ]
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "example-json-external-id",
                        "Example JSON",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/hot",
                                  "sourceName": "Example JSON",
                                  "itemsPath": "data.items",
                                  "externalIdPath": "article.uuid",
                                  "titlePath": "article.title|title",
                                  "urlPath": "article.url|url",
                                  "hotPath": "score"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().externalId()).isEqualTo("article-2026070101");
        assertThat(result.getFirst().url()).isEqualTo("https://example.com/news/stable-source-ids");
        assertThat(result.get(1).externalId()).isEqualTo("fallback-object-2026070102");
    }

    @Test
    void fetchesConfiguredJsonApiSourceWithRankNoForTrendSnapshots() {
        String body = """
                {
                  "data": {
                    "items": [
                      {
                        "id": "ranked-article-001",
                        "title": "AI ranking signals should use source rank",
                        "url": "https://example.com/news/ranked-article",
                        "score": 99,
                        "ranking": {"order": 17}
                      },
                      {
                        "id": "position-article-002",
                        "title": "Fallback rank fields still work",
                        "url": "https://example.com/news/position-article",
                        "score": 82,
                        "position": 3
                      }
                    ]
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "example-json-rank",
                        "Example JSON Rank",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/hot",
                                  "sourceName": "Example JSON Rank",
                                  "itemsPath": "data.items",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "hotPath": "score",
                                  "rankPath": "ranking.order"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().rankNo()).isEqualTo(17);
        assertThat(result.get(1).rankNo()).isEqualTo(3);
    }

    @Test
    void fetchesConfiguredJsonApiSourceWithRawHeatTextAndMetricJson() {
        String body = """
                {
                  "data": {
                    "items": [
                      {
                        "id": "metrics-article-001",
                        "title": "AI media metrics need original source fields",
                        "url": "https://example.com/news/metrics-article",
                        "hot_text": "1.2 万热度",
                        "stats": {
                          "views": 12000,
                          "comments": 328,
                          "shares": 42
                        }
                      }
                    ]
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "example-json-metrics",
                        "Example JSON Metrics",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/hot",
                                  "sourceName": "Example JSON Metrics",
                                  "itemsPath": "data.items",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "hotPath": "hot_text",
                                  "rawHeatTextPath": "hot_text",
                                  "metricPaths": {
                                    "views": "stats.views",
                                    "comments": "stats.comments",
                                    "shares": "stats.shares"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().hot()).isEqualTo(12000D);
        assertThat(result.getFirst().rawHeatText()).isEqualTo("1.2 万热度");
        assertThat(result.getFirst().metricJson()).contains("\"views\":12000");
        assertThat(result.getFirst().metricJson()).contains("\"comments\":328");
        assertThat(result.getFirst().metricJson()).contains("\"shares\":42");
    }

    @Test
    void fetchesNowcoderHotSearchFromConfiguredJsonApiSource() {
        String body = """
                {
                  "success": true,
                  "code": 0,
                  "msg": "OK",
                  "data": {
                    "result": [
                      {
                        "type": 0,
                        "id": "901168595445563392",
                        "hotValueFromDolphin": 5596,
                        "title": "复活吧！RAG！",
                        "uuid": "29139ff7f86f46fbba2093e082782a03"
                      }
                    ]
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).matches("https://gw-c\\.nowcoder\\.com/api/sparta/hot-search/top-hot-pc\\?size=20&_=\\d+&t=");
            assertThat(referer).isEqualTo("https://www.nowcoder.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "nowcoder-hot",
                        "牛客热搜",
                        "json",
                        "https://www.nowcoder.com/",
                        """
                                {
                                  "apiUrl": "https://gw-c.nowcoder.com/api/sparta/hot-search/top-hot-pc?size=20&_={nowMillis}&t=",
                                  "sourceName": "牛客热搜",
                                  "referer": "https://www.nowcoder.com/",
                                  "itemsPath": "data.result",
                                  "externalIdPath": "uuid|id",
                                  "titlePath": "title",
                                  "urlTemplate": "https://www.nowcoder.com/discuss/{id}",
                                  "summaryPath": "desc|title",
                                  "hotPath": "hotValueFromDolphin",
                                  "rawHeatTextPath": "hotValueFromDolphin",
                                  "metricPaths": {
                                    "hotValue": "hotValueFromDolphin",
                                    "type": "type"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().source()).isEqualTo("牛客热搜");
        assertThat(result.getFirst().title()).isEqualTo("复活吧！RAG！");
        assertThat(result.getFirst().url()).isEqualTo("https://www.nowcoder.com/discuss/901168595445563392");
        assertThat(result.getFirst().externalId()).isEqualTo("29139ff7f86f46fbba2093e082782a03");
        assertThat(result.getFirst().hot()).isEqualTo(5596D);
        assertThat(result.getFirst().description()).isEqualTo("复活吧！RAG！");
        assertThat(result.getFirst().rawHeatText()).isEqualTo("5596");
        assertThat(result.getFirst().metricJson()).contains("\"hotValue\":5596");
        assertThat(result.getFirst().metricJson()).contains("\"type\":0");
    }

    @Test
    void fetchesTencentNewsMorningBriefFromConfiguredJsonApiSource() {
        String body = """
                {
                  "ret": 0,
                  "msg": "ok",
                  "data": {
                    "tabs": [
                      {
                        "id": "morning",
                        "name": "综合早报",
                        "articleList": [
                          {
                            "id": "202607020001",
                            "title": "AI 创作工具进入内容团队日常工作流",
                            "news724_feature": {
                              "abstract": "腾讯新闻综合早报里对内容工具的行业变化做了整理。"
                            },
                            "pic_info": {
                              "share_img": "https://inews.gtimg.com/newsapp_bt/0/demo/1000",
                              "big_img": [
                                "https://inews.gtimg.com/newsapp_bt/0/demo/2000"
                              ]
                            },
                            "media_info": {
                              "chl_name": "腾讯新闻"
                            },
                            "interation_info": {
                              "read_num": 86321,
                              "comment_num": 128,
                              "like_num": 2400,
                              "collect_num": 315,
                              "share_num": 96
                            },
                            "publish_time": "2026-07-02 08:15:00",
                            "link_info": {
                              "url": "https://new.qq.com/rain/a/202607020001"
                            }
                          }
                        ]
                      }
                    ]
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://i.news.qq.com/web_backend/v2/getTagInfo?tagId=aEWqxLtdgmQ%3D");
            assertThat(referer).isEqualTo("https://news.qq.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "tencent-hot",
                        "腾讯新闻综合早报",
                        "json",
                        "https://news.qq.com/",
                        """
                                {
                                  "apiUrl": "https://i.news.qq.com/web_backend/v2/getTagInfo?tagId=aEWqxLtdgmQ%3D",
                                  "sourceName": "腾讯新闻综合早报",
                                  "referer": "https://news.qq.com/",
                                  "itemsPath": "data.tabs[0].articleList",
                                  "externalIdPath": "id|cmsid|head_cmsid",
                                  "titlePath": "title",
                                  "urlPath": "link_info.url|url",
                                  "summaryPath": "news724_feature.abstract|long_summary|desc|abstract|shareAbstract",
                                  "imagePath": "pic_info.share_img|pic_info.big_img[0]|cover|img|sharePic",
                                  "authorPath": "media_info.chl_name|media_name|source",
                                  "hotPath": "interation_info.read_num|id",
                                  "rawHeatTextPath": "interation_info.read_num|id",
                                  "metricPaths": {
                                    "readCount": "interation_info.read_num",
                                    "commentCount": "interation_info.comment_num",
                                    "likeCount": "interation_info.like_num",
                                    "collectCount": "interation_info.collect_num",
                                    "shareCount": "interation_info.share_num",
                                    "id": "id"
                                  },
                                  "publishedAtPath": "publish_time|pub_time|update_time|time"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().source()).isEqualTo("腾讯新闻综合早报");
        assertThat(result.getFirst().title()).isEqualTo("AI 创作工具进入内容团队日常工作流");
        assertThat(result.getFirst().url()).isEqualTo("https://new.qq.com/rain/a/202607020001");
        assertThat(result.getFirst().description()).isEqualTo("腾讯新闻综合早报里对内容工具的行业变化做了整理。");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://inews.gtimg.com/newsapp_bt/0/demo/1000");
        assertThat(result.getFirst().hot()).isEqualTo(86321D);
        assertThat(result.getFirst().externalId()).isEqualTo("202607020001");
        assertThat(result.getFirst().author()).isEqualTo("腾讯新闻");
        assertThat(result.getFirst().rawHeatText()).isEqualTo("86321");
        assertThat(result.getFirst().metricJson()).contains(
                "\"readCount\":86321",
                "\"commentCount\":128",
                "\"likeCount\":2400",
                "\"collectCount\":315",
                "\"shareCount\":96",
                "\"id\":\"202607020001\"");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-02T00:15:00Z");
    }

    @Test
    void fetchesConfiguredJsonApiSourceWithAuthorMobileUrlAndRawPayloadDigest() {
        String body = """
                {
                  "data": {
                    "items": [
                      {
                        "id": "author-mobile-001",
                        "title": "Creator news needs author and mobile source links",
                        "url": "https://example.com/news/creator-news",
                        "mobile_url": "https://m.example.com/news/creator-news",
                        "author": {
                          "name": "Example Editor"
                        },
                        "score": 77
                      }
                    ]
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "example-json-author",
                        "Example JSON Author",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/hot",
                                  "sourceName": "Example JSON Author",
                                  "itemsPath": "data.items",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "mobileUrlPath": "mobile_url",
                                  "authorPath": "author.name",
                                  "hotPath": "score"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().author()).isEqualTo("Example Editor");
        assertThat(result.getFirst().mobileUrl()).isEqualTo("https://m.example.com/news/creator-news");
        assertThat(result.getFirst().rawPayloadDigest()).hasSize(24);
        assertThat(result.getFirst().rawPayloadDigest()).isNotEqualTo(result.getFirst().externalId());
    }

    @Test
    void fetchesConfiguredJsonApiSourceWithRelativeImageUrlResolvedAgainstSourceSite() {
        String body = """
                {
                  "items": [
                    {
                      "title": "AI search products compete on fresh news context",
                      "url": "/news/ai-search-context",
                      "summary": "Search products are adding fresher media context for creators.",
                      "cover": "/assets/covers/ai-search.jpg",
                      "score": 91,
                      "published": "2026-07-01T16:00:00"
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://api.example.com/hot");
            assertThat(referer).isEqualTo("https://www.example.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "example-relative-image-json",
                        "Example Relative Image JSON",
                        "json",
                        "https://www.example.com/",
                        """
                                {
                                  "apiUrl": "https://api.example.com/hot",
                                  "sourceName": "Example Relative Image JSON",
                                  "referer": "https://www.example.com/",
                                  "itemsPath": "items",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "summaryPath": "summary",
                                  "imagePath": "cover",
                                  "hotPath": "score",
                                  "publishedAtPath": "published"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().url()).isEqualTo("https://www.example.com/news/ai-search-context");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://www.example.com/assets/covers/ai-search.jpg");
    }

    @Test
    void fetchesConfiguredJsonApiSourceUsesFirstScalarTextFromArrayFields() {
        String body = """
                [
                  {
                    "NewsTitle": "一财观察：AI 应用带动内容生产链路升级",
                    "url": "/news/103256777.html",
                    "NewsNotes": "内容团队开始把热点监测接入选题和写作流程。",
                    "originPic": "",
                    "NewsThumbs": [
                      "https://imgcdn.yicai.com/cover-ai-workflow.jpg"
                    ],
                    "NewsHot": 2866,
                    "CreateDate": "2026-07-01T22:18:00"
                  }
                ]
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "yicai-array-image",
                        "第一财经",
                        "json",
                        "https://www.yicai.com/",
                        """
                                {
                                  "apiUrl": "https://www.yicai.com/api/ajax/getlistbycid?cid=48&type=1&page=1&pagesize=30",
                                  "sourceName": "第一财经",
                                  "itemsPath": "",
                                  "titlePath": "NewsTitle",
                                  "urlPath": "url",
                                  "summaryPath": "NewsNotes|NewsSource",
                                  "imagePath": "originPic|NewsThumbs",
                                  "hotPath": "NewsHot",
                                  "publishedAtPath": "CreateDate"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://imgcdn.yicai.com/cover-ai-workflow.jpg");
    }

    @Test
    void fetchesWeiboHotSearchWithUrlEncodedTemplate() {
        String body = """
                {
                  "data": {
                    "realtime": [
                      {
                        "word": "AI 应用增长",
                        "word_scheme": "#AI 应用增长#",
                        "note": "AI 应用增长",
                        "num": 15168796,
                        "onboard_time": 1782892800
                      }
                    ]
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://weibo.com/ajax/side/hotSearch");
            assertThat(referer).isEqualTo("https://weibo.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "weibo-hot",
                        "微博实时热搜",
                        "json",
                        "https://weibo.com/",
                        """
                                {
                                  "apiUrl": "https://weibo.com/ajax/side/hotSearch",
                                  "sourceName": "微博实时热搜",
                                  "referer": "https://weibo.com/",
                                  "itemsPath": "data.realtime",
                                  "titlePath": "word|word_scheme|note",
                                  "urlTemplate": "https://s.weibo.com/weibo?q={urlEncode:word}",
                                  "summaryPath": "note|word_scheme",
                                  "hotPath": "num",
                                  "publishedAtPath": "onboard_time"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().source()).isEqualTo("微博实时热搜");
        assertThat(result.getFirst().title()).isEqualTo("AI 应用增长");
        assertThat(result.getFirst().url()).isEqualTo("https://s.weibo.com/weibo?q=AI+%E5%BA%94%E7%94%A8%E5%A2%9E%E9%95%BF");
        assertThat(result.getFirst().hot()).isEqualTo(15168796D);
        assertThat(result.getFirst().description()).isEqualTo("AI 应用增长");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T08:00:00Z");
    }

    @Test
    void fetchesZhihuHotListWithChineseUnitHotValue() {
        String body = """
                {
                  "data": [
                    {
                      "target": {
                        "id": 123456,
                        "title": "AI 编程助手会改变软件团队吗？",
                        "excerpt": "从团队协作、代码质量和产品交付三个角度看。",
                        "created": 1782892800
                      },
                      "children": [
                        {
                          "thumbnail": "https://pic.example.com/zhihu.jpg"
                        }
                      ],
                      "detail_text": "984 万热度"
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://api.zhihu.com/topstory/hot-lists/total?limit=50");
            assertThat(referer).isEqualTo("https://www.zhihu.com/hot");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "zhihu-hot",
                        "知乎热榜",
                        "json",
                        "https://www.zhihu.com/hot",
                        """
                                {
                                  "apiUrl": "https://api.zhihu.com/topstory/hot-lists/total?limit=50",
                                  "sourceName": "知乎热榜",
                                  "referer": "https://www.zhihu.com/hot",
                                  "itemsPath": "data",
                                  "titlePath": "target.title",
                                  "urlTemplate": "https://www.zhihu.com/question/{target.id}",
                                  "summaryPath": "target.excerpt",
                                  "imagePath": "children[0].thumbnail",
                                  "hotPath": "detail_text",
                                  "publishedAtPath": "target.created"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().source()).isEqualTo("知乎热榜");
        assertThat(result.getFirst().title()).isEqualTo("AI 编程助手会改变软件团队吗？");
        assertThat(result.getFirst().url()).isEqualTo("https://www.zhihu.com/question/123456");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://pic.example.com/zhihu.jpg");
        assertThat(result.getFirst().hot()).isEqualTo(9840000D);
        assertThat(result.getFirst().description()).isEqualTo("从团队协作、代码质量和产品交付三个角度看。");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T08:00:00Z");
    }

    @Test
    void fetchesZhihuDailyLatestStoriesFromConfiguredJsonApiSource() {
        String body = """
                {
                  "date": "20260702",
                  "stories": [
                    {
                      "image_hue": "0x92b37d",
                      "title": "有没有一种植物，你从小见到大，但直到最近才知道它叫什么名字？",
                      "url": "https://daily.zhihu.com/story/9790812",
                      "hint": "祥昊 · 2 分钟阅读",
                      "ga_prefix": "070207",
                      "images": [
                        "https://picx.zhimg.com/v2-49632286e61e43fa3a19a81409f15760.jpg?source=8673f162"
                      ],
                      "type": 0,
                      "id": 9790812
                    },
                    {
                      "title": "广告卡片不应该进入推荐榜",
                      "url": "https://daily.zhihu.com/story/ad",
                      "hint": "推广",
                      "type": 1,
                      "id": 1
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://daily.zhihu.com/api/4/news/latest");
            assertThat(referer).isEqualTo("https://daily.zhihu.com/api/4/news/latest");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "zhihu-daily-latest",
                        "知乎日报",
                        "json",
                        "https://daily.zhihu.com/",
                        """
                                {
                                  "apiUrl": "https://daily.zhihu.com/api/4/news/latest",
                                  "sourceName": "知乎日报",
                                  "referer": "https://daily.zhihu.com/api/4/news/latest",
                                  "itemsPath": "stories",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "summaryPath": "hint",
                                  "imagePath": "images[0]",
                                  "authorPath": "hint",
                                  "metricPaths": {
                                    "storyId": "id",
                                    "storyType": "type",
                                    "gaPrefix": "ga_prefix"
                                  },
                                  "excludeRules": [
                                    {"path": "type", "equals": "1"}
                                  ]
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem story = result.getFirst();
        assertThat(story.source()).isEqualTo("知乎日报");
        assertThat(story.title()).isEqualTo("有没有一种植物，你从小见到大，但直到最近才知道它叫什么名字？");
        assertThat(story.url()).isEqualTo("https://daily.zhihu.com/story/9790812");
        assertThat(story.imageUrl()).isEqualTo("https://picx.zhimg.com/v2-49632286e61e43fa3a19a81409f15760.jpg?source=8673f162");
        assertThat(story.description()).isEqualTo("祥昊 · 2 分钟阅读");
        assertThat(story.externalId()).isEqualTo("9790812");
        assertThat(story.author()).isEqualTo("祥昊 · 2 分钟阅读");
        assertThat(story.rankNo()).isEqualTo(1);
        assertThat(story.metricJson()).contains(
                "\"storyId\":9790812",
                "\"storyType\":0",
                "\"gaPrefix\":\"070207\"");
    }

    @Test
    void fetchesSmzdmHotRankFromConfiguredJsonApiSource() {
        String body = """
                {
                  "data": [
                    {
                      "article_id": "a1g9x7e",
                      "title": "夏季通勤背包怎么选：轻量、防泼水和电脑仓是关键",
                      "content": "从日常通勤、短途差旅和数码收纳三个场景看背包选择。",
                      "pic_url": "https://res.smzdm.com/images/backpack.jpg",
                      "nickname": "值友研究所",
                      "collection_count": "1286",
                      "time_sort": "2026-07-02 09:30:00",
                      "jump_link": "https://post.smzdm.com/p/a1g9x7e/"
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://post.smzdm.com/rank/json_more/?unit=1");
            assertThat(referer).isEqualTo("https://www.smzdm.com/top/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "smzdm-hot",
                        "什么值得买",
                        "json",
                        "https://www.smzdm.com/top/",
                        """
                                {
                                  "apiUrl": "https://post.smzdm.com/rank/json_more/?unit=1",
                                  "sourceName": "什么值得买今日热门",
                                  "referer": "https://www.smzdm.com/top/",
                                  "itemsPath": "data",
                                  "externalIdPath": "article_id",
                                  "titlePath": "title",
                                  "urlPath": "jump_link",
                                  "summaryPath": "content",
                                  "imagePath": "pic_url",
                                  "authorPath": "nickname",
                                  "hotPath": "collection_count",
                                  "rawHeatTextPath": "collection_count",
                                  "metricPaths": {
                                    "collections": "collection_count"
                                  },
                                  "publishedAtPath": "time_sort"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem item = result.getFirst();
        assertThat(item.source()).isEqualTo("什么值得买今日热门");
        assertThat(item.externalId()).isEqualTo("a1g9x7e");
        assertThat(item.title()).isEqualTo("夏季通勤背包怎么选：轻量、防泼水和电脑仓是关键");
        assertThat(item.url()).isEqualTo("https://post.smzdm.com/p/a1g9x7e/");
        assertThat(item.imageUrl()).isEqualTo("https://res.smzdm.com/images/backpack.jpg");
        assertThat(item.description()).isEqualTo("从日常通勤、短途差旅和数码收纳三个场景看背包选择。");
        assertThat(item.author()).isEqualTo("值友研究所");
        assertThat(item.hot()).isEqualTo(1286D);
        assertThat(item.rawHeatText()).isEqualTo("1286");
        assertThat(item.metricJson()).contains("\"collections\":1286");
        assertThat(item.rankNo()).isEqualTo(1);
        assertThat(item.publishedAt()).isEqualTo("2026-07-02T01:30:00Z");
    }

    @Test
    void fetchesHelloGitHubTrendingFromConfiguredJsonApiSource() {
        String body = """
                {
                  "success": true,
                  "page": 1,
                  "data": [
                    {
                      "item_id": "683d339f133440e9b10e795e5be91b5f",
                      "full_name": "refactoringhq/tolaria",
                      "title": "基于 Git 的本地 Markdown 知识库工具",
                      "author": "refactoringhq",
                      "author_avatar": "https://img.hellogithub.com/github_avatar/263141683.png",
                      "name": "tolaria",
                      "summary": "这是一款用来管理 Markdown 知识库的桌面应用。",
                      "primary_lang": "TypeScript",
                      "clicks_total": 1188,
                      "comment_total": 2,
                      "updated_at": "2026-06-29T08:10:22"
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://abroad.hellogithub.com/v1/?sort_by=featured&tid=&page=1");
            assertThat(referer).isEqualTo("https://hellogithub.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "hellogithub-trending",
                        "HelloGitHub热门项目",
                        "json",
                        "https://hellogithub.com/",
                        """
                                {
                                  "apiUrl": "https://abroad.hellogithub.com/v1/?sort_by=featured&tid=&page=1",
                                  "sourceName": "HelloGitHub热门项目",
                                  "referer": "https://hellogithub.com/",
                                  "itemsPath": "data",
                                  "externalIdPath": "item_id",
                                  "titlePath": "title",
                                  "urlTemplate": "https://hellogithub.com/repository/{item_id}",
                                  "summaryPath": "summary",
                                  "imagePath": "author_avatar",
                                  "authorPath": "author",
                                  "hotPath": "clicks_total",
                                  "rawHeatTextPath": "clicks_total",
                                  "metricPaths": {
                                    "clicks": "clicks_total",
                                    "comments": "comment_total",
                                    "language": "primary_lang"
                                  },
                                  "publishedAtPath": "updated_at",
                                  "headers": {
                                    "User-Agent": "Mozilla/5.0",
                                    "Referer": "https://hellogithub.com/",
                                    "Accept-Language": "zh-CN,zh;q=0.9"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem row = result.getFirst();
        assertThat(row.source()).isEqualTo("HelloGitHub热门项目");
        assertThat(row.title()).isEqualTo("基于 Git 的本地 Markdown 知识库工具");
        assertThat(row.url()).isEqualTo("https://hellogithub.com/repository/683d339f133440e9b10e795e5be91b5f");
        assertThat(row.imageUrl()).isEqualTo("https://img.hellogithub.com/github_avatar/263141683.png");
        assertThat(row.description()).isEqualTo("这是一款用来管理 Markdown 知识库的桌面应用。");
        assertThat(row.externalId()).isEqualTo("683d339f133440e9b10e795e5be91b5f");
        assertThat(row.hot()).isEqualTo(1188D);
        assertThat(row.rawHeatText()).isEqualTo("1188");
        assertThat(row.metricJson()).isEqualTo("{\"clicks\":1188,\"comments\":2,\"language\":\"TypeScript\"}");
        assertThat(row.author()).isEqualTo("refactoringhq");
        assertThat(row.publishedAt()).isEqualTo("2026-06-29T00:10:22Z");
    }

    @Test
    void fetchesToutiaoHotBoardWithNestedImageAndRelativeUrl() {
        String body = """
                {
                  "data": [
                    {
                      "Title": "AI 应用公司集中发布新品",
                      "QueryWord": "AI 应用公司集中发布新品",
                      "Url": "/trending/754321?rank=1",
                      "HotValue": 456789,
                      "Image": {
                        "url": "https://p3-sign.toutiaoimg.com/demo.jpg"
                      }
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://www.toutiao.com/hot-event/hot-board/?origin=toutiao_pc");
            assertThat(referer).isEqualTo("https://www.toutiao.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "toutiao-hot",
                        "今日头条热榜",
                        "json",
                        "https://www.toutiao.com/",
                        """
                                {
                                  "apiUrl": "https://www.toutiao.com/hot-event/hot-board/?origin=toutiao_pc",
                                  "sourceName": "今日头条热榜",
                                  "referer": "https://www.toutiao.com/",
                                  "itemsPath": "data",
                                  "titlePath": "Title|QueryWord",
                                  "urlPath": "Url",
                                  "summaryPath": "QueryWord|LabelDesc",
                                  "imagePath": "Image.url|LabelUri.url",
                                  "hotPath": "HotValue"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().source()).isEqualTo("今日头条热榜");
        assertThat(result.getFirst().title()).isEqualTo("AI 应用公司集中发布新品");
        assertThat(result.getFirst().url()).isEqualTo("https://www.toutiao.com/trending/754321?rank=1");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://p3-sign.toutiaoimg.com/demo.jpg");
        assertThat(result.getFirst().hot()).isEqualTo(456789D);
        assertThat(result.getFirst().description()).isEqualTo("AI 应用公司集中发布新品");
    }

    @Test
    void fetchesTiebaHotTopicListFromConfiguredJson() {
        String body = """
                {
                  "data": {
                    "bang_topic": {
                      "topic_list": [
                        {
                          "topic_id": 28355813,
                          "topic_name": "AI 应用进入内容创作工作流",
                          "topic_desc": "多个创作平台开始把选题、改写和发布串成完整链路。",
                          "abstract": "AI 内容工作流讨论升温",
                          "topic_pic": "https://tiebapic.baidu.com/forum/pic/item/demo.jpg",
                          "discuss_num": 2665770,
                          "idx_num": 1,
                          "create_time": 1782929841
                        }
                      ]
                    }
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://tieba.baidu.com/hottopic/browse/topicList");
            assertThat(referer).isEqualTo("https://tieba.baidu.com/hottopic/browse/topicList");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "tieba-hot",
                        "百度贴吧热议",
                        "json",
                        "https://tieba.baidu.com/",
                        """
                                {
                                  "apiUrl": "https://tieba.baidu.com/hottopic/browse/topicList",
                                  "sourceName": "百度贴吧热议",
                                  "referer": "https://tieba.baidu.com/hottopic/browse/topicList",
                                  "itemsPath": "data.bang_topic.topic_list",
                                  "titlePath": "topic_name",
                                  "urlTemplate": "https://tieba.baidu.com/hottopic/browse/hottopic?topic_id={topic_id}",
                                  "summaryPath": "topic_desc|abstract",
                                  "imagePath": "topic_pic|topic_avatar",
                                  "hotPath": "discuss_num|idx_num",
                                  "publishedAtPath": "create_time"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().source()).isEqualTo("百度贴吧热议");
        assertThat(result.getFirst().title()).isEqualTo("AI 应用进入内容创作工作流");
        assertThat(result.getFirst().url()).isEqualTo("https://tieba.baidu.com/hottopic/browse/hottopic?topic_id=28355813");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://tiebapic.baidu.com/forum/pic/item/demo.jpg");
        assertThat(result.getFirst().hot()).isEqualTo(2665770D);
        assertThat(result.getFirst().description()).isEqualTo("多个创作平台开始把选题、改写和发布串成完整链路。");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T18:17:21Z");
    }

    @Test
    void fetchesConfiguredJsonApiSourceWithSlashSeparatedChinaLocalMinuteTime() {
        String body = """
                {
                  "data": {
                    "page": {
                      "list": [
                        {
                          "alertid": "52232741600000_20260702033328",
                          "issuetime": "2026/07/02 03:33",
                          "title": "贵州省黔西南布依族苗族自治州册亨县气象台发布雷电黄色预警信号",
                          "url": "/publish/alarm/52232741600000_20260702033328.html",
                          "pic": "https://image.nmc.cn/assets/img/alarm/p0012003.png"
                        }
                      ]
                    }
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("http://www.nmc.cn/rest/findAlarm?pageNo=1&pageSize=20&signaltype=&signallevel=&province=");
            assertThat(referer).isEqualTo("http://nmc.cn/publish/alarm.html");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "nmc-weather-alarm",
                        "中央气象台全国气象预警",
                        "json",
                        "http://nmc.cn/publish/alarm.html",
                        """
                                {
                                  "apiUrl": "http://www.nmc.cn/rest/findAlarm?pageNo=1&pageSize=20&signaltype=&signallevel=&province=",
                                  "sourceName": "中央气象台全国气象预警",
                                  "itemsPath": "data.page.list",
                                  "titlePath": "title",
                                  "urlTemplate": "http://nmc.cn{url}",
                                  "summaryPath": "title",
                                  "imagePath": "pic",
                                  "publishedAtPath": "issuetime"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().title()).isEqualTo("贵州省黔西南布依族苗族自治州册亨县气象台发布雷电黄色预警信号");
        assertThat(result.getFirst().url()).isEqualTo("http://nmc.cn/publish/alarm/52232741600000_20260702033328.html");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://image.nmc.cn/assets/img/alarm/p0012003.png");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T19:33:00Z");
    }

    @Test
    void fetchesConfiguredJsonApiSourceWithCommonChinaLocalMinuteTimes() {
        String body = """
                {
                  "items": [
                    {
                      "title": "AI 创作平台发布行业报告",
                      "url": "https://example.com/a",
                      "published": "2026-07-01 18:43"
                    },
                    {
                      "title": "跨境电商工具更新",
                      "url": "https://example.com/b",
                      "published": "2026.07.01 19:05"
                    },
                    {
                      "title": "新能源车企公布交付数据",
                      "url": "https://example.com/c",
                      "published": "2026年7月1日 20:15"
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "example-news",
                        "示例资讯",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://example.com/api/news",
                                  "sourceName": "示例资讯",
                                  "itemsPath": "items",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "publishedAtPath": "published"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(3);
        assertThat(result.get(0).publishedAt()).isEqualTo("2026-07-01T10:43:00Z");
        assertThat(result.get(1).publishedAt()).isEqualTo("2026-07-01T11:05:00Z");
        assertThat(result.get(2).publishedAt()).isEqualTo("2026-07-01T12:15:00Z");
    }

    @Test
    void fetchesConfiguredJsonApiSourceWithCompactChinaLocalTimes() {
        String body = """
                {
                  "items": [
                    {
                      "title": "AI 创作平台更新趋势榜",
                      "url": "https://example.com/a",
                      "published": "20260701143000"
                    },
                    {
                      "title": "跨境电商平台调整商家工具",
                      "url": "https://example.com/b",
                      "published": "202607011431"
                    },
                    {
                      "title": "新能源车企披露月度交付数据",
                      "url": "https://example.com/c",
                      "published": "20260701"
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "compact-time-news",
                        "紧凑时间资讯",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://example.com/api/news",
                                  "sourceName": "紧凑时间资讯",
                                  "itemsPath": "items",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "publishedAtPath": "published"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(3);
        assertThat(result.get(0).publishedAt()).isEqualTo("2026-07-01T06:30:00Z");
        assertThat(result.get(1).publishedAt()).isEqualTo("2026-07-01T06:31:00Z");
        assertThat(result.get(2).publishedAt()).isEqualTo("2026-07-01T00:00:00Z");
    }

    @Test
    void fetchesConfiguredJsonApiSourceWithFallbackJsonTitlePaths() {
        String body = """
                {
                  "data": {
                    "items": [
                      {
                        "title": "",
                        "content_text": "现货黄金站上4080美元/盎司，日内涨1.88%。",
                        "uri": "https://wallstreetcn.com/livenews/3127462",
                        "score": 2,
                        "display_time": 1782913329
                      },
                      {
                        "title": "下周一A股将告别5%涨跌停板",
                        "content_text": "主板风险警示股票的涨跌幅限制比例将调整为10%。",
                        "uri": "https://wallstreetcn.com/livenews/3127461",
                        "score": 1,
                        "display_time": 1782913271
                      }
                    ]
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://api-one.wallstcn.com/apiv1/content/lives?channel=global-channel&limit=30");
            assertThat(referer).isEqualTo("https://wallstreetcn.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "wallstreetcn-quick",
                        "华尔街见闻快讯",
                        "json",
                        "https://wallstreetcn.com/",
                        """
                                {
                                  "apiUrl": "https://api-one.wallstcn.com/apiv1/content/lives?channel=global-channel&limit=30",
                                  "sourceName": "华尔街见闻快讯",
                                  "itemsPath": "data.items",
                                  "titlePath": "title|content_text",
                                  "urlPath": "uri",
                                  "summaryPath": "content_text",
                                  "hotPath": "score",
                                  "publishedAtPath": "display_time"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().title()).isEqualTo("现货黄金站上4080美元/盎司，日内涨1.88%。");
        assertThat(result.getFirst().url()).isEqualTo("https://wallstreetcn.com/livenews/3127462");
        assertThat(result.getFirst().hot()).isEqualTo(2D);
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T13:42:09Z");
        assertThat(result.get(1).title()).isEqualTo("下周一A股将告别5%涨跌停板");
    }

    @Test
    void fetchesClsTelegraphWithSignedQueryParams() {
        String body = """
                {
                  "data": {
                    "roll_data": [
                      {
                        "id": 701,
                        "title": "",
                        "brief": "AI 创新药板块午后继续拉升，多家上市公司回应管线进展。",
                        "shareurl": "https://www.cls.cn/share/article/701",
                        "ctime": 1782916800,
                        "is_ad": 0
                      },
                      {
                        "id": 702,
                        "title": "广告条目不应进入财联社电报",
                        "brief": "广告内容",
                        "shareurl": "https://www.cls.cn/share/article/702",
                        "ctime": 1782916700,
                        "is_ad": 1
                      },
                      {
                        "id": 703,
                        "title": "机器人产业链订单增长",
                        "brief": "多家公司披露机器人零部件订单。",
                        "shareurl": "https://www.cls.cn/share/article/703",
                        "ctime": 1782916600,
                        "is_ad": 0
                      }
                    ]
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            URI uri = URI.create(url);
            Map<String, String> query = queryParams(uri);
            assertThat(uri.getScheme() + "://" + uri.getHost() + uri.getPath()).isEqualTo("https://www.cls.cn/v1/roll/get_roll_list");
            assertThat(referer).isEqualTo("https://www.cls.cn/telegraph");
            assertThat(query).containsEntry("appName", "CailianpressWeb");
            assertThat(query).containsEntry("os", "web");
            assertThat(query).containsEntry("sv", "7.7.5");
            assertThat(query).containsEntry("refresh_type", "1");
            assertThat(query).containsEntry("rn", "30");
            assertThat(query.get("last_time")).matches("\\d{10}");
            assertThat(query.get("sign")).isEqualTo(clsSign(query));
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "cls-telegraph",
                        "财联社电报",
                        "json",
                        "https://www.cls.cn/",
                        """
                                {
                                  "apiUrl": "https://www.cls.cn/v1/roll/get_roll_list",
                                  "sourceName": "财联社电报",
                                  "referer": "https://www.cls.cn/telegraph",
                                  "signatureType": "cls",
                                  "queryParams": {
                                    "refresh_type": "1",
                                    "rn": "30",
                                    "last_time": "{nowSeconds}"
                                  },
                                  "itemsPath": "data.roll_data",
                                  "titlePath": "title|brief",
                                  "urlTemplate": "https://www.cls.cn/detail/{id}",
                                  "summaryPath": "brief",
                                  "hotPath": "id",
                                  "publishedAtPath": "ctime",
                                  "excludeRules": [
                                    {"path": "is_ad", "equals": "1"}
                                  ],
                                  "headers": {
                                    "Referer": "https://www.cls.cn/telegraph",
                                    "Accept-Language": "zh-CN,zh;q=0.9"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().source()).isEqualTo("财联社电报");
        assertThat(result.getFirst().title()).isEqualTo("AI 创新药板块午后继续拉升，多家上市公司回应管线进展。");
        assertThat(result.getFirst().url()).isEqualTo("https://www.cls.cn/detail/701");
        assertThat(result.getFirst().description()).isEqualTo("AI 创新药板块午后继续拉升，多家上市公司回应管线进展。");
        assertThat(result.getFirst().hot()).isEqualTo(701D);
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T14:40:00Z");
        assertThat(result.get(1).title()).isEqualTo("机器人产业链订单增长");
    }

    @Test
    void fetchesConfiguredWallstreetcnNewsAndHotSourcesWithExcludeRules() {
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            if (url.contains("information-flow")) {
                return """
                        {
                          "data": {
                            "items": [
                              {
                                "resource_type": "article",
                                "resource": {
                                  "id": 501,
                                  "title": "AI 交易系统正在重塑华尔街风控流程",
                                  "content_short": "投行开始把实时模型接入交易风控和合规提醒。",
                                  "uri": "https://wallstreetcn.com/articles/501",
                                  "display_time": 1782913600,
                                  "type": "article"
                                }
                              },
                              {
                                "resource_type": "ad",
                                "resource": {
                                  "id": 502,
                                  "title": "广告位不应进入热点",
                                  "content_short": "这是一条广告。",
                                  "uri": "https://wallstreetcn.com/articles/ad",
                                  "display_time": 1782913500,
                                  "type": "article"
                                }
                              },
                              {
                                "resource_type": "theme",
                                "resource": {
                                  "id": 503,
                                  "title": "专题聚合不应进入热点",
                                  "content_short": "这是一条专题聚合。",
                                  "uri": "https://wallstreetcn.com/themes/503",
                                  "display_time": 1782913400,
                                  "type": "article"
                                }
                              },
                              {
                                "resource_type": "article",
                                "resource": {
                                  "id": 504,
                                  "title": "Live 资源不应进入新闻流",
                                  "content_short": "这是一条 live 资源。",
                                  "uri": "https://wallstreetcn.com/livenews/504",
                                  "display_time": 1782913300,
                                  "type": "live"
                                }
                              }
                            ]
                          }
                        }
                        """;
            }
            return """
                    {
                      "data": {
                        "day_items": [
                          {
                            "id": 601,
                            "title": "美股 AI 应用股集体走强",
                            "content_short": "AI 应用商业化继续成为市场主线。",
                            "uri": "https://wallstreetcn.com/articles/601",
                            "display_time": 1782913200
                          },
                          {
                            "id": 602,
                            "title": "黄金价格刷新日内高位",
                            "content_short": "避险需求推动贵金属走强。",
                            "uri": "https://wallstreetcn.com/articles/602",
                            "display_time": 1782913100
                          }
                        ]
                      }
                    }
                    """;
        });

        List<HotspotFetchedItem> news = fetchItems(service, new HotspotFetchChannelDTO(
                        "wallstreetcn-news",
                        "华尔街见闻新闻",
                        "json",
                        "https://wallstreetcn.com/",
                        """
                                {
                                  "apiUrl": "https://api-one.wallstcn.com/apiv1/content/information-flow?channel=global-channel&accept=article&limit=30",
                                  "sourceName": "华尔街见闻新闻",
                                  "itemsPath": "data.items",
                                  "titlePath": "resource.title|resource.content_short",
                                  "urlPath": "resource.uri",
                                  "summaryPath": "resource.content_short|resource.content_text",
                                  "publishedAtPath": "resource.display_time",
                                  "excludeRules": [
                                    {"path": "resource_type", "equals": "ad"},
                                    {"path": "resource_type", "equals": "theme"},
                                    {"path": "resource.type", "equals": "live"}
                                  ]
                                }
                                """
                ),
                10
        );
        List<HotspotFetchedItem> hot = fetchItems(service, new HotspotFetchChannelDTO(
                        "wallstreetcn-hot",
                        "华尔街见闻热门",
                        "json",
                        "https://wallstreetcn.com/",
                        """
                                {
                                  "apiUrl": "https://api-one.wallstcn.com/apiv1/content/articles/hot?period=all",
                                  "sourceName": "华尔街见闻热门",
                                  "itemsPath": "data.day_items",
                                  "titlePath": "title|content_short",
                                  "urlPath": "uri",
                                  "summaryPath": "content_short|content_text",
                                  "publishedAtPath": "display_time"
                                }
                                """
                ),
                10
        );

        assertThat(news).hasSize(1);
        assertThat(news.getFirst().title()).isEqualTo("AI 交易系统正在重塑华尔街风控流程");
        assertThat(news.getFirst().description()).isEqualTo("投行开始把实时模型接入交易风控和合规提醒。");
        assertThat(news.getFirst().url()).isEqualTo("https://wallstreetcn.com/articles/501");
        assertThat(news.getFirst().publishedAt()).isEqualTo("2026-07-01T13:46:40Z");

        assertThat(hot).hasSize(2);
        assertThat(hot.getFirst().title()).isEqualTo("美股 AI 应用股集体走强");
        assertThat(hot.getFirst().url()).isEqualTo("https://wallstreetcn.com/articles/601");
        assertThat(hot.get(1).title()).isEqualTo("黄金价格刷新日内高位");
    }

    @Test
    void fetchesConfiguredJsonApiSourceWithRegexCleanup() {
        String body = """
                {
                  "status": 200,
                  "data": [
                    {
                      "id": "019f1dc0-efd0",
                      "time": "2026-07-01T12:56:51.000Z",
                      "important": 1,
                      "data": {
                        "title": "",
                        "content": "【Meta plans cloud unit to sell surplus AI compute and model access】Meta Platforms is planning a cloud infrastructure business to sell access to AI compute and models.",
                        "pic": "https://img.example.com/meta-cloud.jpg"
                      }
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "mktnews-flash",
                        "MKTNews",
                        "json",
                        "https://mktnews.net/",
                        """
                                {
                                  "apiUrl": "https://api.mktnews.net/api/flash?type=0&limit=50",
                                  "sourceName": "MKTNews",
                                  "itemsPath": "data",
                                  "titlePath": "data.content",
                                  "titleRegex": "^【([^】]+)】",
                                  "urlTemplate": "https://mktnews.net/flashDetail.html?id={id}",
                                  "summaryPath": "data.content",
                                  "summaryRegex": "^【[^】]+】\\\\s*(.*)$",
                                  "imagePath": "data.pic",
                                  "hotPath": "important",
                                  "publishedAtPath": "time"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().title()).isEqualTo("Meta plans cloud unit to sell surplus AI compute and model access");
        assertThat(result.getFirst().description()).isEqualTo("Meta Platforms is planning a cloud infrastructure business to sell access to AI compute and models.");
        assertThat(result.getFirst().url()).isEqualTo("https://mktnews.net/flashDetail.html?id=019f1dc0-efd0");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://img.example.com/meta-cloud.jpg");
        assertThat(result.getFirst().hot()).isEqualTo(1D);
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T12:56:51Z");
    }

    @Test
    void configuredJsonSummaryFallsBackToTitleWhenRegexLeavesBlank() {
        String body = """
                {
                  "status": 200,
                  "data": [
                    {
                      "id": "019f1d55-f5da",
                      "time": "2026-07-01T11:00:00.000Z",
                      "important": 0,
                      "data": {
                        "content": "【MBA Mortgage Applications Composite Index (Jun.26)】"
                      }
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "mktnews-flash",
                        "MKTNews",
                        "json",
                        "https://mktnews.net/",
                        """
                                {
                                  "apiUrl": "https://api.mktnews.net/api/flash?type=0&limit=50",
                                  "sourceName": "MKTNews",
                                  "itemsPath": "data",
                                  "titlePath": "data.content",
                                  "titleRegex": "^【([^】]+)】",
                                  "urlTemplate": "https://mktnews.net/flashDetail.html?id={id}",
                                  "summaryPath": "data.content",
                                  "summaryRegex": "^【[^】]+】\\\\s*(.*)$",
                                  "hotPath": "important",
                                  "publishedAtPath": "time"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().title()).isEqualTo("MBA Mortgage Applications Composite Index (Jun.26)");
        assertThat(result.getFirst().description()).isEqualTo("MBA Mortgage Applications Composite Index (Jun.26)");
    }

    @Test
    void configuredJsonResolvesRelativeUrlsAndChinaLocalIsoTime() {
        String body = """
                [
                  {
                    "NewsTitle": "一财社论：国内AI企业需要新增长叙事",
                    "url": "/news/103256092.html",
                    "NewsNotes": "AI企业需要从模型能力转向商业化增长。",
                    "originPic": "https://imgcdn.yicai.com/demo.jpg",
                    "NewsHot": 4919,
                    "CreateDate": "2026-07-01T21:33:00"
                  }
                ]
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "yicai-headline",
                        "第一财经",
                        "json",
                        "https://www.yicai.com/",
                        """
                                {
                                  "apiUrl": "https://www.yicai.com/api/ajax/getlistbycid?cid=48&type=1&page=1&pagesize=30",
                                  "sourceName": "第一财经",
                                  "itemsPath": "",
                                  "titlePath": "NewsTitle",
                                  "urlPath": "url",
                                  "summaryPath": "NewsNotes|NewsSource",
                                  "imagePath": "originPic|NewsThumbs",
                                  "hotPath": "NewsHot",
                                  "publishedAtPath": "CreateDate"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().title()).isEqualTo("一财社论：国内AI企业需要新增长叙事");
        assertThat(result.getFirst().url()).isEqualTo("https://www.yicai.com/news/103256092.html");
        assertThat(result.getFirst().description()).isEqualTo("AI企业需要从模型能力转向商业化增长。");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://imgcdn.yicai.com/demo.jpg");
        assertThat(result.getFirst().hot()).isEqualTo(4919D);
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T13:33:00Z");
    }

    @Test
    void fetchesConfiguredTonghuashunFinanceJsonSource() {
        String body = """
                {
                  "data": {
                    "list": [
                      {
                        "title": "A股午后反弹，AI应用方向活跃",
                        "digest": "券商和AI应用板块带动市场情绪修复。",
                        "url": "https://news.10jqka.com.cn/20260701/c660001.shtml",
                        "picUrl": "https://i.thsi.cn/demo.jpg",
                        "seq": 1188,
                        "ctime": 1782835279,
                        "source": "同花顺财经"
                      }
                    ]
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://news.10jqka.com.cn/tapp/news/push/stock?page=1");
            assertThat(referer).isEqualTo("https://news.10jqka.com.cn/realtimenews.html");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "tonghuashun-finance",
                        "同花顺财经",
                        "json",
                        "https://www.10jqka.com.cn/",
                        """
                                {
                                  "apiUrl": "https://news.10jqka.com.cn/tapp/news/push/stock",
                                  "sourceName": "同花顺财经",
                                  "referer": "https://news.10jqka.com.cn/realtimenews.html",
                                  "queryParams": {"page": "1"},
                                  "itemsPath": "data.list",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "summaryPath": "digest|summary",
                                  "imagePath": "picUrl",
                                  "hotPath": "readAmount|seq",
                                  "publishedAtPath": "ctime"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().source()).isEqualTo("同花顺财经");
        assertThat(result.getFirst().title()).isEqualTo("A股午后反弹，AI应用方向活跃");
        assertThat(result.getFirst().url()).isEqualTo("https://news.10jqka.com.cn/20260701/c660001.shtml");
        assertThat(result.getFirst().description()).isEqualTo("券商和AI应用板块带动市场情绪修复。");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://i.thsi.cn/demo.jpg");
        assertThat(result.getFirst().hot()).isEqualTo(1188D);
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-06-30T16:01:19Z");
    }

    @Test
    void fetchesConfiguredJsonApiSourceWrappedInJavascriptAssignment() {
        String body = """
                var newest = [
                  {
                    "id": "20260701001",
                    "time": "2026-07-01 14:30:00",
                    "important": 1,
                    "data": {
                      "title": "",
                      "content": "【金十独家整理】AI 算力板块午后快速拉升，机构称国产芯片需求继续释放。",
                      "pic": "https://img.jin10.com/demo.jpg"
                    },
                    "channel": [1, 2]
                  },
                  {
                    "id": "20260701002",
                    "time": "2026-07-01 14:29:00",
                    "important": 0,
                    "data": {
                      "content": "该条为过滤频道",
                      "pic": "https://img.jin10.com/skip.jpg"
                    },
                    "channel": [5]
                  }
                ];
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).startsWith("https://www.jin10.com/flash_newest.js?t=");
            assertThat(url).doesNotContain("{nowMillis}");
            assertThat(url.substring(url.indexOf("t=") + 2)).matches("\\d{13}");
            assertThat(referer).isEqualTo("https://www.jin10.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "jin10-news",
                        "金十数据",
                        "json",
                        "https://www.jin10.com/",
                        """
                                {
                                  "apiUrl": "https://www.jin10.com/flash_newest.js?t={nowMillis}",
                                  "sourceName": "金十数据",
                                  "bodyPrefixRegex": "^\\\\s*var\\\\s+newest\\\\s*=\\\\s*",
                                  "bodySuffixRegex": ";\\\\s*$",
                                  "itemsPath": "",
                                  "titlePath": "data.title|data.content",
                                  "titleRegex": "^【([^】]+)】",
                                  "urlTemplate": "https://flash.jin10.com/detail/{id}",
                                  "summaryPath": "data.content",
                                  "summaryRegex": "^【[^】]+】\\\\s*(.*)$",
                                  "imagePath": "data.pic",
                                  "hotPath": "important",
                                  "publishedAtPath": "time",
                                  "excludePath": "channel",
                                  "excludeContains": "5"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().title()).isEqualTo("金十独家整理");
        assertThat(result.getFirst().description()).isEqualTo("AI 算力板块午后快速拉升，机构称国产芯片需求继续释放。");
        assertThat(result.getFirst().url()).isEqualTo("https://flash.jin10.com/detail/20260701001");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://img.jin10.com/demo.jpg");
        assertThat(result.getFirst().hot()).isEqualTo(1D);
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T06:30:00Z");
    }

    @Test
    void fetchesConfiguredJsonApiSourceWithTodayDateQueryParamAndJavascriptAssignment() {
        String body = """
                var data = {
                  "data": [
                    {
                      "title": "Meta股价飙升8%，公司进军云业务以出售闲置AI算力",
                      "media": "环球市场播报",
                      "url": "https://finance.sina.com.cn/stock/usstock/c/2026-07-01/doc-demo.shtml",
                      "time": "Wed, 01 Jul 2026 22:53:20 +0800"
                    }
                  ]
                };
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            URI uri = URI.create(url);
            Map<String, String> query = queryParams(uri);
            assertThat(uri.getScheme() + "://" + uri.getHost() + uri.getPath()).isEqualTo("https://top.news.sina.com.cn/ws/GetTopDataList.php");
            assertThat(query).containsEntry("top_type", "day");
            assertThat(query).containsEntry("top_cat", "www_www_all_suda_suda");
            assertThat(query).containsEntry("top_show_num", "50");
            assertThat(query.get("top_time")).matches("\\d{8}");
            assertThat(url).doesNotContain("{todayYmd}");
            assertThat(referer).isEqualTo("https://news.sina.com.cn/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "sina-news-hot",
                        "新浪新闻",
                        "json",
                        "https://news.sina.com.cn/",
                        """
                                {
                                  "apiUrl": "https://top.news.sina.com.cn/ws/GetTopDataList.php",
                                  "sourceName": "新浪新闻",
                                  "referer": "https://news.sina.com.cn/",
                                  "queryParams": {
                                    "top_type": "day",
                                    "top_cat": "www_www_all_suda_suda",
                                    "top_time": "{todayYmd}",
                                    "top_show_num": "50"
                                  },
                                  "bodyPrefixRegex": "^\\\\s*var\\\\s+data\\\\s*=\\\\s*",
                                  "bodySuffixRegex": ";\\\\s*$",
                                  "itemsPath": "data",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "summaryPath": "media",
                                  "publishedAtPath": "time",
                                  "headers": {
                                    "Referer": "https://news.sina.com.cn/",
                                    "Accept-Language": "zh-CN,zh;q=0.9"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().source()).isEqualTo("新浪新闻");
        assertThat(result.getFirst().title()).isEqualTo("Meta股价飙升8%，公司进军云业务以出售闲置AI算力");
        assertThat(result.getFirst().url()).isEqualTo("https://finance.sina.com.cn/stock/usstock/c/2026-07-01/doc-demo.shtml");
        assertThat(result.getFirst().description()).isEqualTo("环球市场播报");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T14:53:20Z");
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
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "http://127.0.0.1:1/hot",
                                  "sourceName": "Private JSON",
                                  "itemsPath": "items",
                                  "titlePath": "title",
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
            HotspotFetchResult result = service.fetchBridgeFeed(new HotspotFetchChannelDTO(
                    "trusted-rsshub",
                    "Trusted RSSHub",
                    "rss",
                    "https://example.com/",
                    """
                            {
                              "providerType":"rsshub",
                              "bridgeType":"rsshub",
                              "bridgeBaseUrl":"%s",
                              "feedUrl":"%s/github/trending/daily",
                              "route":"/github/trending/daily"
                            }
                            """.formatted(origin, origin),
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
    void trustedProviderRedirectToPublicOriginUsesConfiguredProxy() throws Exception {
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
            HotspotFetchResult result = service.fetchFeed(new HotspotFetchChannelDTO(
                    "trusted-redirect-feed",
                    "Trusted Redirect Feed",
                    "rss",
                    origin,
                    "{\"feedUrl\":\"" + origin + "/redirect\"}",
                    "",
                    origin
            ), 5);

            assertThat(result.items()).singleElement()
                    .satisfies(item -> assertThat(item.title()).isEqualTo("Redirected proxy feed"));
            assertThat(providerHits).hasValue(1);
            assertThat(proxyHits).hasValue(1);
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
                          "bridgeType":"rsshub",
                          "bridgeBaseUrl":"http://127.0.0.1:1",
                          "feedUrl":"http://127.0.0.1:1/github/trending/daily",
                          "route":"/github/trending/daily"
                        }
                        """
        );

        assertThatThrownBy(() -> service.fetchBridgeFeed(channel, 5))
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
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "http://198.18.1.11:1/hot",
                                  "sourceName": "Direct Fake IP",
                                  "itemsPath": "items",
                                  "titlePath": "title",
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
                    {"items":[{"title":"Header aware API source","url":"https://example.com/header-source"}]}
                    """.getBytes();
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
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
                            "json",
                            "https://example.com/",
                            """
                                    {
                                      "apiUrl": "%s",
                                      "sourceName": "Example Headers JSON",
                                      "itemsPath": "items",
                                      "titlePath": "title",
                                      "urlPath": "url",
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
                            "json",
                            "https://example.com/",
                            """
                                    {
                                      "apiUrl": "%s",
                                      "sourceName": "Limited JSON",
                                      "itemsPath": "items",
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
                            "json",
                            "https://example.com/",
                            """
                                    {
                                      "apiUrl": "%s",
                                      "sourceName": "Failed JSON",
                                      "itemsPath": "items",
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
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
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
                            "json",
                            "https://example.com/",
                            """
                                    {
                                      "apiUrl": "%s",
                                      "sourceName": "Huge JSON",
                                      "itemsPath": "items",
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
                            "json",
                            "https://example.com/",
                            """
                                    {
                                      "apiUrl": "%s",
                                      "sourceName": "Example Private Headers JSON",
                                      "itemsPath": "items",
                                      "titlePath": "title",
                                      "urlPath": "url",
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
    void fetchesConfiguredJsonApiSourceWithPostJsonBody() throws Exception {
        AtomicReference<String> requestMethod = new AtomicReference<>("");
        AtomicReference<String> contentType = new AtomicReference<>("");
        AtomicReference<String> requestBody = new AtomicReference<>("");
        HttpServer server = createLoopbackServer();
        server.createContext("/rank/hot", exchange -> {
            requestMethod.set(exchange.getRequestMethod());
            contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = """
                    {"data":{"items":[{"title":"36Kr POST rank item","url":"https://36kr.com/p/1","hot":128}]}}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/rank/hot";
            HotspotFetchClient service = new HotspotFetchClient(true);

            List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                            "kr36-post-hot",
                            "36氪热榜",
                            "json",
                            "https://36kr.com/",
                            """
                                    {
                                      "apiUrl": "%s",
                                      "sourceName": "36氪热榜",
                                      "method": "POST",
                                      "body": {
                                        "partner_id": "wap",
                                        "param": {
                                          "siteId": 1,
                                          "platformId": 2
                                        },
                                        "timestamp": 1783000000000
                                      },
                                      "itemsPath": "data.items",
                                      "titlePath": "title",
                                      "urlPath": "url",
                                      "hotPath": "hot"
                                    }
                                    """.formatted(url)
                    ),
                    5
            );

            assertThat(result).hasSize(1);
            assertThat(result.getFirst().title()).isEqualTo("36Kr POST rank item");
            assertThat(result.getFirst().hot()).isEqualTo(128D);
            assertThat(requestMethod.get()).isEqualTo("POST");
            assertThat(contentType.get()).startsWith("application/json");
            assertThat(requestBody.get()).contains("\"partner_id\":\"wap\"");
            assertThat(requestBody.get()).contains("\"siteId\":1");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rejectsConfiguredJsonApiSourceWithSensitivePostBodyBeforeRequest() {
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> """
                {"items":[{"title":"Should not be requested","url":"https://example.com/should-not-request"}]}
                """);

        assertThatThrownBy(() -> fetchItems(service, new HotspotFetchChannelDTO(
                        "private-json-body",
                        "Private JSON Body",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://example.com/private-json",
                                  "sourceName": "Private JSON Body",
                                  "method": "POST",
                                  "jsonBody": {
                                    "accessToken": "private-token"
                                  },
                                  "itemsPath": "items",
                                  "titlePath": "title",
                                  "urlPath": "url"
                                }
                                """
                ),
                5
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.REQUEST_BODY_INVALID.getCode());

        assertThatThrownBy(() -> fetchItems(service, new HotspotFetchChannelDTO(
                        "private-form-body",
                        "Private Form Body",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://example.com/private-form",
                                  "sourceName": "Private Form Body",
                                  "method": "POST",
                                  "formBody": {
                                    "cookie": "sid=private"
                                  },
                                  "itemsPath": "items",
                                  "titlePath": "title",
                                  "urlPath": "url"
                                }
                                """
                ),
                5
        ))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.REQUEST_BODY_INVALID.getCode());

        assertThatThrownBy(() -> fetchItems(service, new HotspotFetchChannelDTO(
                        "private-text-body",
                        "Private Text Body",
                        "json",
                        "https://example.com/",
                        """
                                {
                                  "apiUrl": "https://example.com/private-text",
                                  "sourceName": "Private Text Body",
                                  "method": "POST",
                                  "body": "authorization=Bearer private-token",
                                  "itemsPath": "items",
                                  "titlePath": "title",
                                  "urlPath": "url"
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
    void fetchesKr36RankHotFromConfiguredPostJsonApiSource() {
        String body = """
                {
                  "code": 0,
                  "data": {
                    "hotRankList": [
                      {
                        "itemId": "3373208739848964",
                        "publishTime": "2026-07-02 10:05:00",
                        "templateMaterial": {
                          "widgetTitle": "AI 应用公司开始重构内容团队协作方式",
                          "summary": "从选题、资料整理到分发，内容团队正在使用 AI 工具形成新的协作链路。",
                          "widgetImage": "https://img.36krcdn.com/20260702/ai-content.jpg",
                          "authorName": "36氪产业组",
                          "statRead": "12.4万",
                          "statCollect": "368",
                          "statComment": "42",
                          "statPraise": "910"
                        }
                      }
                    ]
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://gateway.36kr.com/api/mis/nav/home/nav/rank/hot");
            assertThat(referer).isEqualTo("https://m.36kr.com/hot-list-m");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "kr36-rank-hot",
                        "36氪人气榜",
                        "json",
                        "https://m.36kr.com/hot-list-m",
                        """
                                {
                                  "apiUrl": "https://gateway.36kr.com/api/mis/nav/home/nav/rank/hot",
                                  "sourceName": "36氪人气榜",
                                  "method": "POST",
                                  "contentType": "application/json; charset=utf-8",
                                  "body": {
                                    "partner_id": "wap",
                                    "param": {
                                      "siteId": 1,
                                      "platformId": 2
                                    },
                                    "timestamp": "{nowMillis}"
                                  },
                                  "itemsPath": "data.hotRankList",
                                  "externalIdPath": "itemId",
                                  "titlePath": "templateMaterial.widgetTitle|title",
                                  "urlTemplate": "https://www.36kr.com/p/{itemId}",
                                  "summaryPath": "templateMaterial.summary|summary",
                                  "imagePath": "templateMaterial.widgetImage",
                                  "authorPath": "templateMaterial.authorName|authorName",
                                  "hotPath": "templateMaterial.statRead|templateMaterial.statCollect|statRead",
                                  "rawHeatTextPath": "templateMaterial.statRead|templateMaterial.statCollect|statRead",
                                  "metricPaths": {
                                    "reads": "templateMaterial.statRead",
                                    "collects": "templateMaterial.statCollect",
                                    "comments": "templateMaterial.statComment",
                                    "likes": "templateMaterial.statPraise"
                                  },
                                  "publishedAtPath": "publishTime",
                                  "headers": {
                                    "Origin": "https://m.36kr.com",
                                    "Referer": "https://m.36kr.com/hot-list-m",
                                    "Accept-Language": "zh-CN,zh;q=0.9"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem item = result.getFirst();
        assertThat(item.source()).isEqualTo("36氪人气榜");
        assertThat(item.externalId()).isEqualTo("3373208739848964");
        assertThat(item.title()).isEqualTo("AI 应用公司开始重构内容团队协作方式");
        assertThat(item.url()).isEqualTo("https://www.36kr.com/p/3373208739848964");
        assertThat(item.imageUrl()).isEqualTo("https://img.36krcdn.com/20260702/ai-content.jpg");
        assertThat(item.description()).isEqualTo("从选题、资料整理到分发，内容团队正在使用 AI 工具形成新的协作链路。");
        assertThat(item.author()).isEqualTo("36氪产业组");
        assertThat(item.hot()).isEqualTo(124000D);
        assertThat(item.rawHeatText()).isEqualTo("12.4万");
        assertThat(item.metricJson()).contains(
                "\"reads\":124000",
                "\"collects\":368",
                "\"comments\":42",
                "\"likes\":910");
        assertThat(item.publishedAt()).isEqualTo("2026-07-02T02:05:00Z");
    }

    @Test
    void fetchesJuejinHotArticlesFromConfiguredJsonApiSource() {
        String body = """
                {
                  "err_no": 0,
                  "data": [
                    {
                      "content": {
                        "content_id": "7387423973042780201",
                        "title": "从热点选题到文章草稿：内容工具的新工作流"
                      },
                      "author": {
                        "name": "掘金内容团队"
                      },
                      "content_counter": {
                        "view": 32018,
                        "digg": 845,
                        "comment_count": 96,
                        "collect": 188,
                        "hot_rank": 9821
                      }
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://api.juejin.cn/content_api/v1/content/article_rank?category_id=1&type=hot&spider=0");
            assertThat(referer).isEqualTo("https://juejin.cn/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "juejin-hot",
                        "稀土掘金",
                        "json",
                        "https://juejin.cn/",
                        """
                                {
                                  "apiUrl": "https://api.juejin.cn/content_api/v1/content/article_rank?category_id=1&type=hot&spider=0",
                                  "sourceName": "稀土掘金",
                                  "itemsPath": "data",
                                  "externalIdPath": "content.content_id",
                                  "titlePath": "content.title",
                                  "urlTemplate": "https://juejin.cn/post/{content.content_id}",
                                  "summaryPath": "author.name",
                                  "authorPath": "author.name",
                                  "hotPath": "content_counter.hot_rank",
                                  "rawHeatTextPath": "content_counter.hot_rank",
                                  "metricPaths": {
                                    "views": "content_counter.view",
                                    "likes": "content_counter.digg",
                                    "comments": "content_counter.comment_count",
                                    "collects": "content_counter.collect",
                                    "hotRank": "content_counter.hot_rank"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem item = result.getFirst();
        assertThat(item.source()).isEqualTo("稀土掘金");
        assertThat(item.externalId()).isEqualTo("7387423973042780201");
        assertThat(item.title()).isEqualTo("从热点选题到文章草稿：内容工具的新工作流");
        assertThat(item.url()).isEqualTo("https://juejin.cn/post/7387423973042780201");
        assertThat(item.description()).isEqualTo("掘金内容团队");
        assertThat(item.author()).isEqualTo("掘金内容团队");
        assertThat(item.hot()).isEqualTo(9821D);
        assertThat(item.rawHeatText()).isEqualTo("9821");
        assertThat(item.metricJson()).contains(
                "\"views\":32018",
                "\"likes\":845",
                "\"comments\":96",
                "\"collects\":188",
                "\"hotRank\":9821");
        assertThat(item.rankNo()).isEqualTo(1);
    }

    @Test
    void fetchesSspaiRankArticlesFromConfiguredJsonApiSource() {
        String body = """
                {
                  "error": 0,
                  "msg": "",
                  "data": [
                    {
                      "id": 111562,
                      "title": "本周看什么 | 最近值得一看的 10 部作品",
                      "banner": "2026/6/26/article/8e3d4b8f-b3e0-e119-2278-cca400e20901.png",
                      "summary": "本周新预告《克拉拉与太阳》首支预告发布。",
                      "comment_count": 6,
                      "like_count": 21,
                      "released_time": 1782468998,
                      "author": {
                        "nickname": "少数派编辑部"
                      }
                    }
                  ],
                  "total": 5266
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://sspai.com/api/v1/article/tag/page/get?limit=40&tag=%E7%83%AD%E9%97%A8%E6%96%87%E7%AB%A0");
            assertThat(referer).isEqualTo("https://sspai.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "sspai-rank",
                        "少数派",
                        "json",
                        "https://sspai.com/",
                        """
                                {
                                  "apiUrl": "https://sspai.com/api/v1/article/tag/page/get?limit=40&tag=%E7%83%AD%E9%97%A8%E6%96%87%E7%AB%A0",
                                  "sourceName": "少数派",
                                  "referer": "https://sspai.com/",
                                  "itemsPath": "data",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlTemplate": "https://sspai.com/post/{id}",
                                  "summaryPath": "summary",
                                  "imageUrlTemplate": "https://cdnfile.sspai.com/{banner}",
                                  "authorPath": "author.nickname",
                                  "hotPath": "like_count|comment_count",
                                  "rawHeatTextPath": "like_count",
                                  "metricPaths": {
                                    "likes": "like_count",
                                    "comments": "comment_count"
                                  },
                                  "publishedAtPath": "released_time",
                                  "headers": {
                                    "User-Agent": "Mozilla/5.0",
                                    "Referer": "https://sspai.com/",
                                    "Accept-Language": "zh-CN,zh;q=0.9"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem item = result.getFirst();
        assertThat(item.source()).isEqualTo("少数派");
        assertThat(item.externalId()).isEqualTo("111562");
        assertThat(item.title()).isEqualTo("本周看什么 | 最近值得一看的 10 部作品");
        assertThat(item.url()).isEqualTo("https://sspai.com/post/111562");
        assertThat(item.imageUrl()).isEqualTo("https://cdnfile.sspai.com/2026/6/26/article/8e3d4b8f-b3e0-e119-2278-cca400e20901.png");
        assertThat(item.description()).isEqualTo("本周新预告《克拉拉与太阳》首支预告发布。");
        assertThat(item.author()).isEqualTo("少数派编辑部");
        assertThat(item.hot()).isEqualTo(21D);
        assertThat(item.rawHeatText()).isEqualTo("21");
        assertThat(item.metricJson()).contains("\"likes\":21", "\"comments\":6");
        assertThat(item.rankNo()).isEqualTo(1);
        assertThat(item.publishedAt()).isEqualTo("2026-06-26T10:16:38Z");
    }

    @Test
    void fetchesYystvLatestArticlesFromConfiguredJsonApiSource() {
        java.time.Instant before = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
        String body = """
                {
                  "data": [
                    {
                      "id": "14108",
                      "cover": "https://alioss.yystv.cn/cover/21acd5cf18693abd558c671252840867.png",
                      "title": "再窥《猿公剑》：少年学剑术,凌轹白猿公",
                      "preface": "在中华剑术文脉里，白猿授剑是流传千载的经典传说。",
                      "author": "郝磅磅",
                      "createtime": "22小时前",
                      "agree_counter": "4",
                      "comment_counter": "1",
                      "board_data": {
                        "board": "业界",
                        "eboard": "industry"
                      },
                      "authorinfo": {
                        "name": "郝磅磅"
                      }
                    }
                  ],
                  "errorcode": "20200"
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://www.yystv.cn/home/get_home_docs_by_page");
            assertThat(referer).isEqualTo("https://www.yystv.cn/docs");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "yystv-latest",
                        "游研社",
                        "json",
                        "https://www.yystv.cn/docs",
                        """
                                {
                                  "apiUrl": "https://www.yystv.cn/home/get_home_docs_by_page",
                                  "sourceName": "游研社",
                                  "referer": "https://www.yystv.cn/docs",
                                  "itemsPath": "data",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlTemplate": "https://www.yystv.cn/p/{id}",
                                  "summaryPath": "preface",
                                  "imagePath": "cover",
                                  "authorPath": "authorinfo.name|author",
                                  "hotPath": "agree_counter|comment_counter",
                                  "rawHeatTextPath": "agree_counter",
                                  "metricPaths": {
                                    "likes": "agree_counter",
                                    "comments": "comment_counter",
                                    "board": "board_data.board"
                                  },
                                  "publishedAtPath": "createtime",
                                  "headers": {
                                    "User-Agent": "Mozilla/5.0",
                                    "Referer": "https://www.yystv.cn/docs",
                                    "Accept-Language": "zh-CN,zh;q=0.9"
                                  }
                                }
                                """
                ),
                5
        );
        java.time.Instant after = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MINUTES);

        assertThat(result).hasSize(1);
        HotspotFetchedItem item = result.getFirst();
        assertThat(item.source()).isEqualTo("游研社");
        assertThat(item.externalId()).isEqualTo("14108");
        assertThat(item.title()).isEqualTo("再窥《猿公剑》：少年学剑术,凌轹白猿公");
        assertThat(item.url()).isEqualTo("https://www.yystv.cn/p/14108");
        assertThat(item.description()).isEqualTo("在中华剑术文脉里，白猿授剑是流传千载的经典传说。");
        assertThat(item.imageUrl()).isEqualTo("https://alioss.yystv.cn/cover/21acd5cf18693abd558c671252840867.png");
        assertThat(item.author()).isEqualTo("郝磅磅");
        assertThat(item.hot()).isEqualTo(4D);
        assertThat(item.rawHeatText()).isEqualTo("4");
        assertThat(item.metricJson()).contains("\"likes\":4", "\"comments\":1", "\"board\":\"业界\"");
        assertThat(item.rankNo()).isEqualTo(1);
        assertThat(java.time.Instant.parse(item.publishedAt()))
                .isBetween(before.minus(java.time.Duration.ofHours(22)), after.minus(java.time.Duration.ofHours(22)));
    }

    @Test
    void fetchesDongqiudiHeadlineArticlesFromConfiguredJsonApiSource() {
        String body = """
                {
                  "articles": [
                    {
                      "id": 5989390,
                      "title": "世界杯午报：看我力挽狂澜！",
                      "description": "",
                      "comments_total": 34,
                      "share": "https://www.dongqiudi.com/article/5989390",
                      "url": "https://n.dongqiudi.com/webapp/news.html?articleId=5989390&from=tab_1",
                      "thumb": "https://bdimg7.qunliao.info/fastdfs8/M00/67/C1/280x210/crop/-/demo.jpg",
                      "created_at": "2026-07-02 12:36:45",
                      "category": "足球"
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://api.dongqiudi.com/app/tabs/web/1.json");
            assertThat(referer).isEqualTo("https://www.dongqiudi.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "dongqiudi-headline",
                        "懂球帝",
                        "json",
                        "https://www.dongqiudi.com/",
                        """
                                {
                                  "apiUrl": "https://api.dongqiudi.com/app/tabs/web/1.json",
                                  "sourceName": "懂球帝头条",
                                  "referer": "https://www.dongqiudi.com/",
                                  "itemsPath": "articles",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlPath": "share|url",
                                  "summaryPath": "description|category",
                                  "imagePath": "thumb",
                                  "hotPath": "comments_total",
                                  "rawHeatTextPath": "comments_total",
                                  "metricPaths": {
                                    "comments": "comments_total",
                                    "category": "category"
                                  },
                                  "publishedAtPath": "created_at",
                                  "headers": {
                                    "User-Agent": "Mozilla/5.0",
                                    "Referer": "https://www.dongqiudi.com/",
                                    "Accept-Language": "zh-CN,zh;q=0.9"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem item = result.getFirst();
        assertThat(item.source()).isEqualTo("懂球帝头条");
        assertThat(item.externalId()).isEqualTo("5989390");
        assertThat(item.title()).isEqualTo("世界杯午报：看我力挽狂澜！");
        assertThat(item.url()).isEqualTo("https://www.dongqiudi.com/article/5989390");
        assertThat(item.description()).isEqualTo("足球");
        assertThat(item.imageUrl()).isEqualTo("https://bdimg7.qunliao.info/fastdfs8/M00/67/C1/280x210/crop/-/demo.jpg");
        assertThat(item.hot()).isEqualTo(34D);
        assertThat(item.rawHeatText()).isEqualTo("34");
        assertThat(item.metricJson()).contains("\"comments\":34", "\"category\":\"足球\"");
        assertThat(item.rankNo()).isEqualTo(1);
        assertThat(item.publishedAt()).isEqualTo("2026-07-02T04:36:45Z");
    }

    @Test
    void fetchesIqiyiHotRankListFromConfiguredJsonApiSource() {
        String body = """
                {
                  "code": 0,
                  "items": [
                    {
                      "video": [
                        {
                          "data": [
                            {
                              "entity_id": 6843778200495901,
                              "order": 1,
                              "rank_order": 1,
                              "hot_score": 7876,
                              "rank_prefix": "电视剧热播榜",
                              "title": "昨夜将至",
                              "display_name": "昨夜将至",
                              "page_url": "https://www.iqiyi.com/v_1pauc36ywdk.html",
                              "image_cover": "https://pic3.iqiyipic.com/image/20260624/demo.jpg",
                              "showDate": "2026-6-24",
                              "desc": "夫妻隐瞒二十年悬案",
                              "description": "面馆老板韩栋与妻子林美月看似安稳的日常之下，各自埋藏着不愿被人知晓的过往。",
                              "tag": "悬疑;剧情;犯罪;当代;内地"
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://mesh.if.iqiyi.com/portal/lw/v7/channel/card/videoTab?channelName=recommend&data_source=v7_rec_sec_hot_rank_list&tempId=85&count=30&block_id=hot_ranklist&device=14a4b5ba98e790dce6dc07482447cf48&from=webapp");
            assertThat(referer).isEqualTo("https://www.iqiyi.com");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "iqiyi-hot-ranklist",
                        "爱奇艺",
                        "json",
                        "https://www.iqiyi.com/",
                        """
                                {
                                  "apiUrl": "https://mesh.if.iqiyi.com/portal/lw/v7/channel/card/videoTab?channelName=recommend&data_source=v7_rec_sec_hot_rank_list&tempId=85&count=30&block_id=hot_ranklist&device=14a4b5ba98e790dce6dc07482447cf48&from=webapp",
                                  "sourceName": "爱奇艺热播榜",
                                  "referer": "https://www.iqiyi.com",
                                  "itemsPath": "items[0].video[0].data",
                                  "externalIdPath": "entity_id",
                                  "rankPath": "order|rank_order",
                                  "titlePath": "title|display_name",
                                  "urlPath": "page_url",
                                  "summaryPath": "desc|description|tag",
                                  "imagePath": "image_cover|image_url_normal|album_image_url_hover|back_image",
                                  "hotPath": "hot_score|playCnt|order",
                                  "rawHeatTextPath": "hot_score|rank_prefix",
                                  "metricPaths": {
                                    "hotScore": "hot_score",
                                    "playCount": "playCnt",
                                    "order": "order",
                                    "tag": "tag",
                                    "rankPrefix": "rank_prefix"
                                  },
                                  "publishedAtPath": "showDate",
                                  "headers": {
                                    "User-Agent": "Mozilla/5.0",
                                    "Referer": "https://www.iqiyi.com",
                                    "Accept-Language": "zh-CN,zh;q=0.9"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem item = result.getFirst();
        assertThat(item.source()).isEqualTo("爱奇艺热播榜");
        assertThat(item.externalId()).isEqualTo("6843778200495901");
        assertThat(item.title()).isEqualTo("昨夜将至");
        assertThat(item.url()).isEqualTo("https://www.iqiyi.com/v_1pauc36ywdk.html");
        assertThat(item.description()).isEqualTo("夫妻隐瞒二十年悬案");
        assertThat(item.imageUrl()).isEqualTo("https://pic3.iqiyipic.com/image/20260624/demo.jpg");
        assertThat(item.hot()).isEqualTo(7876D);
        assertThat(item.rawHeatText()).isEqualTo("7876");
        assertThat(item.metricJson()).contains("\"hotScore\":7876", "\"order\":1", "\"tag\":\"悬疑;剧情;犯罪;当代;内地\"", "\"rankPrefix\":\"电视剧热播榜\"");
        assertThat(item.rankNo()).isEqualTo(1);
        assertThat(item.publishedAt()).isEqualTo("2026-06-23T16:00:00Z");
    }

    @Test
    void fetchesConfiguredJsonApiSourceWithPostFormBody() throws Exception {
        AtomicReference<String> requestMethod = new AtomicReference<>("");
        AtomicReference<String> contentType = new AtomicReference<>("");
        AtomicReference<String> requestBody = new AtomicReference<>("");
        HttpServer server = createLoopbackServer();
        server.createContext("/forum", exchange -> {
            requestMethod.set(exchange.getRequestMethod());
            contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = """
                    {"data":{"result":[[{"tid":"1001","subject":"NGA form rank item","tpcurl":"/read.php?tid=1001","replies":42}]]}}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/forum";
            HotspotFetchClient service = new HotspotFetchClient(true);

            List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                            "nga-form-hot",
                            "NGA",
                            "json",
                            "https://ngabbs.com/",
                            """
                                    {
                                      "apiUrl": "%s",
                                      "sourceName": "NGA",
                                      "method": "POST",
                                      "formBody": {
                                        "__output": "14",
                                        "fid": "-7"
                                      },
                                      "itemsPath": "data.result[0]",
                                      "externalIdPath": "tid",
                                      "titlePath": "subject",
                                      "urlTemplate": "https://bbs.nga.cn{tpcurl}",
                                      "hotPath": "replies"
                                    }
                                    """.formatted(url)
                    ),
                    5
            );

            assertThat(result).hasSize(1);
            assertThat(result.getFirst().title()).isEqualTo("NGA form rank item");
            assertThat(result.getFirst().url()).isEqualTo("https://bbs.nga.cn/read.php?tid=1001");
            assertThat(result.getFirst().hot()).isEqualTo(42D);
            assertThat(requestMethod.get()).isEqualTo("POST");
            assertThat(contentType.get()).startsWith("application/x-www-form-urlencoded");
            assertThat(requestBody.get()).contains("__output=14");
            assertThat(requestBody.get()).contains("fid=-7");
        } finally {
            server.stop(0);
        }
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

    @Test
    void fetchesConfiguredDomesticJsonHotLists() {
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            if (url.contains("top.baidu.com")) {
                return """
                        {
                          "success": true,
                          "data": {
                            "cards": [
                              {
                                "content": [
                                  {
                                    "content": [
                                      {
                                        "index": 1,
                                        "url": "https://m.baidu.com/s?word=AI%E5%8A%A9%E6%89%8B",
                                        "word": "AI 助手进入手机工作流"
                                      }
                                    ]
                                  }
                                ]
                              }
                            ]
                          }
                        }
                        """;
            }
            if (url.contains("bilibili.com")) {
                return """
                        {
                          "code": 0,
                          "data": {
                            "list": [
                              {
                                "bvid": "BV1AiWorkflow",
                                "short_link_v2": "https://b23.tv/BV1AiWorkflow",
                                "title": "我用 AI 做了一套自动化工作流",
                                "desc": "从素材到发布的完整演示",
                                "pic": "https://i0.hdslb.com/bfs/archive/demo.jpg",
                                "pubdate": 1782835279,
                                "stat": {"view": 1212032}
                              }
                            ]
                          }
                        }
                        """;
            }
            return """
                    {
                      "code": 200,
                      "data": [
                        {
                          "articleTitle": "Cursor 全能 AI 编程助手实战详解",
                          "articleDetailUrl": "https://blog.csdn.net/demo/article/details/161807979",
                          "nickName": "小码农叔叔",
                          "picList": ["https://i-blog.csdnimg.cn/direct/demo.png"],
                          "hotRankScore": "21410",
                          "period": "2026-07-01-20"
                        }
                      ]
                    }
                    """;
        });

        List<HotspotFetchedItem> baidu = fetchItems(service, new HotspotFetchChannelDTO(
                        "baidu-hot",
                        "百度热搜",
                        "json",
                        "https://top.baidu.com/",
                        """
                                {
                                  "apiUrl": "https://top.baidu.com/api/board?platform=wise&tab=realtime",
                                  "sourceName": "百度热搜",
                                  "itemsPath": "data.cards[0].content[0].content",
                                  "titlePath": "word",
                                  "urlPath": "url"
                                }
                                """
                ),
                5
        );
        List<HotspotFetchedItem> bilibili = fetchItems(service, new HotspotFetchChannelDTO(
                        "bilibili-hot",
                        "哔哩哔哩热门",
                        "json",
                        "https://www.bilibili.com/",
                        """
                                {
                                  "apiUrl": "https://api.bilibili.com/x/web-interface/popular?ps=50&pn=1",
                                  "sourceName": "哔哩哔哩热门",
                                  "itemsPath": "data.list",
                                  "titlePath": "title",
                                  "urlPath": "short_link_v2",
                                  "urlTemplate": "https://www.bilibili.com/video/{bvid}",
                                  "summaryPath": "desc",
                                  "imagePath": "pic",
                                  "hotPath": "stat.view",
                                  "publishedAtPath": "pubdate"
                                }
                                """
                ),
                5
        );
        List<HotspotFetchedItem> csdn = fetchItems(service, new HotspotFetchChannelDTO(
                        "csdn-hot",
                        "CSDN",
                        "json",
                        "https://www.csdn.net/",
                        """
                                {
                                  "apiUrl": "https://blog.csdn.net/phoenix/web/blog/hot-rank?page=0&pageSize=30",
                                  "sourceName": "CSDN",
                                  "itemsPath": "data",
                                  "titlePath": "articleTitle",
                                  "urlPath": "articleDetailUrl",
                                  "summaryPath": "nickName",
                                  "imagePath": "picList[0]",
                                  "hotPath": "hotRankScore",
                                  "publishedAtPath": "period"
                                }
                                """
                ),
                5
        );

        assertThat(baidu).hasSize(1);
        assertThat(baidu.getFirst().title()).isEqualTo("AI 助手进入手机工作流");
        assertThat(baidu.getFirst().url()).contains("m.baidu.com/s");
        assertThat(baidu.getFirst().description()).isEqualTo("AI 助手进入手机工作流");

        assertThat(bilibili).hasSize(1);
        assertThat(bilibili.getFirst().title()).isEqualTo("我用 AI 做了一套自动化工作流");
        assertThat(bilibili.getFirst().url()).isEqualTo("https://b23.tv/BV1AiWorkflow");
        assertThat(bilibili.getFirst().hot()).isEqualTo(1212032D);
        assertThat(bilibili.getFirst().publishedAt()).isEqualTo("2026-06-30T16:01:19Z");

        assertThat(csdn).hasSize(1);
        assertThat(csdn.getFirst().title()).isEqualTo("Cursor 全能 AI 编程助手实战详解");
        assertThat(csdn.getFirst().description()).isEqualTo("小码农叔叔");
        assertThat(csdn.getFirst().imageUrl()).isEqualTo("https://i-blog.csdnimg.cn/direct/demo.png");
        assertThat(csdn.getFirst().hot()).isEqualTo(21410D);
    }

    @Test
    void fetchesBilibiliRankingFromConfiguredJsonSource() {
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://api.bilibili.com/x/web-interface/ranking?rid=0&type=all");
            assertThat(referer).isEqualTo("https://www.bilibili.com/ranking/all");
            return """
                    {
                      "code": 0,
                      "message": "0",
                      "ttl": 1,
                      "data": {
                        "list": [
                          {
                            "bvid": "BV1RankedVideo",
                            "title": "用 AI 重做一套创作数据看板",
                            "pic": "https://i0.hdslb.com/bfs/archive/ranked.jpg",
                            "author": "数据产品手记",
                            "play": 348765,
                            "coins": 3921,
                            "video_review": 1250
                          }
                        ]
                      }
                    }
                    """;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "bilibili-ranking",
                        "哔哩哔哩排行榜",
                        "json",
                        "https://www.bilibili.com/ranking/all",
                        """
                                {
                                  "apiUrl": "https://api.bilibili.com/x/web-interface/ranking?rid=0&type=all",
                                  "sourceName": "哔哩哔哩排行榜",
                                  "referer": "https://www.bilibili.com/ranking/all",
                                  "itemsPath": "data.list",
                                  "externalIdPath": "bvid",
                                  "titlePath": "title",
                                  "urlTemplate": "https://www.bilibili.com/video/{bvid}",
                                  "summaryPath": "desc|title",
                                  "imagePath": "pic",
                                  "authorPath": "owner.name|author",
                                  "hotPath": "play|stat.view|video_review",
                                  "rawHeatTextPath": "play|video_review|stat.view",
                                  "metricPaths": {
                                    "plays": "play",
                                    "views": "stat.view",
                                    "coins": "stat.coin",
                                    "legacyCoins": "coins",
                                    "videoReviews": "video_review"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().title()).isEqualTo("用 AI 重做一套创作数据看板");
        assertThat(result.getFirst().url()).isEqualTo("https://www.bilibili.com/video/BV1RankedVideo");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://i0.hdslb.com/bfs/archive/ranked.jpg");
        assertThat(result.getFirst().hot()).isEqualTo(348765D);
        assertThat(result.getFirst().description()).isEqualTo("用 AI 重做一套创作数据看板");
        assertThat(result.getFirst().author()).isEqualTo("数据产品手记");
        assertThat(result.getFirst().publishedAt()).isBlank();
        assertThat(result.getFirst().externalId()).isEqualTo("BV1RankedVideo");
        assertThat(result.getFirst().rankNo()).isEqualTo(1);
        assertThat(result.getFirst().rawHeatText()).isEqualTo("348765");
        assertThat(result.getFirst().metricJson()).contains("\"plays\":348765");
        assertThat(result.getFirst().metricJson()).contains("\"legacyCoins\":3921");
        assertThat(result.getFirst().metricJson()).contains("\"videoReviews\":1250");
        assertThat(result.getFirst().rawPayloadDigest()).hasSize(24);
    }

    @Test
    void fetchesAihotItemsFromConfiguredJsonApiSource() {
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://aihot.virxact.com/api/public/items?mode=all&take=30");
            assertThat(referer).isEqualTo("https://aihot.virxact.com/all");
            return """
                    {
                      "count": 1,
                      "hasNext": true,
                      "items": [
                        {
                          "id": "cmr34mg5500jysly0y493ijug",
                          "title": "Fable 5 上线 Cursor 和 Claude 桌面端",
                          "url": "https://x.com/berryxia/status/2072564316126257528",
                          "permalink": "https://aihot.virxact.com/items/cmr34mg5500jysly0y493ijug",
                          "source": "X：Berry Xia (@berryxia)",
                          "publishedAt": "2026-07-02T06:13:34.000Z",
                          "summary": "Fable 5 现已可在 Cursor 中使用，用户表示不再担心封号问题。",
                          "category": "tip",
                          "score": 46,
                          "selected": false
                        }
                      ]
                    }
                    """;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "aihot-all",
                        "AI Hot",
                        "json",
                        "https://aihot.virxact.com/",
                        """
                                {
                                  "apiUrl": "https://aihot.virxact.com/api/public/items?mode=all&take=30",
                                  "sourceName": "AI Hot",
                                  "referer": "https://aihot.virxact.com/all",
                                  "itemsPath": "items",
                                  "externalIdPath": "id",
                                  "titlePath": "title",
                                  "urlPath": "url",
                                  "mobileUrlPath": "permalink",
                                  "summaryPath": "summary|category|source",
                                  "authorPath": "source",
                                  "hotPath": "score",
                                  "rawHeatTextPath": "score|category",
                                  "metricPaths": {
                                    "score": "score",
                                    "category": "category"
                                  },
                                  "publishedAtPath": "publishedAt"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().source()).isEqualTo("AI Hot");
        assertThat(result.getFirst().title()).isEqualTo("Fable 5 上线 Cursor 和 Claude 桌面端");
        assertThat(result.getFirst().url()).isEqualTo("https://x.com/berryxia/status/2072564316126257528");
        assertThat(result.getFirst().mobileUrl()).isEqualTo("https://aihot.virxact.com/items/cmr34mg5500jysly0y493ijug");
        assertThat(result.getFirst().description()).isEqualTo("Fable 5 现已可在 Cursor 中使用，用户表示不再担心封号问题。");
        assertThat(result.getFirst().author()).isEqualTo("X：Berry Xia (@berryxia)");
        assertThat(result.getFirst().hot()).isEqualTo(46D);
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-02T06:13:34Z");
        assertThat(result.getFirst().externalId()).isEqualTo("cmr34mg5500jysly0y493ijug");
        assertThat(result.getFirst().rawHeatText()).isEqualTo("46");
        assertThat(result.getFirst().metricJson()).contains("\"score\":46");
        assertThat(result.getFirst().metricJson()).contains("\"category\":\"tip\"");
        assertThat(result.getFirst().rawPayloadDigest()).hasSize(24);
    }

    @Test
    void fetchesBilibiliSearchAndReferenceNewsFromConfiguredJsonSources() {
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            if (url.contains("s.search.bilibili.com")) {
                assertThat(referer).isEqualTo("https://www.bilibili.com/");
                return """
                        {
                          "code": 0,
                          "list": [
                            {
                              "hot_id": 258971,
                              "keyword": "凯恩 双响",
                              "show_name": "凯恩双响绝杀助英格兰晋级",
                              "score": 0,
                              "word_type": 5,
                              "pos": 1,
                              "id": 1,
                              "icon": "http://i0.hdslb.com/bfs/activity-plat/static/hot.png",
                              "heat_score": 4604897
                            }
                          ]
                        }
                        """;
            }
            assertThat(url).isEqualTo("http://china.cankaoxiaoxi.com/json/channel/zhongguo/list.json");
            assertThat(referer).isEqualTo("http://china.cankaoxiaoxi.com/");
            return """
                    {
                      "list": [
                        {
                          "data": {
                            "id": "6895e4044c80430ea5c6028d3002f38d",
                            "title": "东京审判庭审记录中文版面世意义重大",
                            "url": "https://ckxxapp.ckxx.net/pages/2026/07/01/6895e4044c80430ea5c6028d3002f38d.html",
                            "channelName": "时事",
                            "userName": "参考消息",
                            "mCoverImg": "https://ckxxapp.ckxx.net/upload/news/image/2026/07/01/cover.jpg",
                            "visitCount": 1250,
                            "commentCount": 8,
                            "praiseCount": 16,
                            "shareCount": 3,
                            "publishTime": "2026-07-01 16:55:42"
                          }
                        }
                      ]
                    }
                    """;
        });

        List<HotspotFetchedItem> bilibili = fetchItems(service, new HotspotFetchChannelDTO(
                        "bilibili-hot-search",
                        "哔哩哔哩热搜",
                        "json",
                        "https://www.bilibili.com/",
                        """
                                {
                                  "apiUrl": "https://s.search.bilibili.com/main/hotword?limit=30",
                                  "sourceName": "哔哩哔哩热搜",
                                  "referer": "https://www.bilibili.com/",
                                  "itemsPath": "list",
                                  "externalIdPath": "keyword|hot_id",
                                  "rankPath": "pos|id",
                                  "titlePath": "show_name|keyword",
                                  "urlTemplate": "https://search.bilibili.com/all?keyword={urlEncode:keyword}",
                                  "summaryPath": "keyword|show_name",
                                  "imagePath": "icon",
                                  "hotPath": "heat_score|score|pos",
                                  "rawHeatTextPath": "heat_score|score|heat_layer",
                                  "metricPaths": {
                                    "heatScore": "heat_score",
                                    "score": "score",
                                    "position": "pos",
                                    "wordType": "word_type"
                                  }
                                }
                                """
                ),
                5
        );
        List<HotspotFetchedItem> referenceNews = fetchItems(service, new HotspotFetchChannelDTO(
                        "cankaoxiaoxi-china",
                        "参考消息中国频道",
                        "json",
                        "http://china.cankaoxiaoxi.com/",
                        """
                                {
                                  "apiUrl": "http://china.cankaoxiaoxi.com/json/channel/zhongguo/list.json",
                                  "sourceName": "参考消息中国频道",
                                  "referer": "http://china.cankaoxiaoxi.com/",
                                  "itemsPath": "list",
                                  "externalIdPath": "data.id",
                                  "titlePath": "data.title",
                                  "urlPath": "data.url",
                                  "summaryPath": "data.description|data.channelName|data.title",
                                  "imagePath": "data.mCoverImg|data.mCoverImg_s|data.mSharePic",
                                  "authorPath": "data.userName|data.sourceName",
                                  "hotPath": "data.visitCount|data.initvisitCount",
                                  "rawHeatTextPath": "data.visitCount|data.initvisitCount",
                                  "metricPaths": {
                                    "commentCount": "data.commentCount",
                                    "visitCount": "data.visitCount",
                                    "praiseCount": "data.praiseCount",
                                    "shareCount": "data.shareCount"
                                  },
                                  "publishedAtPath": "data.publishTime|data.createtime"
                                }
                                """
                ),
                5
        );

        assertThat(bilibili).hasSize(1);
        assertThat(bilibili.getFirst().title()).isEqualTo("凯恩双响绝杀助英格兰晋级");
        assertThat(bilibili.getFirst().url()).isEqualTo("https://search.bilibili.com/all?keyword=%E5%87%AF%E6%81%A9+%E5%8F%8C%E5%93%8D");
        assertThat(bilibili.getFirst().externalId()).isEqualTo("凯恩 双响");
        assertThat(bilibili.getFirst().rankNo()).isEqualTo(1);
        assertThat(bilibili.getFirst().hot()).isEqualTo(4604897D);
        assertThat(bilibili.getFirst().rawHeatText()).isEqualTo("4604897");
        assertThat(bilibili.getFirst().metricJson()).contains("\"heatScore\":4604897");
        assertThat(bilibili.getFirst().metricJson()).contains("\"wordType\":5");

        assertThat(referenceNews).hasSize(1);
        assertThat(referenceNews.getFirst().title()).isEqualTo("东京审判庭审记录中文版面世意义重大");
        assertThat(referenceNews.getFirst().source()).isEqualTo("参考消息中国频道");
        assertThat(referenceNews.getFirst().url()).isEqualTo("https://ckxxapp.ckxx.net/pages/2026/07/01/6895e4044c80430ea5c6028d3002f38d.html");
        assertThat(referenceNews.getFirst().imageUrl()).isEqualTo("https://ckxxapp.ckxx.net/upload/news/image/2026/07/01/cover.jpg");
        assertThat(referenceNews.getFirst().description()).isEqualTo("时事");
        assertThat(referenceNews.getFirst().author()).isEqualTo("参考消息");
        assertThat(referenceNews.getFirst().publishedAt()).isEqualTo("2026-07-01T08:55:42Z");
        assertThat(referenceNews.getFirst().metricJson()).contains("\"visitCount\":1250");
        assertThat(referenceNews.getFirst().metricJson()).contains("\"commentCount\":8");
    }

    @Test
    void fetchesConfiguredHuxiuMomentJsonSource() {
        String body = """
                {
                  "success": true,
                  "data": {
                    "moment_list": {
                      "datalist": [
                        {
                          "object_id": 1259001,
                          "content": "AI 眼镜开始进入内容创作者工作流。<br><br>硬件厂商把拍摄、转写和剪辑能力打包进可穿戴设备。",
                          "publish_time": "2026-07-01 20:18:00",
                          "count_info": {"agree_num": 72},
                          "user_info": {"username": "硅谷动态"}
                        },
                        {
                          "object_id": 1259002,
                          "content": "",
                          "publish_time": "2026-07-01 20:17:00",
                          "count_info": {"agree_num": 100}
                        },
                        {
                          "object_id": 1259003,
                          "content": "品牌开始重估内容投放效率。<br><br>预算更偏向可复用素材和达人矩阵。",
                          "publish_time": "bad-date",
                          "count_info": {"agree_num": 15},
                          "user_info": {"username": "商业观察"}
                        }
                      ]
                    }
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://moment-api.huxiu.com/web-v3/moment/feed?platform=www");
            assertThat(referer).isEqualTo("https://www.huxiu.com/moment/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "huxiu-hot",
                        "虎嗅",
                        "json",
                        "https://www.huxiu.com/",
                        """
                                {
                                  "apiUrl": "https://moment-api.huxiu.com/web-v3/moment/feed?platform=www",
                                  "sourceName": "虎嗅",
                                  "referer": "https://www.huxiu.com/moment/",
                                  "itemsPath": "data.moment_list.datalist",
                                  "titlePath": "content",
                                  "titleRegex": "^([^<]+)",
                                  "urlTemplate": "https://www.huxiu.com/moment/{object_id}.html",
                                  "summaryPath": "content",
                                  "summaryRegex": "^.*?<br\\\\s*/?><br\\\\s*/?>(.*)$",
                                  "hotPath": "count_info.agree_num",
                                  "publishedAtPath": "publish_time",
                                  "headers": {
                                    "Referer": "https://www.huxiu.com/moment/",
                                    "Accept-Language": "zh-CN,zh;q=0.9"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().source()).isEqualTo("虎嗅");
        assertThat(result.getFirst().title()).isEqualTo("AI 眼镜开始进入内容创作者工作流。");
        assertThat(result.getFirst().url()).isEqualTo("https://www.huxiu.com/moment/1259001.html");
        assertThat(result.getFirst().description()).isEqualTo("硬件厂商把拍摄、转写和剪辑能力打包进可穿戴设备。");
        assertThat(result.getFirst().hot()).isEqualTo(72D);
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T12:18:00Z");
        assertThat(result.get(1).title()).isEqualTo("品牌开始重估内容投放效率。");
        assertThat(result.get(1).description()).isEqualTo("预算更偏向可复用素材和达人矩阵。");
        assertThat(result.get(1).publishedAt()).isBlank();
    }

    @Test
    void fetchesConfiguredHtmlSourceFromChannelConfig() {
        String body = """
                <html>
                  <body>
                    <section class="hot-card">
                      <a class="title" href="/news/ai-browser">AI browsers become a platform race</a>
                      <p class="summary">Browser vendors are moving AI assistants closer to daily workflows.</p>
                      <img src="/images/ai-browser.jpg" />
                      <span class="score">热度 3,200</span>
                      <time datetime="2026-07-01T05:00:00Z">today</time>
                    </section>
                    <section class="hot-card">
                      <a class="title" href="/news/empty"></a>
                      <span class="score">999</span>
                    </section>
                    <section class="hot-card">
                      <a class="title" href="https://example.com/news/open-model">Open model benchmarks shift again</a>
                      <p class="summary">New benchmark results change model selection discussions.</p>
                      <span class="score">860</span>
                    </section>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://example.com/hot");
            assertThat(referer).isEqualTo("https://example.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "example-html",
                        "Example HTML",
                        "html",
                        "https://example.com/",
                        """
                                {
                                  "pageUrl": "https://example.com/hot",
                                  "sourceName": "Example HTML",
                                  "itemSelector": ".hot-card",
                                  "titleSelector": ".title",
                                  "urlSelector": ".title",
                                  "urlAttribute": "href",
                                  "summarySelector": ".summary",
                                  "imageSelector": "img",
                                  "imageAttribute": "src",
                                  "hotSelector": ".score",
                                  "publishedAtSelector": "time",
                                  "publishedAtAttribute": "datetime"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().source()).isEqualTo("Example HTML");
        assertThat(result.getFirst().title()).isEqualTo("AI browsers become a platform race");
        assertThat(result.getFirst().url()).isEqualTo("https://example.com/news/ai-browser");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://example.com/images/ai-browser.jpg");
        assertThat(result.getFirst().hot()).isEqualTo(3200D);
        assertThat(result.getFirst().description()).isEqualTo("Browser vendors are moving AI assistants closer to daily workflows.");
        assertThat(result.getFirst().publishedAt()).isEqualTo("2026-07-01T05:00:00Z");
        assertThat(result.getFirst().rawHeatText()).isEqualTo("热度 3,200");
        assertThat(result.getFirst().metricJson()).isEqualTo("{\"hot\":3200}");
        assertThat(result.get(1).title()).isEqualTo("Open model benchmarks shift again");
        assertThat(result.get(1).url()).isEqualTo("https://example.com/news/open-model");
    }

    @Test
    void fetchesSputnikLatestNewsFromConfiguredHtmlWidget() {
        String body = """
                <html>
                  <body>
                    <div class="lenta__item">
                      <a href="/20260717/ai-platform-105001.html">
                        <span class="lenta__item-text">全球 AI 平台加速扩展内容生态</span>
                        <span class="lenta__item-date" data-unixtime="1784246400">09:20</span>
                      </a>
                    </div>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://sputniknews.cn/services/widget/lenta/");
            assertThat(referer).isEqualTo("https://sputniknews.cn/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "sputniknewscn-latest",
                        "卫星通讯社最新",
                        "html",
                        "https://sputniknews.cn/",
                        """
                                {
                                  "pageUrl":"https://sputniknews.cn/services/widget/lenta/",
                                  "sourceName":"卫星通讯社最新",
                                  "referer":"https://sputniknews.cn/",
                                  "itemSelector":".lenta__item",
                                  "externalIdSelector":"a",
                                  "externalIdAttribute":"href",
                                  "titleSelector":".lenta__item-text",
                                  "urlSelector":"a",
                                  "urlAttribute":"href",
                                  "publishedAtSelector":".lenta__item-date",
                                  "publishedAtAttribute":"data-unixtime"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().title()).isEqualTo("全球 AI 平台加速扩展内容生态");
        assertThat(result.getFirst().url()).isEqualTo("https://sputniknews.cn/20260717/ai-platform-105001.html");
        assertThat(result.getFirst().externalId()).isEqualTo("https://sputniknews.cn/20260717/ai-platform-105001.html");
        assertThat(result.getFirst().publishedAt()).isEqualTo(Instant.ofEpochSecond(1784246400L).toString());
    }

    @Test
    void fetchesGelonghuiEventsFromConfiguredHtmlCards() {
        String body = """
                <html>
                  <body>
                    <section class="article-content">
                      <div class="detail-right">
                        <a href="/p/3051001">
                          <h2>上市公司密集披露人工智能业务进展</h2>
                          <p>多家公司发布最新业务公告。</p>
                        </a>
                      </div>
                      <div class="time">
                        <span>格隆汇</span>
                        <span>财经</span>
                        <span>5分钟前</span>
                      </div>
                    </section>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://www.gelonghui.com/news/");
            assertThat(referer).isEqualTo("https://www.gelonghui.com/news/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "gelonghui-events",
                        "格隆汇事件",
                        "html",
                        "https://www.gelonghui.com/news/",
                        """
                                {
                                  "pageUrl":"https://www.gelonghui.com/news/",
                                  "sourceName":"格隆汇事件",
                                  "referer":"https://www.gelonghui.com/news/",
                                  "itemSelector":".article-content",
                                  "externalIdSelector":".detail-right > a",
                                  "externalIdAttribute":"href",
                                  "titleSelector":".detail-right > a h2",
                                  "urlSelector":".detail-right > a",
                                  "urlAttribute":"href",
                                  "summarySelector":".detail-right > a p",
                                  "authorSelector":".time > span:nth-child(1)",
                                  "publishedAtSelector":".time > span:nth-child(3)"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem item = result.getFirst();
        assertThat(item.title()).isEqualTo("上市公司密集披露人工智能业务进展");
        assertThat(item.url()).isEqualTo("https://www.gelonghui.com/p/3051001");
        assertThat(item.description()).isEqualTo("多家公司发布最新业务公告。");
        assertThat(item.author()).isEqualTo("格隆汇");
        assertThat(item.publishedAt()).isNotBlank();
    }

    @Test
    void fetchesFastbullExpressNewsFromConfiguredHtmlDataHref() {
        String body = """
                <html>
                  <body>
                    <div class="content-list news-list" data-date="1782964567975" data-id="4151358_101_1">
                      <span class="title_name">【比特币突破61,000美元】7月2日，据HTX行情数据，比特币短时突破61,000美元，24小时涨幅达2.9%。</span>
                      <div class="shear_box" data-href="/cn/fastshort/4151358_101_1"></div>
                    </div>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://www.fastbull.com/cn/express-news");
            assertThat(referer).isEqualTo("https://www.fastbull.com/cn/express-news");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "fastbull-express",
                        "FastBull 快讯",
                        "html",
                        "https://www.fastbull.com/",
                        """
                                {
                                  "pageUrl": "https://www.fastbull.com/cn/express-news",
                                  "sourceName": "FastBull 快讯",
                                  "referer": "https://www.fastbull.com/cn/express-news",
                                  "itemSelector": ".content-list.news-list",
                                  "externalIdSelector": "",
                                  "externalIdAttribute": "data-id",
                                  "titleSelector": ".title_name",
                                  "urlSelector": ".shear_box[data-href]",
                                  "urlAttribute": "data-href",
                                  "publishedAtSelector": "",
                                  "publishedAtAttribute": "data-date",
                                  "rawHeatTextSelector": "",
                                  "rawHeatTextAttribute": "data-date"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem item = result.getFirst();
        assertThat(item.source()).isEqualTo("FastBull 快讯");
        assertThat(item.title()).isEqualTo("【比特币突破61,000美元】7月2日，据HTX行情数据，比特币短时突破61,000美元，24小时涨幅达2.9%。");
        assertThat(item.url()).isEqualTo("https://www.fastbull.com/cn/fastshort/4151358_101_1");
        assertThat(item.externalId()).isEqualTo("4151358_101_1");
        assertThat(item.publishedAt()).isEqualTo(Instant.ofEpochMilli(1782964567975L).toString());
        assertThat(item.rawHeatText()).isEqualTo("1782964567975");
    }

    @Test
    void fetchesFastbullHeadlineNewsFromConfiguredHtmlCards() {
        String body = """
                <html>
                  <body>
                    <a class="trending_type" href="/cn/news-detail/3051001">
                      <div class="title">全球市场关注人工智能资本开支变化</div>
                      <div class="abstract">科技公司正在重新调整下半年投资节奏。</div>
                      <span data-date="1784246400000"></span>
                    </a>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://www.fastbull.com/cn/news");
            assertThat(referer).isEqualTo("https://www.fastbull.com/cn/news");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "fastbull-news",
                        "法布财经头条",
                        "html",
                        "https://www.fastbull.com/cn/news",
                        """
                                {
                                  "pageUrl":"https://www.fastbull.com/cn/news",
                                  "sourceName":"法布财经头条",
                                  "referer":"https://www.fastbull.com/cn/news",
                                  "itemSelector":".trending_type",
                                  "externalIdSelector":"",
                                  "externalIdAttribute":"href",
                                  "titleSelector":".title",
                                  "urlSelector":"",
                                  "urlAttribute":"href",
                                  "summarySelector":".abstract, .desc",
                                  "publishedAtSelector":"[data-date]",
                                  "publishedAtAttribute":"data-date"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem item = result.getFirst();
        assertThat(item.title()).isEqualTo("全球市场关注人工智能资本开支变化");
        assertThat(item.url()).isEqualTo("https://www.fastbull.com/cn/news-detail/3051001");
        assertThat(item.externalId()).isEqualTo("https://www.fastbull.com/cn/news-detail/3051001");
        assertThat(item.description()).isEqualTo("科技公司正在重新调整下半年投资节奏。");
        assertThat(item.publishedAt()).isEqualTo(Instant.ofEpochMilli(1784246400000L).toString());
    }

    @Test
    void fetchesClsDepthNewsWithSignedQueryAndMobileSourceUrl() {
        String body = """
                {
                  "data": {
                    "depth_list": [
                      {
                        "id": 3051001,
                        "title": "AI 产业链进入业绩验证阶段",
                        "brief": "算力、模型和应用公司开始披露最新经营数据。",
                        "shareurl": "https://www.cls.cn/share/article/3051001",
                        "image": "https://img.cls.cn/3051001.jpg",
                        "source": "财联社",
                        "ctime": 1784246400
                      }
                    ]
                  }
                }
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            URI uri = URI.create(url);
            assertThat(uri.getScheme() + "://" + uri.getAuthority() + uri.getPath())
                    .isEqualTo("https://www.cls.cn/v3/depth/home/assembled/1000");
            Map<String, String> query = queryParams(uri);
            assertThat(query)
                    .containsEntry("appName", "CailianpressWeb")
                    .containsEntry("os", "web")
                    .containsEntry("sv", "7.7.5");
            assertThat(query.get("sign")).isEqualTo(clsSign(query));
            assertThat(referer).isEqualTo("https://www.cls.cn/depth?id=1000");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "cls-depth",
                        "财联社深度",
                        "json",
                        "https://www.cls.cn/depth?id=1000",
                        """
                                {
                                  "apiUrl":"https://www.cls.cn/v3/depth/home/assembled/1000",
                                  "sourceName":"财联社深度",
                                  "referer":"https://www.cls.cn/depth?id=1000",
                                  "signatureType":"cls",
                                  "itemsPath":"data.depth_list",
                                  "externalIdPath":"id",
                                  "titlePath":"title|brief",
                                  "urlTemplate":"https://www.cls.cn/detail/{id}",
                                  "mobileUrlPath":"shareurl",
                                  "summaryPath":"brief",
                                  "imagePath":"image",
                                  "authorPath":"source",
                                  "publishedAtPath":"ctime"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem item = result.getFirst();
        assertThat(item.title()).isEqualTo("AI 产业链进入业绩验证阶段");
        assertThat(item.url()).isEqualTo("https://www.cls.cn/detail/3051001");
        assertThat(item.mobileUrl()).isEqualTo("https://www.cls.cn/share/article/3051001");
        assertThat(item.description()).isEqualTo("算力、模型和应用公司开始披露最新经营数据。");
        assertThat(item.imageUrl()).isEqualTo("https://img.cls.cn/3051001.jpg");
        assertThat(item.author()).isEqualTo("财联社");
        assertThat(item.publishedAt()).isEqualTo(Instant.ofEpochSecond(1784246400L).toString());
    }

    @Test
    void fetchesKaopuNewsFromConfiguredHtmlStoryCards() {
        String body = """
                <html>
                  <body>
                    <article>
                      <a href="/story/2026/07/02/global-platform-shift">
                        <h2>全球平台热点进入内容创作观察池</h2>
                      </a>
                      <p>多个媒体平台正在把热点、订阅和推荐流重新组合。</p>
                      <div class="story-meta">
                        <span>2026-07-02 20:30</span>
                      </div>
                      <div class="story-provenance">Reuters / AP</div>
                    </article>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://kaopu.news/");
            assertThat(referer).isEqualTo("https://kaopu.news/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "kaopu-news",
                        "靠谱新闻",
                        "html",
                        "https://kaopu.news/",
                        """
                                {
                                  "pageUrl": "https://kaopu.news/",
                                  "sourceName": "靠谱新闻",
                                  "referer": "https://kaopu.news/",
                                  "itemSelector": "article",
                                  "externalIdSelector": "a[href^=\\"/story/\\"]",
                                  "externalIdAttribute": "href",
                                  "titleSelector": "h2",
                                  "urlSelector": "a[href^=\\"/story/\\"]",
                                  "urlAttribute": "href",
                                  "summarySelector": "p",
                                  "authorSelector": ".story-provenance",
                                  "publishedAtSelector": ".story-meta span"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem item = result.getFirst();
        assertThat(item.source()).isEqualTo("靠谱新闻");
        assertThat(item.title()).isEqualTo("全球平台热点进入内容创作观察池");
        assertThat(item.url()).isEqualTo("https://kaopu.news/story/2026/07/02/global-platform-shift");
        assertThat(item.externalId()).isEqualTo("https://kaopu.news/story/2026/07/02/global-platform-shift");
        assertThat(item.description()).isEqualTo("多个媒体平台正在把热点、订阅和推荐流重新组合。");
        assertThat(item.author()).isEqualTo("Reuters / AP");
        assertThat(item.publishedAt()).isEqualTo("2026-07-02T12:30:00Z");
    }

    @Test
    void fetchesChongbuluoHotThreadsFromConfiguredHtmlGuidePage() {
        String body = """
                <html>
                  <body>
                    <div class="bmw">
                      <table>
                        <tr>
                          <td class="common">
                            <a href="forum.php?mod=viewthread&amp;tid=82001">
                              <span class="xst">AI 内容运营工具链实践复盘</span>
                            </a>
                          </td>
                        </tr>
                        <tr>
                          <td class="common">
                            <a href="thread-82002-1-1.html">
                              <span class="xst">从热点订阅到文章选题的自动化流程</span>
                            </a>
                          </td>
                        </tr>
                      </table>
                    </div>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://www.chongbuluo.com/forum.php?mod=guide&view=hot");
            assertThat(referer).isEqualTo("https://www.chongbuluo.com/forum.php?mod=guide&view=hot");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "chongbuluo-hot",
                        "虫部落最热",
                        "html",
                        "https://www.chongbuluo.com/",
                        """
                                {
                                  "pageUrl": "https://www.chongbuluo.com/forum.php?mod=guide&view=hot",
                                  "sourceName": "虫部落最热",
                                  "referer": "https://www.chongbuluo.com/forum.php?mod=guide&view=hot",
                                  "itemSelector": ".bmw table tr",
                                  "externalIdSelector": ".common a",
                                  "externalIdAttribute": "href",
                                  "titleSelector": ".common .xst",
                                  "urlSelector": ".common a",
                                  "urlAttribute": "href",
                                  "summarySelector": ".common .xst"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().source()).isEqualTo("虫部落最热");
        assertThat(result.getFirst().title()).isEqualTo("AI 内容运营工具链实践复盘");
        assertThat(result.getFirst().url()).isEqualTo("https://www.chongbuluo.com/forum.php?mod=viewthread&tid=82001");
        assertThat(result.getFirst().externalId()).isEqualTo("https://www.chongbuluo.com/forum.php?mod=viewthread&tid=82001");
        assertThat(result.getFirst().description()).isEqualTo("AI 内容运营工具链实践复盘");
        assertThat(result.get(1).url()).isEqualTo("https://www.chongbuluo.com/thread-82002-1-1.html");
    }

    @Test
    void fetchesConfiguredHtmlSourceWithDetailedIdentityRankAuthorAndMetrics() {
        String body = """
                <html>
                  <body>
                    <article class="rank-row" data-id="html-hot-20260701">
                      <span class="rank">7</span>
                      <a class="title" href="/hot/html-detail">HTML 榜单也需要稳定解析</a>
                      <a class="mobile" href="https://m.example.com/hot/html-detail">移动端</a>
                      <span class="author">热点编辑部</span>
                      <span class="heat">热度 1.8 万</span>
                      <span class="views">阅读 18,000</span>
                      <span class="comments">评论 256</span>
                    </article>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "example-html-detail",
                        "Example HTML Detail",
                        "html",
                        "https://example.com/",
                        """
                                {
                                  "pageUrl": "https://example.com/hot",
                                  "sourceName": "Example HTML Detail",
                                  "itemSelector": ".rank-row",
                                  "externalIdSelector": "",
                                  "externalIdAttribute": "data-id",
                                  "rankSelector": ".rank",
                                  "titleSelector": ".title",
                                  "urlSelector": ".title",
                                  "urlAttribute": "href",
                                  "mobileUrlSelector": ".mobile",
                                  "mobileUrlAttribute": "href",
                                  "authorSelector": ".author",
                                  "hotSelector": ".heat",
                                  "rawHeatTextSelector": ".heat",
                                  "metricSelectors": {
                                    "views": ".views",
                                    "comments": ".comments"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem row = result.getFirst();
        assertThat(row.externalId()).isEqualTo("html-hot-20260701");
        assertThat(row.rankNo()).isEqualTo(7);
        assertThat(row.title()).isEqualTo("HTML 榜单也需要稳定解析");
        assertThat(row.url()).isEqualTo("https://example.com/hot/html-detail");
        assertThat(row.mobileUrl()).isEqualTo("https://m.example.com/hot/html-detail");
        assertThat(row.author()).isEqualTo("热点编辑部");
        assertThat(row.rawHeatText()).isEqualTo("热度 1.8 万");
        assertThat(row.metricJson()).isEqualTo("{\"views\":18000,\"comments\":256}");
        assertThat(row.rawPayloadDigest()).isNotBlank();
    }

    @Test
    void fetchesZaobaoRealtimeFromConfiguredHtmlSourceWithRootHrefAndDashedChinaTime() {
        String body = """
                <html>
                  <body>
                    <div class="list-block">
                      <a class="item" href="/news/china/202607/0275477.html">
                        <div class="f18 eps">亚洲即时热点进入创作观察池</div>
                        <div class="pdt10">2026-07-02- 12:00:34</div>
                      </a>
                    </div>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://www.zaochenbao.com/realtime/");
            assertThat(referer).isEqualTo("https://www.zaochenbao.com/realtime/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "zaobao-realtime",
                        "联合早报即时",
                        "html",
                        "https://www.zaochenbao.com/",
                        """
                                {
                                  "pageUrl": "https://www.zaochenbao.com/realtime/",
                                  "sourceName": "联合早报即时",
                                  "referer": "https://www.zaochenbao.com/realtime/",
                                  "itemSelector": "div.list-block>a.item",
                                  "externalIdSelector": "",
                                  "externalIdAttribute": "href",
                                  "titleSelector": ".eps",
                                  "urlSelector": "",
                                  "urlAttribute": "href",
                                  "summarySelector": ".eps",
                                  "publishedAtSelector": ".pdt10"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem row = result.getFirst();
        assertThat(row.source()).isEqualTo("联合早报即时");
        assertThat(row.title()).isEqualTo("亚洲即时热点进入创作观察池");
        assertThat(row.url()).isEqualTo("https://www.zaochenbao.com/news/china/202607/0275477.html");
        assertThat(row.externalId()).isEqualTo("https://www.zaochenbao.com/news/china/202607/0275477.html");
        assertThat(row.description()).isEqualTo("亚洲即时热点进入创作观察池");
        assertThat(row.publishedAt()).isEqualTo("2026-07-02T04:00:34Z");
    }

    @Test
    void fetchesDoubanMovieChartFromConfiguredHtmlSource() {
        String body = """
                <html>
                  <body>
                    <div class="article">
                      <table>
                        <tr class="item">
                          <td>
                            <a class="nbg" href="https://movie.douban.com/subject/36902821/" title="新片榜样片">
                              <img src="https://img1.doubanio.com/view/photo/s_ratio_poster/public/p291001.jpg" />
                            </a>
                          </td>
                          <td>
                            <div class="pl2">
                              <a href="https://movie.douban.com/subject/36902821/" title="新片榜样片">新片榜样片</a>
                            </div>
                            <p class="pl">2026-06-28 / 中国大陆 / 剧情 科幻</p>
                            <div class="star clearfix">
                              <span class="rating_nums">8.4</span>
                              <span class="pl">(27234人评价)</span>
                            </div>
                          </td>
                        </tr>
                      </table>
                    </div>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://movie.douban.com/chart/");
            assertThat(referer).isEqualTo("https://movie.douban.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "douban-movie",
                        "豆瓣电影新片榜",
                        "html",
                        "https://movie.douban.com/",
                        """
                                {
                                  "pageUrl": "https://movie.douban.com/chart/",
                                  "sourceName": "豆瓣电影新片榜",
                                  "referer": "https://movie.douban.com/",
                                  "itemSelector": ".article tr.item",
                                  "externalIdSelector": ".pl2 a",
                                  "externalIdAttribute": "href",
                                  "titleSelector": ".pl2 a",
                                  "urlSelector": ".pl2 a",
                                  "urlAttribute": "href",
                                  "imageSelector": "img",
                                  "imageAttribute": "src",
                                  "summarySelector": "p.pl",
                                  "hotSelector": "span.pl",
                                  "rawHeatTextSelector": "span.pl",
                                  "metricSelectors": {
                                    "rating": ".rating_nums",
                                    "comments": "span.pl"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem row = result.getFirst();
        assertThat(row.source()).isEqualTo("豆瓣电影新片榜");
        assertThat(row.title()).isEqualTo("新片榜样片");
        assertThat(row.url()).isEqualTo("https://movie.douban.com/subject/36902821/");
        assertThat(row.imageUrl()).isEqualTo("https://img1.doubanio.com/view/photo/s_ratio_poster/public/p291001.jpg");
        assertThat(row.description()).isEqualTo("2026-06-28 / 中国大陆 / 剧情 科幻");
        assertThat(row.externalId()).isEqualTo("https://movie.douban.com/subject/36902821/");
        assertThat(row.hot()).isEqualTo(27234D);
        assertThat(row.rawHeatText()).isEqualTo("(27234人评价)");
        assertThat(row.metricJson()).isEqualTo("{\"rating\":8.4,\"comments\":27234}");
    }

    @Test
    void fetchesDoubanGroupExploreFromConfiguredHtmlSource() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        String expectedYesterday = today.minusDays(1)
                .atTime(11, 31)
                .atZone(ZoneId.of("Asia/Shanghai"))
                .withZoneSameInstant(ZoneOffset.UTC)
                .format(DateTimeFormatter.ISO_INSTANT);
        String body = """
                <html>
                  <body>
                    <div class="article">
                      <div class="channel-item">
                        <div class="likes">111<br>喜欢</div>
                        <div class="bd">
                          <h3>
                            <a href="https://www.douban.com/group/topic/491982899/?_spm_id=MTQ5NTI4NjYx" target="_blank">
                              2026.6.26｜独自在书桌前过一天
                            </a>
                          </h3>
                          <div class="block">
                            <div class="pic">
                              <div class="pic-wrap">
                                <img src="https://img9.doubanio.com/view/group_topic/small/public/p737234604.jpg">
                              </div>
                            </div>
                            <p>健康、满足、平静、幸福，这样就很好</p>
                          </div>
                          <div class="source">
                            <span class="from">
                              来自<a href="https://www.douban.com/group/698362/" target="_blank">可以看看你的书桌吗小组</a>
                            </span>
                            <span class="pubtime">昨天11:31</span>
                          </div>
                        </div>
                      </div>
                    </div>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://www.douban.com/group/explore");
            assertThat(referer).isEqualTo("https://www.douban.com/group/explore");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "douban-group",
                        "豆瓣小组讨论精选",
                        "html",
                        "https://www.douban.com/group/explore",
                        """
                                {
                                  "pageUrl": "https://www.douban.com/group/explore",
                                  "sourceName": "豆瓣小组讨论精选",
                                  "referer": "https://www.douban.com/group/explore",
                                  "itemSelector": ".article .channel-item",
                                  "externalIdSelector": "h3 a",
                                  "externalIdAttribute": "href",
                                  "titleSelector": "h3 a",
                                  "urlSelector": "h3 a",
                                  "urlAttribute": "href",
                                  "imageSelector": ".pic-wrap img",
                                  "imageAttribute": "src",
                                  "summarySelector": ".block p",
                                  "authorSelector": ".from a",
                                  "hotSelector": ".likes",
                                  "rawHeatTextSelector": ".likes",
                                  "publishedAtSelector": "span.pubtime",
                                  "metricSelectors": {
                                    "likes": ".likes"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem row = result.getFirst();
        assertThat(row.source()).isEqualTo("豆瓣小组讨论精选");
        assertThat(row.title()).isEqualTo("2026.6.26｜独自在书桌前过一天");
        assertThat(row.url()).isEqualTo("https://www.douban.com/group/topic/491982899/?_spm_id=MTQ5NTI4NjYx");
        assertThat(row.imageUrl()).isEqualTo("https://img9.doubanio.com/view/group_topic/small/public/p737234604.jpg");
        assertThat(row.description()).isEqualTo("健康、满足、平静、幸福，这样就很好");
        assertThat(row.externalId()).isEqualTo("https://www.douban.com/group/topic/491982899/?_spm_id=MTQ5NTI4NjYx");
        assertThat(row.hot()).isEqualTo(111D);
        assertThat(row.rawHeatText()).isEqualTo("111 喜欢");
        assertThat(row.author()).isEqualTo("可以看看你的书桌吗小组");
        assertThat(row.metricJson()).isEqualTo("{\"likes\":111}");
        assertThat(row.publishedAt()).isEqualTo(expectedYesterday);
    }

    @Test
    void fetchesIthomeRankmFromConfiguredHtmlSource() {
        String body = """
                <html>
                  <body>
                    <div class="rank-box">
                      <div class="placeholder">
                        <a href="/html/971317.htm">
                          <img data-original="//img.ithome.com/newsuploadfiles/thumbnail/2026/7/971317_240.jpg" />
                          <span class="plc-title">IT之家热榜进入热点灵感池</span>
                          <span class="post-time">2026-07-01 19:22:34</span>
                          <span class="review-num">15评</span>
                        </a>
                      </div>
                    </div>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://m.ithome.com/rankm/");
            assertThat(referer).isEqualTo("https://m.ithome.com/rankm/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "ithome-rankm",
                        "IT之家热榜",
                        "html",
                        "https://m.ithome.com/rankm/",
                        """
                                {
                                  "pageUrl": "https://m.ithome.com/rankm/",
                                  "sourceName": "IT之家热榜",
                                  "referer": "https://m.ithome.com/rankm/",
                                  "itemSelector": ".rank-box .placeholder",
                                  "externalIdSelector": "a",
                                  "externalIdAttribute": "href",
                                  "titleSelector": ".plc-title",
                                  "urlSelector": "a",
                                  "urlAttribute": "href",
                                  "summarySelector": ".plc-title",
                                  "imageSelector": "img",
                                  "imageAttribute": "data-original",
                                  "hotSelector": ".review-num",
                                  "rawHeatTextSelector": ".review-num",
                                  "metricSelectors": {
                                    "commentCount": ".review-num"
                                  },
                                  "publishedAtSelector": "span.post-time"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem row = result.getFirst();
        assertThat(row.source()).isEqualTo("IT之家热榜");
        assertThat(row.title()).isEqualTo("IT之家热榜进入热点灵感池");
        assertThat(row.url()).isEqualTo("https://m.ithome.com/html/971317.htm");
        assertThat(row.imageUrl()).isEqualTo("https://img.ithome.com/newsuploadfiles/thumbnail/2026/7/971317_240.jpg");
        assertThat(row.description()).isEqualTo("IT之家热榜进入热点灵感池");
        assertThat(row.externalId()).isEqualTo("https://m.ithome.com/html/971317.htm");
        assertThat(row.hot()).isEqualTo(15D);
        assertThat(row.rawHeatText()).isEqualTo("15评");
        assertThat(row.metricJson()).isEqualTo("{\"commentCount\":15}");
        assertThat(row.publishedAt()).isEqualTo("2026-07-01T11:22:34Z");
    }

    @Test
    void fetchesGithubTrendingFromConfiguredHtmlSource() {
        String body = """
                <html>
                  <body>
                    <article class="Box-row">
                      <h2><a href="/openai/codex"> openai / codex </a></h2>
                      <p>Lightweight coding agent for product teams.</p>
                      <span itemprop="programmingLanguage">Java</span>
                      <a class="Link--muted" href="/openai/codex/stargazers">12,345</a>
                      <a class="Link--muted" href="/openai/codex/forks">678</a>
                      <span class="float-sm-right">256 stars today</span>
                    </article>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://github.com/trending?since=daily");
            assertThat(referer).isEqualTo("https://github.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "github-trending",
                        "GitHub Trending",
                        "html",
                        "https://github.com/trending",
                        """
                                {
                                  "pageUrl": "https://github.com/trending?since=daily",
                                  "sourceName": "GitHub Trending",
                                  "referer": "https://github.com/",
                                  "itemSelector": "article.Box-row",
                                  "externalIdSelector": "h2 a[href]",
                                  "externalIdAttribute": "href",
                                  "titleSelector": "h2 a[href]",
                                  "urlSelector": "h2 a[href]",
                                  "urlAttribute": "href",
                                  "summarySelector": "p",
                                  "hotSelector": "span.float-sm-right",
                                  "rawHeatTextSelector": "span.float-sm-right",
                                  "metricSelectors": {
                                    "starsToday": "span.float-sm-right",
                                    "totalStars": "a[href$='/stargazers']",
                                    "forks": "a[href$='/forks']",
                                    "language": "[itemprop=programmingLanguage]"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem row = result.getFirst();
        assertThat(row.source()).isEqualTo("GitHub Trending");
        assertThat(row.title()).isEqualTo("openai / codex");
        assertThat(row.url()).isEqualTo("https://github.com/openai/codex");
        assertThat(row.description()).isEqualTo("Lightweight coding agent for product teams.");
        assertThat(row.externalId()).isEqualTo("https://github.com/openai/codex");
        assertThat(row.hot()).isEqualTo(256D);
        assertThat(row.rawHeatText()).isEqualTo("256 stars today");
        assertThat(row.metricJson()).contains("\"starsToday\":256");
        assertThat(row.metricJson()).contains("\"totalStars\":12345");
        assertThat(row.metricJson()).contains("\"forks\":678");
        assertThat(row.metricJson()).contains("\"language\":\"Java\"");
    }

    @Test
    void fetchesIthomeXijiayiFromConfiguredHtmlSourceWithScriptTime() {
        String body = """
                <html>
                  <body>
                    <ol class="newslist">
                      <li>
                        <div class="newspic">
                          <a href="https://www.ithome.com/0/971/317.htm">
                            <img class="lazy" data-original="https://img.ithome.com/newsuploadfiles/thumbnail/2026/7/971317_240.jpg" />
                          </a>
                        </div>
                        <div class="newsbody">
                          <a href="https://www.ithome.com/0/971/317.htm">
                            <h2>Epic 喜加一：原价 3 元解谜作品免费领</h2>
                          </a>
                          <p class="hidden-xs">一款原价 3 元的物理解谜游戏正在 Epic 限免。</p>
                          <div class="newsbottom">
                            <div class="editor">
                              漾仔 <span class="dot">·</span>
                              <span class="time">
                                <script>
                                  jsDateDiff('2026/7/1 19:22:34')
                                </script>
                              </span>
                            </div>
                            <div class="comment">15评</div>
                          </div>
                        </div>
                      </li>
                    </ol>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://www.ithome.com/zt/xijiayi");
            assertThat(referer).isEqualTo("https://www.ithome.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "ithome-xijiayi",
                        "IT之家喜加一",
                        "html",
                        "https://www.ithome.com/",
                        """
                                {
                                  "pageUrl": "https://www.ithome.com/zt/xijiayi",
                                  "sourceName": "IT之家喜加一",
                                  "referer": "https://www.ithome.com/",
                                  "itemSelector": ".newslist li",
                                  "externalIdSelector": ".newsbody a",
                                  "externalIdAttribute": "href",
                                  "titleSelector": ".newsbody h2",
                                  "urlSelector": ".newsbody a",
                                  "urlAttribute": "href",
                                  "imageSelector": ".newspic img",
                                  "imageAttribute": "data-original",
                                  "summarySelector": ".newsbody p",
                                  "hotSelector": ".comment",
                                  "rawHeatTextSelector": ".comment",
                                  "publishedAtSelector": ".time script",
                                  "publishedAtAttribute": "data",
                                  "metricSelectors": {
                                    "commentCount": ".comment"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        HotspotFetchedItem row = result.getFirst();
        assertThat(row.source()).isEqualTo("IT之家喜加一");
        assertThat(row.title()).isEqualTo("Epic 喜加一：原价 3 元解谜作品免费领");
        assertThat(row.url()).isEqualTo("https://www.ithome.com/0/971/317.htm");
        assertThat(row.imageUrl()).isEqualTo("https://img.ithome.com/newsuploadfiles/thumbnail/2026/7/971317_240.jpg");
        assertThat(row.description()).isEqualTo("一款原价 3 元的物理解谜游戏正在 Epic 限免。");
        assertThat(row.externalId()).isEqualTo("https://www.ithome.com/0/971/317.htm");
        assertThat(row.hot()).isEqualTo(15D);
        assertThat(row.rawHeatText()).isEqualTo("15评");
        assertThat(row.metricJson()).isEqualTo("{\"commentCount\":15}");
        assertThat(row.publishedAt()).isEqualTo("2026-07-01T11:22:34Z");
    }

    @Test
    void fetchesSteamPlayerStatsFromConfiguredHtmlSource() {
        String body = """
                <html>
                  <body>
                    <table>
                      <tbody>
                        <tr class="player_count_row">
                          <td><span class="currentServers">552,417</span></td>
                          <td><span class="currentServers">1,435,035</span></td>
                          <td><a class="gameLink" href="https://store.steampowered.com/app/730/CounterStrike_2/">Counter-Strike 2</a></td>
                        </tr>
                        <tr class="player_count_row">
                          <td><span class="currentServers">299,001</span></td>
                          <td><span class="currentServers">612,000</span></td>
                          <td><a class="gameLink" href="https://store.steampowered.com/app/570/Dota_2/">Dota 2</a></td>
                        </tr>
                      </tbody>
                    </table>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> {
            assertThat(url).isEqualTo("https://store.steampowered.com/stats/stats/");
            assertThat(referer).isEqualTo("https://store.steampowered.com/");
            return body;
        });

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "steam-player-stats",
                        "Steam 当前玩家榜",
                        "html",
                        "https://store.steampowered.com/stats/",
                        """
                                {
                                  "pageUrl": "https://store.steampowered.com/stats/stats/",
                                  "sourceName": "Steam 当前玩家榜",
                                  "referer": "https://store.steampowered.com/",
                                  "itemSelector": "tr.player_count_row",
                                  "titleSelector": "a.gameLink",
                                  "urlSelector": "a.gameLink",
                                  "urlAttribute": "href",
                                  "summarySelector": "a.gameLink",
                                  "externalIdSelector": "a.gameLink",
                                  "externalIdAttribute": "href",
                                  "hotSelector": "td:first-child .currentServers",
                                  "rawHeatTextSelector": "td:first-child .currentServers",
                                  "metricSelectors": {
                                    "currentPlayers": "td:first-child .currentServers",
                                    "peakPlayers": "td:nth-child(2) .currentServers"
                                  }
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().source()).isEqualTo("Steam 当前玩家榜");
        assertThat(result.getFirst().title()).isEqualTo("Counter-Strike 2");
        assertThat(result.getFirst().url()).isEqualTo("https://store.steampowered.com/app/730/CounterStrike_2/");
        assertThat(result.getFirst().externalId()).isEqualTo("https://store.steampowered.com/app/730/CounterStrike_2/");
        assertThat(result.getFirst().hot()).isEqualTo(552417D);
        assertThat(result.getFirst().description()).isEqualTo("Counter-Strike 2");
        assertThat(result.getFirst().rawHeatText()).isEqualTo("552,417");
        assertThat(result.getFirst().metricJson()).isEqualTo("{\"currentPlayers\":552417,\"peakPlayers\":1435035}");
        assertThat(result.get(1).title()).isEqualTo("Dota 2");
        assertThat(result.get(1).metricJson()).isEqualTo("{\"currentPlayers\":299001,\"peakPlayers\":612000}");
    }

    @Test
    void configuredHtmlSummaryFallsBackToTitleWhenSummaryNodeIsMissing() {
        String body = """
                <html>
                  <body>
                    <a class="headline-card" href="/articles/finance-ai">
                      <h2>AI 金融应用进入投研工作流</h2>
                      <img src="//cdn.example.com/finance-ai.jpg" />
                    </a>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "finance-html",
                        "财经 HTML",
                        "html",
                        "https://finance.example.com/",
                        """
                                {
                                  "pageUrl": "https://finance.example.com/",
                                  "sourceName": "财经 HTML",
                                  "itemSelector": ".headline-card",
                                  "titleSelector": "h2",
                                  "urlSelector": "",
                                  "urlAttribute": "href",
                                  "summarySelector": "p",
                                  "imageSelector": "img",
                                  "imageAttribute": "src"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().title()).isEqualTo("AI 金融应用进入投研工作流");
        assertThat(result.getFirst().url()).isEqualTo("https://finance.example.com/articles/finance-ai");
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://cdn.example.com/finance-ai.jpg");
        assertThat(result.getFirst().description()).isEqualTo("AI 金融应用进入投研工作流");
    }

    @Test
    void configuredHtmlImageFallsBackToLazyAttributesAndSrcset() {
        String body = """
                <html>
                  <body>
                    <section class="hot-card">
                      <a class="title" href="/news/lazy-image">Lazy loaded media cards still provide covers</a>
                      <img data-original="/images/lazy-cover.jpg" />
                    </section>
                    <section class="hot-card">
                      <a class="title" href="/news/srcset-image">Srcset-only media cards should use the largest candidate</a>
                      <img srcset="/images/small-cover.jpg 320w, https://cdn.example.com/images/large-cover.jpg 960w" />
                    </section>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "lazy-html",
                        "Lazy HTML",
                        "html",
                        "https://example.com/",
                        """
                                {
                                  "pageUrl": "https://example.com/hot",
                                  "sourceName": "Lazy HTML",
                                  "itemSelector": ".hot-card",
                                  "titleSelector": ".title",
                                  "urlSelector": ".title",
                                  "urlAttribute": "href",
                                  "imageSelector": "img"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().imageUrl()).isEqualTo("https://example.com/images/lazy-cover.jpg");
        assertThat(result.get(1).imageUrl()).isEqualTo("https://cdn.example.com/images/large-cover.jpg");
    }

    @Test
    void configuredHtmlParsesChineseRelativeMinuteTimes() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        String expectedYesterday = today.minusDays(1)
                .atTime(18, 43)
                .atZone(ZoneId.of("Asia/Shanghai"))
                .withZoneSameInstant(ZoneOffset.UTC)
                .format(DateTimeFormatter.ISO_INSTANT);
        String expectedToday = today
                .atTime(5, 57)
                .atZone(ZoneId.of("Asia/Shanghai"))
                .withZoneSameInstant(ZoneOffset.UTC)
                .format(DateTimeFormatter.ISO_INSTANT);
        String body = """
                <html>
                  <body>
                    <a class="headline-card" href="/news/103255803.html">
                      <h2>晚间公告｜7月1日这些公告有看头</h2>
                      <span class="news_hot">50923</span>
                      <span class="published">昨天 18:43</span>
                    </a>
                    <a class="headline-card" href="/brief/103256235.html">
                      <h2>基金把脉下半年投资风向：AI主题转向业绩驱动</h2>
                      <span class="published">今天 05:57</span>
                    </a>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "yicai-like-html",
                        "第一财经类 HTML",
                        "html",
                        "https://www.yicai.com/",
                        """
                                {
                                  "pageUrl": "https://www.yicai.com/",
                                  "sourceName": "第一财经类 HTML",
                                  "itemSelector": ".headline-card",
                                  "titleSelector": "h2",
                                  "urlSelector": "",
                                  "urlAttribute": "href",
                                  "summarySelector": "p",
                                  "hotSelector": ".news_hot",
                                  "publishedAtSelector": ".published"
                                }
                                """
                ),
                5
        );

        assertThat(result).hasSize(2);
        assertThat(result.getFirst().publishedAt()).isEqualTo(expectedYesterday);
        assertThat(result.get(1).publishedAt()).isEqualTo(expectedToday);
    }

    @Test
    void configuredHtmlParsesChineseRelativeDurationTimes() {
        java.time.ZonedDateTime before = java.time.ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))
                .withSecond(0)
                .withNano(0);
        String body = """
                <html>
                  <body>
                    <a class="headline-card" href="/news/just-now">
                      <h2>突发热点进入创作观察池</h2>
                      <span class="published">刚刚</span>
                    </a>
                    <a class="headline-card" href="/news/minutes-ago">
                      <h2>平台热榜五分钟前出现新话题</h2>
                      <span class="published">5分钟前</span>
                    </a>
                    <a class="headline-card" href="/news/hours-ago">
                      <h2>两小时前的热点仍在发酵</h2>
                      <span class="published">2小时前</span>
                    </a>
                  </body>
                </html>
                """;
        HotspotFetchClient service = new HotspotFetchClient((url, referer) -> body);

        List<HotspotFetchedItem> result = fetchItems(service, new HotspotFetchChannelDTO(
                        "relative-duration-html",
                        "相对时间 HTML",
                        "html",
                        "https://www.example.com/",
                        """
                                {
                                  "pageUrl": "https://www.example.com/",
                                  "sourceName": "相对时间 HTML",
                                  "itemSelector": ".headline-card",
                                  "titleSelector": "h2",
                                  "urlSelector": "",
                                  "urlAttribute": "href",
                                  "publishedAtSelector": ".published"
                                }
                                """
                ),
                5
        );
        java.time.ZonedDateTime after = java.time.ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))
                .withSecond(0)
                .withNano(0);

        assertThat(result).hasSize(3);
        assertThat(result.get(0).publishedAt()).isNotBlank();
        assertThat(result.get(1).publishedAt()).isNotBlank();
        assertThat(result.get(2).publishedAt()).isNotBlank();
        assertThat(java.time.Instant.parse(result.get(0).publishedAt()))
                .isBetween(before.toInstant(), after.toInstant());
        assertThat(java.time.Instant.parse(result.get(1).publishedAt()))
                .isBetween(before.minusMinutes(5).toInstant(), after.minusMinutes(5).toInstant());
        assertThat(java.time.Instant.parse(result.get(2).publishedAt()))
                .isBetween(before.minusHours(2).toInstant(), after.minusHours(2).toInstant());
    }

    private Map<String, String> queryParams(URI uri) {
        TreeMap<String, String> result = new TreeMap<>();
        String query = uri.getRawQuery();
        assertThat(query).isNotBlank();
        for (String part : query.split("&")) {
            int index = part.indexOf('=');
            String key = index < 0 ? part : part.substring(0, index);
            String value = index < 0 ? "" : part.substring(index + 1);
            result.put(
                    URLDecoder.decode(key, StandardCharsets.UTF_8),
                    URLDecoder.decode(value, StandardCharsets.UTF_8)
            );
        }
        return result;
    }

    private String clsSign(Map<String, String> query) {
        TreeMap<String, String> sorted = new TreeMap<>(query);
        sorted.remove("sign");
        StringBuilder payload = new StringBuilder();
        sorted.forEach((key, value) -> {
            if (!payload.isEmpty()) {
                payload.append('&');
            }
            payload.append(key).append('=').append(value);
        });
        return hexDigest("MD5", hexDigest("SHA-1", payload.toString()));
    }

    private String hexDigest(String algorithm, String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance(algorithm);
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private List<HotspotFetchedItem> fetchItems(
            HotspotFetchClient service,
            HotspotFetchChannelDTO channel,
            int limit
    ) {
        String mode = channel == null ? "" : channel.collectMode();
        if ("json".equals(mode)) {
            return service.fetchJsonApi(channel, limit).items();
        }
        if ("html".equals(mode)) {
            return service.fetchHtml(channel, limit).items();
        }
        String config = channel == null ? "" : channel.rawConfigJson();
        if (config != null && (config.contains("\"bridgeType\"")
                || config.contains("\"bridgeBaseUrl\"")
                || config.contains("\"route\"")
                || config.contains("\"sampleRoute\"")
                || config.contains("\"sampleRouteTemplate\"")
                || config.contains("\"bridgeInstance\""))) {
            return service.fetchBridgeFeed(channel, limit).items();
        }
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
