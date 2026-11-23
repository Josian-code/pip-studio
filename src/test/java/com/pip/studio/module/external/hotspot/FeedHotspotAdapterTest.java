package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FeedHotspotAdapterTest {

    @Test
    void removesOnlyTheGeneratedAttachmentFromAnExactXSummary() {
        String url = "https://x.com/ai_xiaomu/status/2124123137562574940";
        String quote = "https://x.com/i/article/2124052625788461056";
        String text = "作者写的 Media";
        String html = "<p>" + text + "</p><p><a href='https://video.twimg.com/demo.mp4?tag&#61;29'>Media</a></p>"
                + "<blockquote><a href='" + quote + "'>" + quote + "</a></blockquote>";
        String summary = text + " Media " + quote;
        assertThat(HotspotFeedContentPolicy.displaySummary(url, summary, html)).isEqualTo(text + " " + quote);
        assertThat(HotspotFeedContentPolicy.displaySummary(url, "原文 Media", html)).isEqualTo("原文 Media");
        assertThat(HotspotFeedContentPolicy.displaySummary("https://example.org", summary, html)).isEqualTo(summary);
    }

    @Test
    void discoversAlternateAfterBrokenCandidateAndExtractsEmptyFeedMetadata() {
        var adapter = FeedHotspotAdapter.withBodyLoader((url, referer) -> {
            if (url.endsWith("/broken")) return "<rss>not a valid feed";
            if (url.endsWith("/empty")) return """
                    <rss version="2.0"><channel><title>Actual feed</title><description>Feed description</description>
                    <link>https://example.com/home</link><image><url>https://example.com/icon.png</url></image></channel></rss>
                    """;
            return """
                    <html><head>
                    <link rel="alternate" type="application/rss+xml" href="/broken">
                    <link rel="alternate" type="application/rss+xml" href="/empty">
                    </head></html>
                    """;
        });
        var result = adapter.fetch(new HotspotFetchChannelDTO("test", "Fallback", "rss", "https://example.com",
                "{\"feedUrl\":\"https://example.com\"}"), 5);
        assertThat(result.items()).isEmpty();
        var diagnostic = com.pip.studio.common.util.JsonPayloads.parseJson(result.diagnosticJson());
        assertThat(diagnostic.path("feedParsed").asBoolean()).isTrue();
        assertThat(diagnostic.path("feedCandidates")).hasSize(2);
        assertThat(diagnostic.path("resolvedFeedUrl").asText()).isEqualTo("https://example.com/empty");
        assertThat(diagnostic.path("feedMetadata").path("title").asText()).isEqualTo("Actual feed");
        assertThat(diagnostic.path("feedMetadata").path("iconUrl").asText()).isEqualTo("https://example.com/icon.png");
    }

    @Test
    void forwardsConfiguredPublicHeadersToFeedRequests() {
        AtomicReference<HotspotConfiguredRequest> captured = new AtomicReference<>();
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request -> {
            captured.set(request);
            return new HotspotConfiguredRequest.Response(
                    """
                            <?xml version="1.0" encoding="UTF-8"?>
                            <rss version="2.0">
                              <channel>
                                <item>
                                  <title>Configured feed header</title>
                                  <link>https://example.com/header</link>
                                  <guid>configured-feed-header</guid>
                                </item>
                              </channel>
                            </rss>
                            """.getBytes(StandardCharsets.UTF_8),
                    200,
                    Map.of("Content-Type", List.of("application/rss+xml")),
                    request.url(),
                    1L
            );
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "configured-feed-header",
                        "Configured feed header",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed.xml\","
                                + "\"headers\":{\"User-Agent\":\"Pip-Studio/1.0\","
                                + "\"Accept-Language\":\"zh-CN\"}}"
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        assertThat(captured.get().headers()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "User-Agent", "Pip-Studio/1.0",
                "Accept-Language", "zh-CN"
        ));
    }

    @Test
    void fetchesConfiguredRssItemsWithoutDelegatingToHotspotFetchClient() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/">
                  <channel>
                    <item>
                      <title>Adapter parses feed sources directly</title>
                      <link>/news/adapter-feed</link>
                      <description><![CDATA[<p>Adapter owned feed parsing keeps source onboarding simple.</p><img src="/img/feed.jpg" />]]></description>
                      <content:encoded><![CDATA[
                        <p>Long-form article text should not become the hotspot list summary.</p>
                        <p>When a feed contains full article content, the adapter must keep only a short summary for list use. <a href="/docs/rss">Read more</a></p>
                        <p>This paragraph intentionally makes the source payload much longer than the list summary limit.</p>
                        <script>alert('unsafe')</script>
                      ]]></content:encoded>
                      <pubDate>Wed, 01 Jul 2026 08:15:00 GMT</pubDate>
                      <guid>feed-1</guid>
                      <enclosure url="https://example.com/media/feed-1.mp3" type="audio/mpeg" length="4096" />
                    </item>
                  </channel>
                </rss>
                """;
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withBodyLoader((url, referer) -> {
            assertThat(url).isEqualTo("https://example.com/feed.xml");
            assertThat(referer).isEqualTo("https://example.com/");
            return body;
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "example-tech-rss",
                        "Example Tech",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed.xml\",\"referer\":\"https://example.com/\",\"sourceName\":\"Example Tech\",\"queryMatched\":true}"
                ),
                5
        );

        assertThat(result.partial()).isFalse();
        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.source()).isEqualTo("Example Tech");
        assertThat(item.title()).isEqualTo("Adapter parses feed sources directly");
        assertThat(item.url()).isEqualTo("https://example.com/news/adapter-feed");
        assertThat(item.imageUrl()).isEqualTo("https://example.com/img/feed.jpg");
        assertThat(item.media())
                .extracting(media -> media.type())
                .contains("image", "audio");
        assertThat(item.media())
                .filteredOn(media -> "audio".equals(media.type()))
                .singleElement()
                .satisfies(media -> {
                    assertThat(media.sourceUrl()).isEqualTo("https://example.com/media/feed-1.mp3");
                    assertThat(media.sizeBytes()).isEqualTo(4096L);
                });
        assertThat(item.description()).isEqualTo("Adapter owned feed parsing keeps source onboarding simple.");
        assertThat(item.contentFormat()).isEqualTo("html");
        assertThat(item.contentBody()).contains("Long-form article text");
        assertThat(item.contentBody()).contains("https://example.com/docs/rss");
        assertThat(item.contentBody()).doesNotContain("<script");
        assertThat(item.contentBody()).doesNotContain("alert(");
        assertThat(item.publishedAt()).isEqualTo("2026-07-01T08:15:00Z");
        assertThat(item.externalId()).isEqualTo("feed-1");
        assertThat(result.diagnosticJson())
                .contains("\"feedParser\"")
                .contains("\"selectedEngine\":\"rome\"");
    }

    @Test
    void extractsTwitterVideoAndPosterFromFeedHtmlBeforeContentSanitizing() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>Commentary post with native video</title>
                      <link>https://x.com/TrumpDailyPosts/status/1</link>
                      <description><![CDATA[
                        &#34;I am Giorgia&#34; &#34;They can&#39;t take it away from me&#34;<br />
                        <video
                          src="https://video.twimg.com/amplify_video/1/vid/avc1/1280x720/demo.mp4?tag=21"
                          poster="https://pbs.twimg.com/amplify_video_thumb/1/img/demo.jpg"
                          width="1280"
                          height="720">
                        </video>
                      ]]></description>
                      <guid>twitter-video-1</guid>
                    </item>
                  </channel>
                </rss>
                """;
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withBodyLoader((url, referer) -> body);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "twitter-commentary",
                        "Twitter Commentary",
                        "rss",
                        "https://x.com/TrumpDailyPosts",
                        "{\"feedUrl\":\"https://example.com/twitter.xml\"}"
                ),
                5
        );

        assertThat(result.items()).singleElement().satisfies(item -> {
            assertThat(item.imageUrl())
                    .isEqualTo("https://pbs.twimg.com/amplify_video_thumb/1/img/demo.jpg");
            assertThat(item.description())
                    .isEqualTo("\"I am Giorgia\" \"They can't take it away from me\"");
            assertThat(item.contentBody())
                    .contains("<video")
                    .contains("https://video.twimg.com/amplify_video/1/vid/avc1/1280x720/demo.mp4")
                    .doesNotContain("script");
            assertThat(item.media())
                    .filteredOn(media -> "video".equals(media.type()))
                    .singleElement()
                    .satisfies(media -> {
                        assertThat(media.sourceUrl())
                                .isEqualTo("https://video.twimg.com/amplify_video/1/vid/avc1/1280x720/demo.mp4?tag=21");
                        assertThat(media.mimeType()).isEqualTo("video/mp4");
                        assertThat(media.width()).isEqualTo(1280);
                        assertThat(media.height()).isEqualTo(720);
            });
            assertThat(item.media())
                    .filteredOn(media -> "image".equals(media.type()))
                    .extracting(media -> media.sourceUrl())
                    .contains("https://pbs.twimg.com/amplify_video_thumb/1/img/demo.jpg");
        });
    }

    @Test
    void extractsEveryImageFromFeedHtmlGallery() {
        String images = java.util.stream.IntStream.rangeClosed(1, 10)
                .mapToObj(index -> "<img src='/photos/" + index + ".jpg'>")
                .collect(java.util.stream.Collectors.joining());
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>Daily photo gallery</title>
                      <link>https://example.com/gallery/1</link>
                      <description><![CDATA[<p>Ten photos from today's gallery.</p>%s]]></description>
                      <guid>gallery-1</guid>
                    </item>
                  </channel>
                </rss>
                """.formatted(images);
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withBodyLoader((url, referer) -> body);

        HotspotFetchedItem item = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "daily-photo-gallery",
                        "Daily photo gallery",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed.xml\"}"
                ),
                5
        ).items().getFirst();

        assertThat(item.media())
                .filteredOn(media -> "image".equals(media.type()))
                .hasSize(10);
    }

    @Test
    void fallsBackToCompatibleItemsWhenRomeDropsNestedHtmlTitles() {
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request ->
                new HotspotConfiguredRequest.Response(
                        """
                                <?xml version="1.0" encoding="UTF-8"?>
                                <rss version="2.0">
                                  <channel>
                                    <title>Nested title feed</title>
                                    <item>
                                      <title><a href="/news/nested-title">Nested title remains readable</a></title>
                                      <link>https://example.com/news/nested-title</link>
                                      <guid isPermaLink="true">https://example.com/news/nested-title</guid>
                                      <pubDate>Fri, 24 Jul 2026 08:00:00 GMT</pubDate>
                                    </item>
                                  </channel>
                                </rss>
                                """.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("application/rss+xml; charset=UTF-8")),
                        request.url(),
                        5L
                )
        );

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "nested-title-feed",
                        "Nested title feed",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed.xml\"}"
                ),
                5
        );

        assertThat(result.items()).extracting(HotspotFetchedItem::title)
                .containsExactly("Nested title remains readable");
    }

    @Test
    void derivesABoundedTitleWhenAFeedItemOnlyProvidesContent() {
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request ->
                new HotspotConfiguredRequest.Response(
                        """
                                <?xml version="1.0" encoding="UTF-8"?>
                                <rss version="2.0">
                                  <channel>
                                    <title>Content-only feed</title>
                                    <item>
                                      <title></title>
                                      <link>https://example.com/posts/content-only</link>
                                      <description><![CDATA[
                                        <p>This content-only item remains useful even when its upstream title is empty.</p>
                                        <p>The remaining paragraph must not make the generated title unbounded.</p>
                                      ]]></description>
                                      <guid>content-only-1</guid>
                                    </item>
                                  </channel>
                                </rss>
                                """.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("application/rss+xml; charset=UTF-8")),
                        request.url(),
                        5L
                )
        );

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "content-only-feed",
                        "Content-only feed",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed.xml\"}"
                ),
                5
        );

        assertThat(result.items()).singleElement().satisfies(item -> {
            assertThat(item.title()).startsWith("This content-only item remains useful");
            assertThat(item.title().length()).isLessThanOrEqualTo(120);
        });
    }

    @Test
    void extractsItunesEpisodeArtworkIntoTheUnifiedMediaList() {
        String artworkUrl = "https://i.typlog.com/podcast/episode.jpg?x-oss-process="
                + "image/auto-orient,1/interlace,1/resize,m_fill,w_1920,h_1920/format,jpg";
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
                  <channel>
                    <item>
                      <title>Podcast episode artwork</title>
                      <link>https://example.com/episodes/19</link>
                      <guid>episode-19</guid>
                      <itunes:image href="%s" />
                      <enclosure url="https://example.com/audio/19.mp3" type="audio/mpeg" length="4096" />
                    </item>
                  </channel>
                </rss>
                """.formatted(artworkUrl);
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withBodyLoader((url, referer) -> body);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "typlog-podcast",
                        "Typlog Podcast",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed/audio.xml\"}"
                ),
                5
        );

        assertThat(result.items()).singleElement().satisfies(item -> {
            assertThat(item.imageUrl()).isEqualTo(artworkUrl);
            assertThat(item.media())
                    .extracting(media -> media.type())
                    .contains("image", "audio");
            assertThat(item.media())
                    .filteredOn(media -> "image".equals(media.type()))
                    .extracting(media -> media.sourceUrl())
                    .contains(artworkUrl);
        });
    }

    @Test
    void keepsPermanentRedirectAsStableResolvedFeedUrl() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>Final feed URL</title>
                      <link>https://feeds.example.com/item</link>
                      <guid>final-feed-url</guid>
                    </item>
                  </channel>
                </rss>
                """;
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withResponseLoader((url, referer) ->
                new HotspotConfiguredRequest.Response(
                        body.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of(),
                        "https://feeds.example.com/main.xml",
                        12L,
                        List.of(new HotspotConfiguredRequest.RedirectHop(
                                301,
                                "https://example.com/redirect",
                                "https://feeds.example.com/main.xml"
                        ))
                ));

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "redirect-feed",
                        "Redirect Feed",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/redirect\"}"
                ),
                5
        );

        assertThat(result.diagnosticJson())
                .contains("\"finalRequestUrl\":\"https://feeds.example.com/main.xml\"")
                .contains("\"permanentRedirectUrl\":\"https://feeds.example.com/main.xml\"")
                .contains("\"resolvedFeedUrl\":\"https://feeds.example.com/main.xml\"");
    }

    @Test
    void keepsConfiguredFeedIdentityAcrossTemporaryRedirect() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>Temporary feed URL</title>
                      <link>https://feeds.example.com/item</link>
                      <guid>temporary-feed-url</guid>
                    </item>
                  </channel>
                </rss>
                """;
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withResponseLoader((url, referer) ->
                new HotspotConfiguredRequest.Response(
                        body.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of(),
                        "https://cdn.example.com/signed.xml?expires=123",
                        12L,
                        List.of(new HotspotConfiguredRequest.RedirectHop(
                                302,
                                "https://example.com/feed.xml",
                                "https://cdn.example.com/signed.xml?expires=123"
                        ))
                ));

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "temporary-redirect-feed",
                        "Temporary Redirect Feed",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed.xml\"}"
                ),
                5
        );

        assertThat(result.diagnosticJson())
                .contains("\"finalRequestUrl\":\"https://cdn.example.com/signed.xml?expires=123\"")
                .contains("\"permanentRedirectUrl\":\"\"")
                .contains("\"resolvedFeedUrl\":\"https://example.com/feed.xml\"");
    }

    @Test
    void sendsConditionalHeadersAndTreats304AsSuccessfulNoChange() {
        AtomicReference<HotspotConfiguredRequest> captured = new AtomicReference<>();
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request -> {
            captured.set(request);
            return new HotspotConfiguredRequest.Response(
                    new byte[0],
                    304,
                    Map.of(
                            "ETag", List.of("\"feed-v2\""),
                            "Last-Modified", List.of("Tue, 14 Jul 2026 01:00:00 GMT")
                    ),
                    request.url(),
                    18L
            );
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "conditional-feed",
                        "Conditional Feed",
                        "rss",
                        "https://example.com/",
                        """
                                {
                                  "feedUrl": "https://example.com/feed.xml",
                                  "fetchCheckpoint": {
                                    "parserRevision": "%s",
                                    "etag": "\\"feed-v1\\"",
                                    "lastModified": "Mon, 13 Jul 2026 01:00:00 GMT"
                                  }
                                }
                                """.formatted(FeedHotspotAdapter.FEED_PARSER_CHECKPOINT_REVISION)
                ),
                20
        );

        assertThat(captured.get().runtimeHeaders())
                .containsEntry("If-None-Match", "\"feed-v1\"")
                .containsEntry("If-Modified-Since", "Mon, 13 Jul 2026 01:00:00 GMT");
        assertThat(result.notModified()).isTrue();
        assertThat(result.statusCode()).isEqualTo(304);
        assertThat(result.payloadBytes()).isZero();
        assertThat(result.durationMillis()).isEqualTo(18L);
        assertThat(result.partial()).isFalse();
        assertThat(result.items()).isEmpty();
        assertThat(result.diagnosticJson())
                .contains("\"etag\":\"\\\"feed-v2\\\"\"")
                .contains("\"parserRevision\":\"" + FeedHotspotAdapter.FEED_PARSER_CHECKPOINT_REVISION + "\"")
                .contains("\"notModified\":true");
    }

    @Test
    void ignoresConditionalHeadersFromAnOlderParserRevision() {
        AtomicReference<HotspotConfiguredRequest> captured = new AtomicReference<>();
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request -> {
            captured.set(request);
            return new HotspotConfiguredRequest.Response(
                    """
                            <rss version="2.0"><channel><item>
                              <title>Refetched after parser upgrade</title>
                              <link>https://example.com/refetched</link>
                            </item></channel></rss>
                            """,
                    Map.of("ETag", List.of("\"feed-v2\"")),
                    request.url()
            );
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "outdated-parser-feed",
                        "Outdated Parser Feed",
                        "rss",
                        "https://example.com/",
                        """
                                {
                                  "feedUrl": "https://example.com/feed.xml",
                                  "fetchCheckpoint": {
                                    "etag": "\\"feed-v1\\"",
                                    "lastModified": "Mon, 13 Jul 2026 01:00:00 GMT"
                                  }
                                }
                                """
                ),
                20
        );

        assertThat(captured.get().runtimeHeaders()).isEmpty();
        assertThat(result.items()).singleElement()
                .extracting(HotspotFetchedItem::title)
                .isEqualTo("Refetched after parser upgrade");
        assertThat(result.diagnosticJson())
                .contains("\"parserRevision\":\"" + FeedHotspotAdapter.FEED_PARSER_CHECKPOINT_REVISION + "\"");
    }

    @Test
    void parsesJsonFeedThroughRssCollectionMode() {
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request ->
                new HotspotConfiguredRequest.Response(
                        """
                                {
                                  "version": "https://jsonfeed.org/version/1.1",
                                  "title": "Example JSON Feed",
                                  "items": [
                                    {
                                      "id": "json-feed-1",
                                      "url": "https://example.com/posts/json-feed-1",
                                      "title": "JSON Feed enters the unified discovery pipeline",
                                      "content_html": "<p>JSON Feed content with <strong>safe HTML</strong>.</p>",
                                      "summary": "JSON Feed summary",
                                      "image": "https://example.com/images/json-feed.jpg",
                                      "date_published": "2026-07-14T01:30:00Z",
                                      "authors": [
                                        {
                                          "name": "Example Author",
                                          "url": "https://example.com/authors/example",
                                          "avatar": "https://example.com/authors/example.png"
                                        },
                                        {"name": "Second Author"}
                                      ],
                                      "attachments": [
                                        {
                                          "url": "https://example.com/media/demo.mp3",
                                          "mime_type": "audio/mpeg",
                                          "title": "Audio edition",
                                          "size_in_bytes": 1024,
                                          "duration_in_seconds": 30
                                        },
                                        {
                                          "url": "https://example.com/media/demo.mp4",
                                          "mime_type": "video/mp4",
                                          "title": "Video edition"
                                        }
                                      ]
                                    }
                                  ]
                                }
                                """.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("application/feed+json; charset=utf-8")),
                        request.url(),
                        9L
                )
        );

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "json-feed",
                        "JSON Feed",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed.json\"}"
                ),
                10
        );

        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.externalId()).isEqualTo("json-feed-1");
        assertThat(item.title()).isEqualTo("JSON Feed enters the unified discovery pipeline");
        assertThat(item.author()).isEqualTo("Example Author");
        assertThat(item.imageUrl()).isEqualTo("https://example.com/images/json-feed.jpg");
        assertThat(item.authors())
                .extracting(author -> author.name())
                .containsExactly("Example Author", "Second Author");
        assertThat(item.authors().getFirst().url())
                .isEqualTo("https://example.com/authors/example");
        assertThat(item.media())
                .extracting(media -> media.type())
                .contains("image", "audio", "video");
        assertThat(item.media())
                .filteredOn(media -> "audio".equals(media.type()))
                .singleElement()
                .satisfies(media -> {
                    assertThat(media.sizeBytes()).isEqualTo(1024L);
                    assertThat(media.durationSeconds()).isEqualTo(30L);
                });
        assertThat(item.contentFormat()).isEqualTo("html");
        assertThat(result.diagnosticJson()).contains("\"feedFormat\":\"json-feed\"");
    }

    @Test
    void rejectsNonFeedJsonAsUpstreamEmptyInsteadOfParserDefect() {
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request ->
                new HotspotConfiguredRequest.Response(
                        "{\"code\":404,\"msg\":\"404 Not Found\"}".getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("application/json")),
                        request.url(),
                        5L
                )
        );

        assertThatThrownBy(() -> adapter.fetch(
                new HotspotFetchChannelDTO(
                        "obsolete-json",
                        "Obsolete JSON endpoint",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/atom.xml\"}"
                ),
                10
        )).isInstanceOf(BusinessException.class)
                .satisfies(error -> {
                    BusinessException exception = (BusinessException) error;
                    assertThat(exception.getCodeInt()).isEqualTo(Code.HOTSPOT_SOURCE_EMPTY_RESULT.getCode());
                    assertThat(exception.getMessage())
                            .contains("非 Feed JSON")
                            .contains("business_status=404");
                });
    }

    @Test
    void discoversFeedFromHtmlLandingPageBeforeParsing() {
        AtomicInteger requests = new AtomicInteger();
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request -> {
            if (requests.getAndIncrement() == 0) {
                return new HotspotConfiguredRequest.Response(
                        """
                                <!doctype html>
                                <html>
                                  <head>
                                    <link rel="alternate" type="application/rss+xml" href="/feed.xml">
                                  </head>
                                  <body>Example site</body>
                                </html>
                                """.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("text/html; charset=utf-8")),
                        "https://example.com/news",
                        5L
                );
            }
            assertThat(request.url()).isEqualTo("https://example.com/feed.xml");
            return new HotspotConfiguredRequest.Response(
                    """
                            <?xml version="1.0" encoding="UTF-8"?>
                            <rss version="2.0">
                              <channel>
                                <item>
                                  <title>HTML feed discovery works</title>
                                  <link>https://example.com/posts/discovered</link>
                                  <guid>discovered-1</guid>
                                </item>
                              </channel>
                            </rss>
                            """.getBytes(StandardCharsets.UTF_8),
                    200,
                    Map.of("Content-Type", List.of("application/rss+xml; charset=utf-8")),
                    request.url(),
                    7L
            );
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "html-discovery",
                        "HTML Discovery",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/news\"}"
                ),
                10
        );

        assertThat(requests.get()).isEqualTo(2);
        assertThat(result.items()).extracting(HotspotFetchedItem::title)
                .containsExactly("HTML feed discovery works");
        assertThat(result.diagnosticJson())
                .contains("\"htmlDiscovered\":true")
                .contains("\"resolvedFeedUrl\":\"https://example.com/feed.xml\"");
    }

    @Test
    void parsesAtomFeedEvenWhenTheServerMislabelsItAsHtml() {
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request ->
                new HotspotConfiguredRequest.Response(
                        """
                                <?xml version="1.0" encoding="UTF-8"?>
                                <feed xmlns="http://www.w3.org/2005/Atom">
                                  <title>Mislabelled Atom feed</title>
                                  <entry>
                                    <title>Atom content remains available</title>
                                    <link href="https://example.com/posts/atom" />
                                    <id>mislabelled-atom-1</id>
                                    <updated>2026-07-25T08:00:00Z</updated>
                                  </entry>
                                </feed>
                                """.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("text/html; charset=utf-8")),
                        request.url(),
                        5L
                )
        );

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "mislabelled-atom",
                        "Mislabelled Atom feed",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/posts.atom\"}"
                ),
                5
        );

        assertThat(result.items()).extracting(HotspotFetchedItem::title)
                .containsExactly("Atom content remains available");
    }

    @Test
    void reportsHtmlWithoutDiscoverableFeedAsUnavailableSource() {
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request ->
                new HotspotConfiguredRequest.Response(
                        "<!doctype html><html><head><title>Feed removed</title></head></html>"
                                .getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("text/html; charset=utf-8")),
                        request.url(),
                        5L
                )
        );

        assertThatThrownBy(() -> adapter.fetch(
                new HotspotFetchChannelDTO(
                        "obsolete-html",
                        "Obsolete HTML feed",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed.xml\"}"
                ),
                10
        )).isInstanceOf(BusinessException.class)
                .satisfies(error -> {
                    BusinessException exception = (BusinessException) error;
                    assertThat(exception.getCodeInt()).isEqualTo(Code.HOTSPOT_SOURCE_EMPTY_RESULT.getCode());
                    assertThat(exception.getMessage())
                            .contains("RSS 来源未提供可用 Feed")
                            .contains("页面未发现");
                });
    }

    @Test
    void reportsDiscoveredFeedThatStillReturnsHtmlAsUnavailableSource() {
        AtomicInteger requests = new AtomicInteger();
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request -> {
            if (requests.getAndIncrement() == 0) {
                return new HotspotConfiguredRequest.Response(
                        """
                                <!doctype html>
                                <html>
                                  <head>
                                    <link rel="alternate" type="application/rss+xml" href="/feed/">
                                  </head>
                                </html>
                                """.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("text/html; charset=utf-8")),
                        request.url(),
                        5L
                );
            }
            return new HotspotConfiguredRequest.Response(
                    "<!doctype html><html><head><title>Broken feed route</title></head></html>"
                            .getBytes(StandardCharsets.UTF_8),
                    200,
                    Map.of("Content-Type", List.of("text/html; charset=utf-8")),
                    request.url(),
                    5L
            );
        });

        assertThatThrownBy(() -> adapter.fetch(
                new HotspotFetchChannelDTO(
                        "discovery-loop",
                        "Discovery loop",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed\"}"
                ),
                10
        )).isInstanceOf(BusinessException.class)
                .satisfies(error -> {
                    BusinessException exception = (BusinessException) error;
                    assertThat(exception.getCodeInt()).isEqualTo(Code.HOTSPOT_SOURCE_EMPTY_RESULT.getCode());
                    assertThat(exception.getMessage())
                            .contains("RSS 来源未提供可用 Feed")
                            .contains("自动发现地址仍返回 HTML");
                });
        assertThat(requests.get()).isEqualTo(2);
    }

    @Test
    void reportsSitemapXmlAsUnavailableFeedSource() {
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request ->
                new HotspotConfiguredRequest.Response(
                        """
                                <?xml version="1.0" encoding="UTF-8"?>
                                <urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
                                  <url><loc>https://example.com/posts/one</loc></url>
                                </urlset>
                                """.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("text/xml; charset=UTF-8")),
                        request.url(),
                        5L
                )
        );

        assertThatThrownBy(() -> adapter.fetch(
                new HotspotFetchChannelDTO(
                        "sitemap-feed",
                        "Sitemap Feed",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/sitemap.xml\"}"
                ),
                10
        )).isInstanceOf(BusinessException.class)
                .satisfies(error -> {
                    BusinessException exception = (BusinessException) error;
                    assertThat(exception.getCodeInt()).isEqualTo(Code.HOTSPOT_SOURCE_EMPTY_RESULT.getCode());
                    assertThat(exception.getMessage()).contains("Sitemap");
                });
    }

    @Test
    void reportsPhpWarningPageAsUnavailableFeedSource() {
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request ->
                new HotspotConfiguredRequest.Response(
                        """
                                <br />
                                <b>Warning</b>: Undefined array key "category_name" in FeedPlugin.php
                                """.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("application/rss+xml; charset=UTF-8")),
                        request.url(),
                        5L
                )
        );

        assertThatThrownBy(() -> adapter.fetch(
                new HotspotFetchChannelDTO(
                        "warning-feed",
                        "Warning Feed",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed/\"}"
                ),
                10
        )).isInstanceOf(BusinessException.class)
                .satisfies(error -> {
                    BusinessException exception = (BusinessException) error;
                    assertThat(exception.getCodeInt()).isEqualTo(Code.HOTSPOT_SOURCE_EMPTY_RESULT.getCode());
                    assertThat(exception.getMessage()).contains("根节点 br");
                });
    }

    @Test
    void repairsBoundedDebugGarbageAroundCompleteRssDocument() {
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request ->
                new HotspotConfiguredRequest.Response(
                        """
                                <!--plugin debug start --!><?xml version="1.0" encoding="UTF-8"?>
                                <rss version="2.0">
                                  <channel>
                                    <item>
                                      <title>Bounded Feed envelope repair works</title>
                                      <link>https://example.com/posts/repaired</link>
                                      <guid>repaired-1</guid>
                                    </item>
                                  </channel>
                                </rss><!--plugin debug end --!>
                                """.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("application/rss+xml; charset=UTF-8")),
                        request.url(),
                        5L
                )
        );

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "wrapped-feed",
                        "Wrapped Feed",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed/\"}"
                ),
                10
        );

        assertThat(result.items()).extracting(HotspotFetchedItem::title)
                .containsExactly("Bounded Feed envelope repair works");
        assertThat(result.diagnosticJson()).contains("\"feedEnvelopeRepaired\":true");
    }

    @Test
    void repairsMalformedTrailingCacheCommentAfterCompleteRssDocument() {
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request ->
                new HotspotConfiguredRequest.Response(
                        """
                                <?xml version="1.0" encoding="UTF-8"?>
                                <rss version="2.0">
                                  <channel>
                                    <item>
                                      <title>Malformed trailing cache comment is ignored</title>
                                      <link>https://example.com/posts/malformed-cache-comment</link>
                                      <guid>malformed-cache-comment-1</guid>
                                    </item>
                                  </channel>
                                </rss>
                                <!--Cached 1784058381--->
                                """.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("application/rss+xml; charset=UTF-8")),
                        request.url(),
                        5L
                )
        );

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "malformed-cache-comment",
                        "Malformed Cache Comment",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed/\"}"
                ),
                10
        );

        assertThat(result.items()).extracting(HotspotFetchedItem::title)
                .containsExactly("Malformed trailing cache comment is ignored");
        assertThat(result.diagnosticJson()).contains("\"feedEnvelopeRepaired\":true");
    }

    @Test
    void repairsRepeatedRssItemOpeningTagsFromMalformedUpstreamFeed() {
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request ->
                new HotspotConfiguredRequest.Response(
                        """
                                <?xml version="1.0" encoding="UTF-8"?>
                                <rss version="2.0">
                                  <channel>
                                    <item>
                                      <title>First malformed item is recovered</title>
                                      <link>https://example.com/posts/first</link>
                                    <item>
                                    <item>
                                      <title>Second malformed item is recovered</title>
                                      <link>https://example.com/posts/second</link>
                                    <item>
                                    <item>
                                      <title>Final valid item remains available</title>
                                      <link>https://example.com/posts/final</link>
                                    </item>
                                  </channel>
                                </rss>
                                """.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("application/rss+xml; charset=UTF-8")),
                        request.url(),
                        5L
                )
        );

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "repeated-item-opening",
                        "Repeated Item Opening",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed/\"}"
                ),
                10
        );

        assertThat(result.items()).extracting(HotspotFetchedItem::title)
                .containsExactly(
                        "First malformed item is recovered",
                        "Second malformed item is recovered",
                        "Final valid item remains available"
                );
    }

    @Test
    void escapesBareLessThanCharactersInAtomTextOnlyElements() {
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request ->
                new HotspotConfiguredRequest.Response(
                        """
                                <?xml version="1.0" encoding="UTF-8"?>
                                <feed xmlns="http://www.w3.org/2005/Atom">
                                  <title>Raw less-than Atom Feed</title>
                                  <id>https://example.com/</id>
                                  <updated>2026-07-15T00:00:00Z</updated>
                                  <entry>
                                    <title><<A raw title marker>> is recovered</title>
                                    <link href="https://example.com/posts/raw-less-than"/>
                                    <id>https://example.com/posts/<<raw-less-than>></id>
                                    <updated>2026-07-15T00:00:00Z</updated>
                                    <content type="html">&lt;p&gt;Encoded HTML stays valid.&lt;/p&gt;</content>
                                  </entry>
                                </feed>
                                """.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("application/atom+xml; charset=UTF-8")),
                        request.url(),
                        5L
                )
        );

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "raw-less-than",
                        "Raw Less Than",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/atom.xml\"}"
                ),
                10
        );

        assertThat(result.items()).singleElement().satisfies(item -> {
            assertThat(item.title()).isEqualTo("<<A raw title marker>> is recovered");
            assertThat(item.externalId()).contains("<<raw-less-than>>");
        });
    }

    @Test
    void keepsCdataTitlesWithRepeatedLessThanMarkersIntact() {
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request ->
                new HotspotConfiguredRequest.Response(
                        """
                                <?xml version="1.0" encoding="UTF-8"?>
                                <rss version="2.0">
                                  <channel>
                                    <title>CDATA marker feed</title>
                                    <link>https://example.com/</link>
                                    <item>
                                      <title><![CDATA[活动预告：<<<]]></title>
                                      <link>https://example.com/posts/cdata-marker</link>
                                      <guid>https://example.com/posts/cdata-marker</guid>
                                    </item>
                                  </channel>
                                </rss>
                                """.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("application/rss+xml; charset=UTF-8")),
                        request.url(),
                        5L
                )
        );

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "cdata-marker",
                        "CDATA Marker",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed.xml\"}"
                ),
                10
        );

        assertThat(result.items()).singleElement()
                .extracting(HotspotFetchedItem::title)
                .isEqualTo("活动预告：<<<");
    }

    @Test
    void repairsEncodedCdataOpeningMarkerWithRawHtml() {
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request ->
                new HotspotConfiguredRequest.Response(
                        """
                                <?xml version="1.0" encoding="UTF-8"?>
                                <rss version="2.0">
                                  <channel>
                                    <title>Encoded CDATA Feed</title>
                                    <item>
                                      <title>Encoded CDATA item</title>
                                      <link>https://example.com/posts/encoded-cdata</link>
                                      <description>&lt;![CDATA[<p>Raw HTML remains readable & usable.</p>
                                      ]]></description>
                                    </item>
                                  </channel>
                                </rss>
                                """.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("application/rss+xml; charset=UTF-8")),
                        request.url(),
                        5L
                )
        );

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "encoded-cdata",
                        "Encoded CDATA",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed.xml\"}"
                ),
                10
        );

        assertThat(result.items()).singleElement().satisfies(item -> {
            assertThat(item.title()).isEqualTo("Encoded CDATA item");
            assertThat(item.contentBody()).contains("Raw HTML remains readable &amp; usable.");
        });
    }

    @Test
    void repairsBareAmpersandsAndInvalidControlCharactersBeforeRomeParsing() {
        String malformedFeed = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <title>Loose XML Feed</title>
                    <item>
                      <title>EXP-401 course && second exam</title>
                      <link>https://example.com/posts/exp-401</link>
                      <description>Alignment mask\u000B remains readable.</description>
                    </item>
                  </channel>
                </rss>
                """;
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request ->
                new HotspotConfiguredRequest.Response(
                        malformedFeed.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("application/rss+xml; charset=UTF-8")),
                        request.url(),
                        5L
                )
        );

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "loose-xml",
                        "Loose XML",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed.xml\"}"
                ),
                10
        );

        assertThat(result.items()).singleElement().satisfies(item -> {
            assertThat(item.title()).isEqualTo("EXP-401 course && second exam");
            assertThat(item.description()).contains("Alignment mask remains readable.");
            assertThat(item.contentBody()).isBlank();
        });
    }

    @Test
    void refusesToExtractFeedSnippetFromHtmlWrapper() {
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withRequestLoader(request ->
                new HotspotConfiguredRequest.Response(
                        """
                                <html><body>
                                  <rss version="2.0"><channel><item><title>Not a real feed</title></item></channel></rss>
                                </body></html>
                                """.getBytes(StandardCharsets.UTF_8),
                        200,
                        Map.of("Content-Type", List.of("application/rss+xml; charset=UTF-8")),
                        request.url(),
                        5L
                )
        );

        assertThatThrownBy(() -> adapter.fetch(
                new HotspotFetchChannelDTO(
                        "html-wrapper",
                        "HTML Wrapper",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed/\"}"
                ),
                10
        )).isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.HOTSPOT_SOURCE_EMPTY_RESULT.getCode()));
    }

    @Test
    void fetchesConfiguredRssItemsWithAdapterV2SourceContext() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>Feed adapter 输出 v2 来源上下文</title>
                      <link>https://example.com/feed/v2</link>
                      <description>Feed context</description>
                      <guid>feed-v2</guid>
                    </item>
                  </channel>
                </rss>
                """;
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withBodyLoader((url, referer) -> body);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "example-feed",
                        "Example Feed",
                        "rss",
                        "https://example.com/",
                        """
                                {
                                  "feedUrl": "https://example.com/feed.xml",
                                  "sourceName": "Example Feed",
                                  "platformKey": "example",
                                  "boardKey": "feed-top",
                                  "collectionMode": "feed_latest",
                                  "timeWindow": "24h",
                                  "region": "international",
                                  "language": "en-US",
                                  "mediaType": "news",
                                  "sourceTopN": 30,
                                  "sourceTimezone": "UTC"
                                }
                                """
                ),
                5
        );

        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.title()).isNotBlank();
        assertThat(item.url()).isNotBlank();
    }

    @Test
    void parsesFeedPublishedAtWithSharedSourceTimeParser() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <item>
                      <title>Shared parser covers local feed time</title>
                      <link>https://example.com/news/local-time</link>
                      <description>Local feed time should use the shared published-at parser.</description>
                      <pubDate>2026-07-01 08:15:00</pubDate>
                      <guid>feed-local-time</guid>
                    </item>
                  </channel>
                </rss>
                """;
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withBodyLoader((url, referer) -> body);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "example-local-rss",
                        "Example Local",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed.xml\"}"
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        assertThat(result.items().getFirst().publishedAt()).isEqualTo("2026-07-01T00:15:00Z");
    }

    @Test
    void fetchesRssExtensionMetadataWithSharedFeedParser() {
        String body = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0"
                     xmlns:dc="http://purl.org/dc/elements/1.1/"
                     xmlns:media="http://search.yahoo.com/mrss/"
                     xmlns:slash="http://purl.org/rss/1.0/modules/slash/">
                  <channel>
                    <item>
                      <title>Shared feed parser keeps adapter evidence rich</title>
                      <link>/news/shared-feed-parser</link>
                      <description><![CDATA[<p>Feed metadata should stay consistent across adapter entrypoints.</p>]]></description>
                      <media:thumbnail url="/img/shared-feed-parser.jpg" />
                      <slash:comments>42</slash:comments>
                      <dc:date>2026-07-01 08:15:00</dc:date>
                      <guid>shared-feed-parser</guid>
                    </item>
                  </channel>
                </rss>
                """;
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withBodyLoader((url, referer) -> body);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "example-rich-rss",
                        "Example Rich",
                        "rss",
                        "https://example.com/",
                        "{\"feedUrl\":\"https://example.com/feed.xml\",\"referer\":\"https://example.com/\",\"sourceName\":\"Example Rich\"}"
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.url()).isEqualTo("https://example.com/news/shared-feed-parser");
        assertThat(item.imageUrl()).isEqualTo("https://example.com/img/shared-feed-parser.jpg");
        assertThat(item.rawHeatText()).isEqualTo("42 comments");
        assertThat(item.metricJson()).contains("\"comments\":42");
        assertThat(item.publishedAt()).isEqualTo("2026-07-01T00:15:00Z");
        assertThat(item.rawPayloadDigest()).hasSize(24);
    }

    @Test
    void rejectsHtmlChallengeResponseBeforeXmlParserWritesFatalErrorToConsole() {
        FeedHotspotAdapter adapter = FeedHotspotAdapter.withBodyLoader((url, referer) -> """
                <!DOCTYPE HTML>
                <html>
                  <body>
                    <noscript>
                      <h1><strong>Please enable JavaScript and refresh the page.</strong></h1>
                    </noscript>
                  </body>
                </html>
                """);

        PrintStream originalErr = System.err;
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        System.setErr(new PrintStream(stderr, true, StandardCharsets.UTF_8));
        try {
            assertThatThrownBy(() -> adapter.fetch(
                    new HotspotFetchChannelDTO(
                            "52pojie-hot",
                            "吾爱破解",
                            "rss",
                            "https://www.52pojie.cn/",
                            "{\"feedUrl\":\"https://www.52pojie.cn/forum.php?mod=guide&view=hot&rss=1\",\"sourceName\":\"吾爱破解\"}"
                    ),
                    5
            )).isInstanceOf(BusinessException.class);
        } finally {
            System.setErr(originalErr);
        }

        assertThat(stderr.toString(StandardCharsets.UTF_8)).isBlank();
    }

    private HotspotFetchChannelDTO channel(String collectMode) {
        return new HotspotFetchChannelDTO("test", "Test", collectMode, "https://example.com/", "{}");
    }
}
