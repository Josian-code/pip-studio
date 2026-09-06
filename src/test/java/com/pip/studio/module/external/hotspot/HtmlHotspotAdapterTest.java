package com.pip.studio.module.external.hotspot;

import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HtmlHotspotAdapterTest {

    @Test
    void readsAttributesEncodingAndDetailContent() {
        var calls = new java.util.ArrayList<String>();
        var adapter = HtmlHotspotAdapter.withResponseLoader(request -> {
            calls.add(request.url());
            String body = request.url().endsWith("robots.txt") ? "User-agent: *\nAllow: /"
                    : request.url().endsWith("/one") ? "<main><div class='body'><p>Detailed article content for this source with meaningful body paragraphs.</p></div></main>"
                    : "<html><head><title>中文来源</title></head><body><article><a href='/one' title='中文标题'>link</a><p data-summary='中文摘要'></p></article></body></html>";
            return new HotspotConfiguredRequest.Response(body.getBytes(java.nio.charset.Charset.forName("GB18030")),
                    200, java.util.Map.of(), request.url(), 0L);
        });
        var result = adapter.fetch(new HotspotFetchChannelDTO("test", "test", "html", "https://example.com",
                """
                {"pageUrl":"https://example.com","itemSelector":"article","titleSelector":"a","titleAttribute":"title",
                 "urlSelector":"a","summarySelector":"p","summaryAttribute":"data-summary","encoding":"GB18030",
                 "detailContentSelector":".body"}
                """), 5);
        assertThat(result.items()).hasSize(1);
        assertThat(result.items().getFirst().title()).isEqualTo("中文标题");
        assertThat(result.items().getFirst().description()).isEqualTo("中文摘要");
        assertThat(result.items().getFirst().contentBody()).contains("Detailed article content");
        assertThat(calls).contains("https://example.com/robots.txt", "https://example.com/one");
    }

    @Test
    void fetchesEveryRequestedDetailAndPreservesRichDescriptionWithoutADetailSelector() {
        String list = "<main>" + java.util.stream.IntStream.rangeClosed(1, 12)
                .mapToObj(index -> "<article><a href='/items/" + index + "'>Item " + index
                        + "</a><p><b>Brief</b><img src='/cover.png' onerror='alert(1)'></p></article>")
                .collect(java.util.stream.Collectors.joining()) + "</main>";
        var calls = new java.util.ArrayList<String>();
        var adapter = HtmlHotspotAdapter.withBodyLoader((url, referer) -> {
            calls.add(url);
            return url.endsWith("robots.txt") ? "User-agent: *\nAllow: /"
                    : url.contains("/items/") ? "<div class='body'>Full body " + url + "</div>" : list;
        });
        String config = """
                {"pageUrl":"https://example.com","itemSelector":"article","titleSelector":"a",
                 "urlSelector":"a","summarySelector":"p","collectionMode":"feed"}
                """;
        var detailConfig = com.pip.studio.common.util.JsonPayloads.parseJson(config);
        ((com.fasterxml.jackson.databind.node.ObjectNode) detailConfig).put("detailContentSelector", ".body");
        var result = adapter.fetch(new HotspotFetchChannelDTO("test", "test", "html", "https://example.com",
                detailConfig.toString()), 12);
        assertThat(result.items()).hasSize(12).allSatisfy(item ->
                assertThat(item.contentBody()).contains("Full body", item.url()));
        assertThat(calls.stream().filter(url -> url.contains("/items/"))).hasSize(12);

        calls.clear();
        var preview = adapter.fetch(new HotspotFetchChannelDTO("test", "test", "html", "https://example.com", config), 3);
        assertThat(preview.items()).hasSize(3).allSatisfy(item ->
                assertThat(item.contentBody()).contains("<b>Brief</b>", "https://example.com/cover.png")
                        .doesNotContain("onerror"));
        assertThat(calls).containsExactly("https://example.com");
    }

    @Test
    void doesNotPublishPartialFullContentWhenRobotsDisallowsOrCollectionIsCancelled() {
        var adapter = HtmlHotspotAdapter.withBodyLoader((url, referer) -> url.endsWith("robots.txt")
                ? "User-agent: *\nDisallow: /"
                : "<article><a href='/item'>Example title</a></article>");
        var channel = new HotspotFetchChannelDTO("test", "test", "html", "https://example.com", """
                {"pageUrl":"https://example.com","itemSelector":"article","titleSelector":"a",
                 "urlSelector":"a","detailContentSelector":".body","collectionMode":"feed"}
                """);
        assertThatThrownBy(() -> adapter.fetch(channel, 10)).hasMessageContaining("robots");
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> adapter.fetch(channel, 10)).hasMessageContaining("已取消");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void parsesDongchediServerRenderedTodayNewsLinks() {
        HtmlHotspotAdapter adapter = HtmlHotspotAdapter.withBodyLoader((url, referer) -> """
                <html><body>
                  <div name="todayNews">
                    <a href="/video/1001"><span>懂车帝热点一</span></a>
                    <a href="/article/1002">懂车帝热点二</a>
                    <a href="/ugc/article/1003"><img alt="懂车帝热点三"></a>
                  </div>
                </body></html>
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "dongchedi-hot",
                        "懂车帝今日热门",
                        "html",
                        "https://www.dongchedi.com/",
                        """
                                {
                                  "pageUrl":"https://www.dongchedi.com/",
                                  "itemSelector":"div[name=todayNews] a[href^='/video/'], div[name=todayNews] a[href^='/article/'], div[name=todayNews] a[href^='/ugc/article/']",
                                  "titleSelector":"",
                                  "urlSelector":"",
                                  "urlAttribute":"href",
                                  "externalIdSelector":"",
                                  "externalIdAttribute":"href",
                                  "sourceName":"懂车帝今日热门"
                                }
                                """
                ),
                30
        );

        assertThat(result.items()).extracting(HotspotFetchedItem::title)
                .containsExactly("懂车帝热点一", "懂车帝热点二");
        assertThat(result.items()).extracting(HotspotFetchedItem::url)
                .containsExactly(
                        "https://www.dongchedi.com/video/1001",
                        "https://www.dongchedi.com/article/1002"
                );
        assertThat(result.items()).extracting(HotspotFetchedItem::rankNo)
                .containsExactly(1, 2);
    }

    @Test
    void keepsEveryHtmlMatchWhenCollectionIsUnbounded() {
        HtmlHotspotAdapter adapter = HtmlHotspotAdapter.withBodyLoader((url, referer) -> {
            StringBuilder body = new StringBuilder("<main>");
            for (int index = 1; index <= 501; index++) {
                body.append("<article class=\"item\" data-id=\"").append(index)
                        .append("\"><a class=\"title\" href=\"/items/").append(index)
                        .append("\">HTML 条目 ").append(index)
                        .append("</a></article>");
            }
            return body.append("</main>").toString();
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "unbounded-html",
                        "Unbounded HTML",
                        "html",
                        "https://example.com/",
                        """
                                {
                                  "pageUrl": "https://example.com/items",
                                  "itemSelector": ".item",
                                  "titleSelector": ".title",
                                  "urlSelector": ".title",
                                  "externalIdAttribute": "data-id"
                                }
                                """
                ),
                0
        );

        assertThat(result.items()).hasSize(501);
        assertThat(result.items().getFirst().title()).isEqualTo("HTML 条目 1");
        assertThat(result.items().getLast().title()).isEqualTo("HTML 条目 501");
    }

    @Test
    void automaticallySuggestsSelectorsForArticleLists() {
        HtmlHotspotAdapter adapter = HtmlHotspotAdapter.withBodyLoader((url, referer) -> """
                <html>
                  <body>
                    <main>
                      <article>
                        <a href="/news/1">第一条可订阅文章</a>
                        <p>第一条文章摘要</p>
                        <time datetime="2026-07-20T09:00:00+08:00">09:00</time>
                      </article>
                      <article>
                        <a href="/news/2">第二条可订阅文章</a>
                        <p>第二条文章摘要</p>
                        <time datetime="2026-07-20T10:00:00+08:00">10:00</time>
                      </article>
                    </main>
                  </body>
                </html>
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "custom-html-preview",
                        "Example",
                        "html",
                        "https://example.com/news",
                        """
                                {
                                  "pageUrl":"https://example.com/news",
                                  "sourceName":"Example",
                                  "autoSuggestSelectors":true
                                }
                                """
                ),
                8
        );

        assertThat(result.items()).hasSize(2);
        assertThat(result.items()).extracting(HotspotFetchedItem::url)
                .containsExactly(
                        "https://example.com/news/1",
                        "https://example.com/news/2"
                );
        assertThat(result.diagnosticJson())
                .contains("\"resolvedItemSelector\":\"main article\"")
                .contains("\"resolvedTitleSelector\":\"a[href]\"")
                .contains("\"autoSuggested\":true");
    }

    @Test
    void fetchesConfiguredHtmlItemsWithoutDelegatingToHotspotFetchClient() {
        AtomicReference<String> requestedUrl = new AtomicReference<>("");
        AtomicReference<String> requestedReferer = new AtomicReference<>("");
        HtmlHotspotAdapter adapter = HtmlHotspotAdapter.withBodyLoader((url, referer) -> {
            requestedUrl.set(url);
            requestedReferer.set(referer);
            return """
                    <html>
                      <body>
                        <section class="rank">
                          <article class="rank-item" data-id="repo-1">
                            <a class="title" href="/repo/one">GitHub Trending 项目</a>
                            <p class="summary">一个用于热点底座验证的 HTML 条目。</p>
                            <div class="content"><p>HTML 订阅正文。</p><script>unsafe()</script></div>
                            <img class="cover" data-src="/images/repo-one.png" />
                            <span class="hot">1.2万 stars</span>
                            <time datetime="2026-07-01T09:30:00+08:00">今天 09:30</time>
                            <span class="rank-no">3</span>
                            <span class="author">Example Org</span>
                            <span class="forks">15,168 forks</span>
                            <a class="mobile" href="/m/repo/one">mobile</a>
                          </article>
                        </section>
                      </body>
                    </html>
                    """;
        });

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "github-trending-html",
                        "GitHub Trending",
                        "html",
                        "https://github.com/trending",
                        """
                                {
                                  "pageUrl": "https://github.com/trending?since=daily",
                                  "sourceName": "GitHub Trending",
                                  "referer": "https://github.com/trending",
                                  "itemSelector": ".rank-item",
                                  "titleSelector": ".title",
                                  "urlSelector": ".title",
                                  "summarySelector": ".summary",
                                  "contentSelector": ".content",
                                  "contentFormat": "html",
                                  "imageSelector": ".cover",
                                  "hotSelector": ".hot",
                                  "rawHeatTextSelector": ".hot",
                                  "publishedAtSelector": "time",
                                  "publishedAtAttribute": "datetime",
                                  "externalIdSelector": "",
                                  "externalIdAttribute": "data-id",
                                  "rankSelector": ".rank-no",
                                  "metricSelectors": {
                                    "stars": ".hot",
                                    "forks": ".forks"
                                  },
                                  "authorSelector": ".author",
                                  "mobileUrlSelector": ".mobile"
                                }
                                """
                ),
                5
        );

        assertThat(requestedUrl.get()).isEqualTo("https://github.com/trending?since=daily");
        assertThat(requestedReferer.get()).isEqualTo("https://github.com/trending");
        assertThat(result.partial()).isFalse();
        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.source()).isEqualTo("GitHub Trending");
        assertThat(item.title()).isEqualTo("GitHub Trending 项目");
        assertThat(item.url()).isEqualTo("https://github.com/repo/one");
        assertThat(item.mobileUrl()).isEqualTo("https://github.com/m/repo/one");
        assertThat(item.imageUrl()).isEqualTo("https://github.com/images/repo-one.png");
        assertThat(item.hot()).isEqualTo(12000D);
        assertThat(item.rawHeatValue()).isEqualTo(12000D);
        assertThat(item.heatSignalType()).isEqualTo("realMetric");
        assertThat(item.heatConfidence()).isEqualTo(1.0D);
        assertThat(item.rawHeatText()).isEqualTo("1.2万 stars");
        assertThat(item.contentFormat()).isEqualTo("html");
        assertThat(item.contentBody()).contains("HTML 订阅正文");
        assertThat(item.contentBody()).doesNotContain("script");
        assertThat(item.metricJson()).contains("\"stars\":12000");
        assertThat(item.metricJson()).contains("\"forks\":15168");
        assertThat(item.publishedAt()).isEqualTo("2026-07-01T01:30:00Z");
        assertThat(item.externalId()).isEqualTo("repo-1");
        assertThat(item.rankNo()).isEqualTo(3);
        assertThat(item.author()).isEqualTo("Example Org");
        assertThat(item.rawPayloadDigest()).isNotBlank();
    }

    @Test
    void keepsExplicitListDescriptionAsTrustedTextBody() {
        HtmlHotspotAdapter adapter = HtmlHotspotAdapter.withBodyLoader((url, referer) -> """
                <html>
                  <body>
                    <main>
                      <div class="category-wrap_1" data-id="tv-1">
                        <a class="title_1" href="/s?wd=示例电视剧">示例电视剧</a>
                        <div class="desc_1">该剧讲述主角在复杂环境中寻找真相并完成成长的故事。</div>
                      </div>
                    </main>
                  </body>
                </html>
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "catalog-hot-baidu-tv-ranking-a9564fa95294",
                        "电视剧榜",
                        "html",
                        "https://top.baidu.com/board?tab=teleplay",
                        """
                                {
                                  "pageUrl": "https://top.baidu.com/board?tab=teleplay",
                                  "itemSelector": "main [class*='category-wrap_']",
                                  "titleSelector": "a[class*='title_']",
                                  "urlSelector": "a[class*='title_']",
                                  "urlAttribute": "href",
                                  "summarySelector": "[class*='desc_']",
                                  "contentSelector": "[class*='desc_']",
                                  "contentFormat": "text",
                                  "externalIdAttribute": "data-id"
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.description()).isEqualTo("该剧讲述主角在复杂环境中寻找真相并完成成长的故事。");
        assertThat(item.contentFormat()).isEqualTo("text");
        assertThat(item.contentBody()).isEqualTo(item.description());
    }

    @Test
    void removesTrailingListActionFromConfiguredDescriptionBody() {
        HtmlHotspotAdapter adapter = HtmlHotspotAdapter.withBodyLoader((url, referer) -> """
                <html>
                  <body>
                    <main>
                      <div class="category-wrap_1" data-id="tv-1">
                        <a class="title_1" href="/s?wd=示例电视剧">示例电视剧</a>
                        <div class="desc_1">
                          该剧讲述主角在复杂环境中寻找真相并完成成长的故事。
                          <a class="look-more_1" href="/s?wd=示例电视剧">查看更多 &gt;</a>
                        </div>
                      </div>
                    </main>
                  </body>
                </html>
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "catalog-hot-baidu-tv-ranking-a9564fa95294",
                        "电视剧榜",
                        "html",
                        "https://top.baidu.com/board?tab=teleplay",
                        """
                                {
                                  "pageUrl": "https://top.baidu.com/board?tab=teleplay",
                                  "itemSelector": "main [class*='category-wrap_']",
                                  "titleSelector": "a[class*='title_']",
                                  "urlSelector": "a[class*='title_']",
                                  "urlAttribute": "href",
                                  "summarySelector": "[class*='desc_']",
                                  "contentSelector": "[class*='desc_']",
                                  "contentFormat": "text",
                                  "externalIdAttribute": "data-id"
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).hasSize(1);
        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.description()).isEqualTo("该剧讲述主角在复杂环境中寻找真相并完成成长的故事。");
        assertThat(item.contentBody())
                .contains("该剧讲述主角在复杂环境中寻找真相并完成成长的故事。")
                .doesNotContain("查看更多", "look-more");
    }

    @Test
    void fetchesConfiguredHtmlItemsWithAdapterV2SourceContext() {
        HtmlHotspotAdapter adapter = HtmlHotspotAdapter.withBodyLoader((url, referer) -> """
                <html>
                  <body>
                    <article class="rank-item" data-id="html-100">
                      <a class="title" href="/html/100">HTML adapter 输出 v2 来源上下文</a>
                      <span class="rank-no">6</span>
                    </article>
                  </body>
                </html>
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "github-trending-html",
                        "GitHub Trending",
                        "html",
                        "https://github.com/trending",
                        """
                                {
                                  "pageUrl": "https://github.com/trending?since=daily",
                                  "sourceName": "GitHub Trending",
                                  "platformKey": "github",
                                  "boardKey": "trending",
                                  "collectionMode": "hot_list",
                                  "timeWindow": "daily",
                                  "region": "global",
                                  "language": "en-US",
                                  "mediaType": "repo",
                                  "sourceTopN": 25,
                                  "sourceTimezone": "UTC",
                                  "itemSelector": ".rank-item",
                                  "titleSelector": ".title",
                                  "urlSelector": ".title",
                                  "externalIdAttribute": "data-id",
                                  "rankSelector": ".rank-no"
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
    void returnsPartialWhenConfiguredHtmlSelectorsDoNotYieldItems() {
        HtmlHotspotAdapter adapter = HtmlHotspotAdapter.withBodyLoader((url, referer) -> "<html><body>No rank here</body></html>");

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "empty-html",
                        "Empty HTML",
                        "html",
                        "https://example.com/",
                        """
                                {
                                  "pageUrl": "https://example.com/hot",
                                  "sourceName": "Empty HTML",
                                  "itemSelector": ".missing",
                                  "titleSelector": ".title",
                                  "urlSelector": ".title"
                                }
                                """
                ),
                5
        );

        assertThat(result.items()).isEmpty();
        assertThat(result.partial()).isTrue();
        assertThat(result.blockedStage()).isEqualTo("parse");
    }

    @Test
    void marksHeatSignalAsRankFallbackWhenHtmlHotSelectorMissing() {
        HtmlHotspotAdapter adapter = HtmlHotspotAdapter.withBodyLoader((url, referer) -> """
                <html>
                  <body>
                    <article class="rank-item">
                      <a class="title" href="/item/1">HTML 只有排名的热点</a>
                      <span class="rank-no">1</span>
                    </article>
                  </body>
                </html>
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "rank-only-html",
                        "Rank Only HTML",
                        "html",
                        "https://example.com/",
                        """
                                {
                                  "pageUrl": "https://example.com/hot",
                                  "sourceName": "Rank Only HTML",
                                  "itemSelector": ".rank-item",
                                  "titleSelector": ".title",
                                  "urlSelector": ".title",
                                  "rankSelector": ".rank-no"
                                }
                                """
                ),
                5
        );

        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.hot()).isGreaterThan(0D);
        assertThat(item.rawHeatValue()).isEqualTo(0D);
        assertThat(item.heatSignalType()).isEqualTo("rankFallback");
        assertThat(item.rawHeatText()).isBlank();
        assertThat(item.metricJson()).isEqualTo("{}");
        assertThat(item.heatConfidence()).isLessThan(0.5D);
        assertThat(result.diagnosticJson()).contains("\"parsedItemCount\":1");
    }

    @Test
    void leavesAuthorBlankWhenHtmlAuthorSelectorIsNotConfigured() {
        HtmlHotspotAdapter adapter = HtmlHotspotAdapter.withBodyLoader((url, referer) -> """
                <html>
                  <body>
                    <article class="newsflash-item">
                      <a class="item-title" href="/newsflashes/1">央行：继续实施适度宽松的货币政策</a>
                      <span class="time">12分钟前</span>
                      <div class="item-desc">
                        <span>这是一段很长的快讯正文，用来模拟 36kr 快讯页面里作者字段缺失时的真实结构。</span>
                      </div>
                    </article>
                  </body>
                </html>
                """);

        HotspotFetchResult result = adapter.fetch(
                new HotspotFetchChannelDTO(
                        "36kr-quick",
                        "36氪快讯",
                        "html",
                        "https://www.36kr.com/newsflashes",
                        """
                                {
                                  "pageUrl": "https://www.36kr.com/newsflashes",
                                  "sourceName": "36氪快讯",
                                  "itemSelector": ".newsflash-item",
                                  "titleSelector": ".item-title",
                                  "urlSelector": ".item-title",
                                  "urlAttribute": "href",
                                  "summarySelector": ".item-title",
                                  "publishedAtSelector": ".time",
                                  "rawHeatTextSelector": ".time"
                                }
                                """
                ),
                5
        );

        HotspotFetchedItem item = result.items().getFirst();
        assertThat(item.author()).isBlank();
    }

    private HotspotFetchChannelDTO channel(String collectMode) {
        return new HotspotFetchChannelDTO("test", "Test", collectMode, "https://example.com/", "{}");
    }
}
