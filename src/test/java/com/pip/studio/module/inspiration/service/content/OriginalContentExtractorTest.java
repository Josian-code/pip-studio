package com.pip.studio.module.inspiration.service.content;

import com.pip.studio.module.external.hotspot.HotspotContentFallbackWorkerClient;
import com.pip.studio.module.external.hotspot.HotspotReadabilityWorkerClient;
import com.pip.studio.module.external.hotspot.WebArticleClient;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.Map;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class OriginalContentExtractorTest {

    @Mock
    private WebArticleClient webArticleClient;
    @Mock
    private HotspotReadabilityWorkerClient readabilityWorkerClient;
    @Mock
    private HotspotContentFallbackWorkerClient fallbackWorkerClient;

    @Test
    void readabilityContentIsSanitizedAndRelativeMetadataBecomesAbsolute() {
        String url = "https://news.example.com/posts/42";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(
                url,
                url,
                "<html lang='zh-CN'><head>"
                        + "<meta property='og:url' content='/canonical/42'>"
                        + "<meta property='og:image' content='/images/42.jpg'>"
                        + "</head><body><article><p>fallback</p></article></body></html>"
        ));
        when(readabilityWorkerClient.extract(url, "<html lang='zh-CN'><head>"
                + "<meta property='og:url' content='/canonical/42'>"
                + "<meta property='og:image' content='/images/42.jpg'>"
                + "</head><body><article><p>fallback</p></article></body></html>"))
                .thenReturn(Optional.of(new HotspotReadabilityWorkerClient.ReadabilityResult(
                        "标题", "作者", "摘要",
                        "<article><script>alert(1)</script><p>这是 Readability 提取的真实正文，包含完整事实和上下文。</p><img src='/images/body.jpg'></article>",
                        "这是 Readability 提取的真实正文，包含完整事实和上下文。", "示例站点", "zh-CN", 240, "0.6.0"
                )));

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.canonicalUrl()).isEqualTo("https://news.example.com/canonical/42");
        assertThat(result.coverUrl()).isEqualTo("https://news.example.com/images/42.jpg");
        assertThat(result.contentBody())
                .contains("https://news.example.com/images/body.jpg")
                .doesNotContain("script", "alert(1)");
        assertThat(result.extractor()).isEqualTo("mozilla-readability");
    }

    @Test
    void completeShortArticleDoesNotEscalateToOtherWorkers() {
        String url = "https://news.example.com/short";
        String body = "<p>" + "这是一篇简短但完整的新闻，包含时间、地点和事实。".repeat(20) + "</p>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, body));
        when(readabilityWorkerClient.extract(url, body)).thenReturn(Optional.of(
                new HotspotReadabilityWorkerClient.ReadabilityResult("短讯", "作者", "摘要", body,
                        org.jsoup.Jsoup.parse(body).text(), "示例", "zh-CN", 500, "0.6.0")));
        assertThat(service().extract(url).extractor()).isEqualTo("mozilla-readability");
        org.mockito.Mockito.verifyNoInteractions(fallbackWorkerClient);
    }

    @Test
    void securityRejectionNeverEscalatesToBrowser() {
        for (var code : List.of(com.pip.studio.common.code.Code.HOTSPOT_URL_BLOCKED,
                com.pip.studio.common.code.Code.HOTSPOT_URL_REDIRECT_BLOCKED)) {
            String url = "https://news.example.com/blocked-" + code;
            when(webArticleClient.fetch(url)).thenThrow(new com.pip.studio.common.exception.BusinessException(code));
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> service().extract(url))
                    .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
        }
        org.mockito.Mockito.verifyNoInteractions(fallbackWorkerClient, readabilityWorkerClient);
    }

    @Test
    void lowQualityReadabilityUsesTrafilaturaWithoutStartingBrowserWhenQualityRecovers() {
        String url = "https://news.example.com/posts/quality";
        String html = "<html><head><title>原始标题</title></head><body><article><p>短正文</p></article></body></html>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));
        when(readabilityWorkerClient.extract(url, html)).thenReturn(Optional.of(
                new HotspotReadabilityWorkerClient.ReadabilityResult(
                        "原始标题", "作者", "摘要", "<p>短正文</p>", "短正文",
                        "示例站点", "zh-CN", 3, "0.6.0"
                )
        ));
        String paragraph = "这是用于验证正文质量降级链路的有效内容，包含足够的信息和上下文。".repeat(12);
        String trafilaturaBody = java.util.stream.IntStream.range(0, 8)
                .mapToObj(index -> "<p>" + paragraph + index + "</p>")
                .reduce("", String::concat);
        when(fallbackWorkerClient.extractWithTrafilatura(url, html)).thenReturn(Optional.of(
                new HotspotContentFallbackWorkerClient.FallbackResult(
                        "", "", "", trafilaturaBody, "", "", "zh-CN", 2600,
                        "trafilatura", "trafilatura-2.0.0", url, "", ""
                )
        ));
        OriginalContentExtractor service = service();

        OriginalContentExtractor.ExtractionResult result = service.extract(url);

        assertThat(result.extractor()).isEqualTo("trafilatura");
        assertThat(result.title()).isEqualTo("原始标题");
        assertThat(result.status()).isEqualTo("ready");
        verify(fallbackWorkerClient, never()).extractWithBrowser(url);
    }

    @Test
    void browserFallbackUsesRenderedFinalUrlWhenStaticExtractorsRemainIncomplete() {
        String url = "https://app.example.com/posts/dynamic";
        String html = "<html><head><title>动态文章</title></head><body><main>正在加载</main></body></html>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));
        when(readabilityWorkerClient.extract(url, html)).thenReturn(Optional.empty());
        when(fallbackWorkerClient.extractWithTrafilatura(url, html)).thenReturn(Optional.empty());
        String paragraph = "动态渲染后的文章正文包含完整事实、背景、观点和来源说明。".repeat(14);
        String browserBody = java.util.stream.IntStream.range(0, 8)
                .mapToObj(index -> "<p>" + paragraph + index + "</p>")
                .reduce("", String::concat);
        when(fallbackWorkerClient.extractWithBrowser(url)).thenReturn(Optional.of(
                new HotspotContentFallbackWorkerClient.FallbackResult(
                        "动态文章", "网页作者", "动态摘要", browserBody, "", "动态站点", "zh-CN", 2800,
                        "playwright-readability", "playwright-1.61.1", "https://app.example.com/final/dynamic",
                        "https://app.example.com/canonical/dynamic", "https://app.example.com/cover.jpg"
                )
        ));
        OriginalContentExtractor service = service();

        OriginalContentExtractor.ExtractionResult result = service.extract(url);

        assertThat(result.extractor()).isEqualTo("playwright-readability");
        assertThat(result.finalUrl()).isEqualTo("https://app.example.com/final/dynamic");
        assertThat(result.canonicalUrl()).isEqualTo("https://app.example.com/canonical/dynamic");
        assertThat(result.coverUrl()).isEqualTo("https://app.example.com/cover.jpg");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void jsoupFallbackKeepsArticleBodyAndDropsPageChromeCommentsAndAuthorCards() {
        String url = "https://news.example.com/posts/clean-body";
        String paragraph = "这是文章正文，包含需要保留的事实、背景和完整论述。".repeat(14);
        String html = """
                <html><head><title>正文抽取</title></head><body>
                  <nav>网站导航</nav>
                  <article>
                    <header><button>关注作者</button></header>
                    <div class="article-body">
                      <div class="breadcrumb">首页 / 新闻</div>
                      <div class="author-card">作者资料卡</div>
                      <p>%s</p>
                      <aside class="sidebar">侧栏热点</aside>
                      <div class="newsletter-subscribe">订阅邮件</div>
                      <div class="advertisement">广告内容</div>
                      <div class="comment-list"><p>评论内容不属于正文</p></div>
                      <div class="article__footer">相关推荐</div>
                      <div class="pagination">上一篇 下一篇</div>
                    </div>
                  </article>
                </body></html>
                """.formatted(paragraph);
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));
        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.contentBody())
                .contains("这是文章正文")
                .doesNotContain(
                        "网站导航", "关注作者", "首页 / 新闻", "作者资料卡", "侧栏热点",
                        "订阅邮件", "广告内容", "评论内容", "相关推荐", "上一篇 下一篇"
                );
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void jsoupFallbackChoosesDeepArticleBodyFromHashedLayoutClasses() {
        String url = "https://news.example.com/detail/33688077";
        String paragraph = "这是新闻正文，包含完整的事实、背景、过程和结果。".repeat(14);
        String html = """
                <html><head><title>新闻正文抽取</title></head><body><main>
                  <div class="headerfixed__bM582"><div class="loginMenu__w4mU0">下载客户端 登录 无障碍</div></div>
                  <div class="container__zfO7K normalContentWrap__i8VSb">
                    <div class="leftcontent__XcRTe">
                      <div class="contentWrap__UojXm"><p>%s</p></div>
                    </div>
                    <div class="recommendsWrap__qarPN">推荐新闻</div>
                  </div>
                  <div class="downloadPanel__RH3Ju">扫码下载客户端</div>
                  <div class="copyright__lGEPO">关于我们 联系我们 隐私政策</div>
                </main></body></html>
                """.formatted(paragraph);
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));
        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.contentBody())
                .contains("这是新闻正文")
                .doesNotContain("下载客户端", "登录", "无障碍", "推荐新闻", "关于我们", "联系我们", "隐私政策");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void jsoupFallbackChoosesNestedArticleOverAnOuterContentLayout() {
        String url = "https://news.example.com/world/42";
        String paragraph = "这是新闻文章的真实正文，包含完整事实、背景、过程和结论。".repeat(14);
        String html = """
                <html><head><title>通用嵌套正文抽取</title></head><body>
                  <div class="article-content">
                    <article id="article"><p>%s</p></article>
                    <section class="article-content-right">
                      <a href="/recommend/1">右侧推荐一</a>
                      <a href="/recommend/2">右侧推荐二</a>
                      <a href="/recommend/3">右侧推荐三</a>
                      <a href="/recommend/4">右侧推荐四</a>
                      <a href="/recommend/5">右侧推荐五</a>
                      <a href="/recommend/6">右侧推荐六</a>
                    </section>
                    <div id="article-bottom"><p>评论区和互动信息不属于正文。</p></div>
                  </div>
                </body></html>
                """.formatted(paragraph);
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.contentBody())
                .contains("这是新闻文章的真实正文")
                .doesNotContain("右侧推荐", "评论区和互动信息");
        assertThat(result.extractor()).isEqualTo("jsoup-article-fallback");
        assertThat(result.extractorVersion()).isEqualTo("7");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void jsoupFallbackUsesKnownNonRssArticleContainers() {
        String paragraph = "这是非 RSS 热榜来源的真实正文，包含事实、背景、过程和结论。".repeat(12);
        Map<String, String> containers = Map.of(
                "post-content", "class='post_content'",
                "product-manager", "class='article--content'",
                "ifeng", "class='articleBox_ab12'",
                "tencent", "id='article-content'",
                "v2ex", "class='topic_content'"
        );
        for (Map.Entry<String, String> entry : containers.entrySet()) {
            String url = "https://news.example.com/" + entry.getKey();
            String html = "<html><head><title>正文抽取</title></head><body>"
                    + "<main><div>登录 推荐 下载客户端</div><section " + entry.getValue() + ">"
                    + "<p>" + paragraph + "</p></section></main></body></html>";
            when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));
            when(readabilityWorkerClient.extract(url, html)).thenReturn(Optional.empty());

            OriginalContentExtractor.ExtractionResult result = service().extract(url);

            assertThat(result.contentBody()).as(entry.getKey()).contains("非 RSS 热榜来源的真实正文");
            assertThat(result.status()).as(entry.getKey()).isEqualTo("ready");
        }
    }

    @Test
    void jsoupFallbackReadsForumPostBodyWithoutThreadChrome() {
        String url = "https://bbs.example.com/thread-42.html";
        String html = """
                <html><head><title>论坛主帖</title></head><body>
                  <div class='thread-toolbar'>返回列表 查看回复 阅读模式</div>
                  <table><tr><td class='t_f' id='postmessage_4641131'>
                    这是论坛主帖的真实正文，包含交易条件、联系方式和完整上下文。
                  </td></tr></table>
                  <div class='comment-list'>这里是回复内容，不属于主帖。</div>
                </body></html>
                """;
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.contentBody())
                .contains("论坛主帖的真实正文")
                .doesNotContain("返回列表", "查看回复", "阅读模式", "回复内容");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void jsoupFallbackMergesRepeatedSemanticBodyIds() {
        String url = "https://weather.example.com/alarm/42";
        String html = """
                <html><head><title>气象预警</title></head><body>
                  <nav>天气预报 天气实况 数值预报</nav>
                  <main>
                    <div id='alarmtext'><p>雷电黄色预警信号：预计午后将出现雷电和短时强降水。</p></div>
                    <div id='alarmtext'><p><strong>防御指南：</strong></p><p>减少户外活动并防范雷击风险。</p></div>
                  </main>
                </body></html>
                """;
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.contentBody())
                .contains("雷电黄色预警信号", "防御指南", "减少户外活动")
                .doesNotContain("天气实况", "数值预报");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void structuredDataReadsForumPostingTextButIgnoresComments() {
        String url = "https://forum.example.com/t/42";
        String html = """
                <html><head><title>结构化论坛主帖</title></head><body>
                  <script type='application/ld+json'>
                    {
                      "@context":"https://schema.org",
                      "@type":"DiscussionForumPosting",
                      "text":"这是结构化数据中的真实主帖正文，包含完整问题背景和讨论目标。",
                      "comment":[{"@type":"Comment","text":"这是一条很长的评论回复，不应被提取为主帖正文。"}]
                    }
                  </script>
                </body></html>
                """;
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.contentBody())
                .contains("真实主帖正文")
                .doesNotContain("评论回复");
        assertThat(result.extractor()).isEqualTo("jsoup-structured-data");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void structuredVideoIsReadableWithoutPromotingItsCoverTo正文() {
        String url = "https://video.example.com/video/BV1Do3X6PESo";
        String html = """
                <html><head>
                  <title>视频热点</title>
                  <meta property='og:image' content='/cover.jpg'>
                  <meta property='og:video' content='https://player.example.com/embed/BV1Do3X6PESo'>
                  <meta property='og:video:type' content='text/html'>
                  <script type='application/ld+json'>
                    {"@context":"https://schema.org","@type":"VideoObject",
                     "name":"视频热点","embedUrl":"https://player.example.com/embed/BV1Do3X6PESo",
                     "thumbnailUrl":"https://video.example.com/cover.jpg","duration":"PT3M12S"}
                  </script>
                </head><body><main><img src='/cover.jpg'></main></body></html>
                """;
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.contentBody()).isBlank();
        assertThat(result.contentFormat()).isEqualTo("none");
        assertThat(result.media())
                .singleElement()
                .satisfies(media -> {
                    assertThat(media.type()).isEqualTo("video");
                    assertThat(media.sourceUrl()).isEqualTo("https://player.example.com/embed/BV1Do3X6PESo");
                });
        assertThat(result.extractor()).isEqualTo("jsoup-structured-media");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void structuredAudioPageUrlIsNotPromotedToPlayableMedia() {
        String url = "https://music.example.com/song?id=42";
        String html = """
                <html><head>
                  <title>歌曲页面</title>
                  <meta property='og:audio' content='https://music.example.com/song?id=42'>
                  <script type='application/ld+json'>
                    {"@context":"https://schema.org","@type":"AudioObject",
                     "name":"歌曲页面","url":"https://music.example.com/song?id=42"}
                  </script>
                </head><body><main></main></body></html>
                """;
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.media()).isEmpty();
        assertThat(result.status()).isEqualTo("empty");
    }

    @Test
    void structuredAudioDirectUrlRemainsPlayableMedia() {
        String url = "https://music.example.com/song/42";
        String html = """
                <html><head>
                  <title>歌曲页面</title>
                  <script type='application/ld+json'>
                    {"@context":"https://schema.org","@type":"AudioObject",
                     "name":"歌曲页面","url":"https://cdn.example.com/audio/42.mp3"}
                  </script>
                </head><body><main></main></body></html>
                """;
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.media())
                .singleElement()
                .satisfies(media -> {
                    assertThat(media.type()).isEqualTo("audio");
                    assertThat(media.sourceUrl()).isEqualTo("https://cdn.example.com/audio/42.mp3");
                });
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void applicationStateExtractsNestedManifestAndRejectsPlayerControlsAsBody() {
        String url = "https://video.example.com/v/42";
        String lowQuality = "https://cdn.example.com/video/42-720p.m3u8?token=low";
        String highQuality = "https://cdn.example.com/video/42-1080p.m3u8?token=high";
        String manifest = "{\"adaptationSet\":[{\"duration\":320064,\"representation\":["
                + "{\"url\":\"" + lowQuality + "\",\"width\":1280,\"height\":720,\"maxBitrate\":2000},"
                + "{\"url\":\"" + highQuality + "\",\"width\":1920,\"height\":1080,\"maxBitrate\":6000}]}]}";
        String encodedManifest = manifest.replace("\\", "\\\\").replace("\"", "\\\"");
        String html = "<html><head><title>视频详情</title></head><body>"
                + "<article class='video-description'><p>弹幕列表 分段列表 共3P 当前正在播放1P "
                + "播放列表 自动播放 清晰度 网页全屏</p></article>"
                + "<script>window.pageInfo = window.videoInfo = {\"currentVideoInfo\":{\"ksPlayJson\":\""
                + encodedManifest + "\"}};</script></body></html>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));
        when(readabilityWorkerClient.extract(url, html)).thenReturn(Optional.empty());

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.contentBody()).isBlank();
        assertThat(result.contentFormat()).isEqualTo("none");
        assertThat(result.media())
                .singleElement()
                .satisfies(media -> {
                    assertThat(media.type()).isEqualTo("video");
                    assertThat(media.sourceUrl()).isEqualTo(highQuality);
                    assertThat(media.mimeType()).isEqualTo("application/vnd.apple.mpegurl");
                    assertThat(media.source()).isEqualTo("page_application_state");
                });
        assertThat(result.extractor()).isEqualTo("jsoup-structured-media");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void explicitFlashBodyRemainsReadableWhenItMatchesThePageDescription() {
        String url = "https://www.36kr.com/newsflashes/42";
        String body = "这是一条明确位于快讯正文容器中的真实内容，即使页面描述与正文完全一致也必须可阅读。";
        String html = "<html><head><meta name='description' content='" + body + "'></head><body>"
                + "<article><div class='kr-newsflash-detaile-content'><pre class='pre-item-des'>"
                + body + "</pre></div></article></body></html>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));
        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.extractor()).startsWith("jsoup-");
        assertThat(result.contentBody()).contains("明确位于快讯正文容器");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void genericArticleFallbackDoesNotPromoteMetaDescriptionToReadableBody() {
        String url = "https://news.example.com/topic/42";
        String summary = "这只是页面摘要，不应该因为被复制到泛化 article 标签中就冒充真实正文。";
        String html = "<html><head><meta name='description' content='" + summary + "'></head><body>"
                + "<article>" + summary + "</article></body></html>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));
        when(readabilityWorkerClient.extract(url, html)).thenReturn(Optional.empty());

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.extractor()).isEqualTo("jsoup-article-fallback");
        assertThat(result.contentBody()).isBlank();
        assertThat(result.status()).isEqualTo("empty");
    }

    @Test
    void applicationStateReadsRichBodyFromGenericArticleDetailPath() {
        String url = "https://news.example.com/detail/42";
        String body = "<p>这是应用状态中的真实正文，包含完整事实、背景、采访信息和结论。</p>".repeat(12);
        String html = "<html><head><title>财联社文章</title></head><body><div id='app'></div>"
                + "<script id='__NEXT_DATA__' type='application/json'>{\"props\":{\"pageProps\":{"
                + "\"articleDetail\":{\"brief\":\"摘要\",\"content\":\""
                + body.replace("\"", "\\\"")
                + "\"}}}}</script></body></html>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.extractor()).isEqualTo("jsoup-inline-state");
        assertThat(result.contentBody()).contains("应用状态中的真实正文");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void applicationStateAllowsPlainTextBodyInsideArticleContext() {
        String url = "https://news.example.com/info/26094280";
        String body = "详情状态中的完整正文，包含信息、发布时间、背景和结论。".repeat(8);
        String json = "{\"props\":{\"pageProps\":{\"article\":{\"articleContent\":{"
                + "\"title\":\"详情正文\",\"authorName\":\"作者\",\"content\":\""
                + body.replace("\\", "\\\\").replace("\"", "\\\"")
                + "\"}}}}}";
        String html = "<html><head><title>详情正文</title></head><body>"
                + "<script id='__NEXT_DATA__' type='application/json'>" + json + "</script></body></html>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.extractor()).isEqualTo("jsoup-inline-state");
        assertThat(result.contentBody()).contains("详情状态中的完整正文");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void explicitSemanticBodyKeepsAllContentParagraphs() {
        String url = "https://news.example.com/notice/42";
        String html = "<html><head><title>公告详情</title></head><body>"
                + "<section itemprop='articleBody'><p>公告范围：当前公开区域。</p>"
                + "<p>处理指南：请做好对应检查和后续安排。</p></section>"
                + "</body></html>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.extractor()).isEqualTo("jsoup-body-selector");
        assertThat(result.contentBody()).contains("公告范围", "处理指南");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void bodySelectorHandlesClassesThatNormalizeToTheSameToken() {
        String url = "https://news.example.com/article/duplicate-classes";
        String html = "<html><head><title>正文页</title></head><body>"
                + "<article class='article_content article-content'><p>"
                + "这是具有完整事实和上下文的真实正文，不应因样式类名归一化重名而提取失败。"
                + "</p></article></body></html>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.contentBody()).contains("真实正文");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void bodySelectorPrefersNestedSemanticContentOverArticleMetadataWrapper() {
        String url = "https://news.example.com/article/nested-content";
        String html = """
                <html><head>
                  <title>正文标题 - 示例站点</title>
                  <meta name='description' content='这是页面副标题，不属于正文。'>
                </head><body>
                  <div class='article-main-content'>
                    <div class='article-header'>
                      <h1>正文标题</h1>
                      <div class='article-meta'>作者账号 · 2026-08-03 16:00</div>
                      <div class='summary'>这是页面副标题，不属于正文。</div>
                    </div>
                    <div class='common-width content articleDetailContent'>
                      <p>这是需要保留的第一段真实正文，包含完整事实和上下文。</p>
                      <p>这是需要保留的第二段真实正文，用于说明后续影响。</p>
                    </div>
                    <div class='article-footer-txt'>转载合作、版权声明和寻求报道。</div>
                  </div>
                </body></html>
                """;
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.contentBody())
                .contains("第一段真实正文", "第二段真实正文")
                .doesNotContain("正文标题", "作者账号", "页面副标题", "转载合作", "寻求报道");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void bodySelectorKeepsLongSemanticBodyInsteadOfSelectingAnImageCaption() {
        String url = "https://knowledge.example.com/item/42";
        String paragraph = "这是百科详情中的真实正文段落，包含人物经历、背景资料、事实来源和后续影响。".repeat(12);
        String html = "<html><head><title>百科正文</title></head><body>"
                + "<div class='page-wrapper'><div class='J-lemma-content'>"
                + "<div class='para content-section'>" + paragraph + "</div>"
                + "<div class='lemma-content-single-image'><img src='/photo.jpg'><span>图片说明</span></div>"
                + "<div class='linked-card'><a href='/book/1'>相关作品一</a></div>"
                + "<div class='linked-card'><a href='/book/2'>相关作品二</a></div>"
                + "<div class='linked-card'><a href='/book/3'>相关作品三</a></div>"
                + "<div class='linked-card'><a href='/book/4'>相关作品四</a></div>"
                + "</div></div></body></html>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.contentBody()).contains("真实正文段落", "人物经历");
        assertThat(result.contentBody()).doesNotContain("相关作品一", "相关作品四");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void githubMarkdownBodyKeepsReadmeWithRepeatedAnchorHeadings() {
        String url = "https://github.com/example/project";
        StringBuilder readme = new StringBuilder("<article class='markdown-body'>");
        for (int index = 1; index <= 6; index++) {
            readme.append("<div class='markdown-heading'><h2><a href='#section-")
                    .append(index)
                    .append("'>章节 ")
                    .append(index)
                    .append("</a></h2></div><p>这是项目 README 的正文说明，包含安装、配置和使用方法。</p>");
        }
        readme.append("</article>");
        String html = "<html><head><title>example/project</title></head><body>"
                + readme + "</body></html>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.contentBody()).contains("章节 1", "章节 6", "README 的正文说明");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void errorShellAndMetadataOnlyPageAreNotReadableBodies() {
        String errorUrl = "https://github.com/example/unavailable";
        String errorHtml = "<html><body><article class='markdown-body'>"
                + "<p>Uh oh! There was an error while loading. Please reload this page.</p>"
                + "</article></body></html>";
        when(webArticleClient.fetch(errorUrl))
                .thenReturn(new WebArticleClient.ArticleResponse(errorUrl, errorUrl, errorHtml));

        OriginalContentExtractor.ExtractionResult error = service().extract(errorUrl);

        assertThat(error.contentBody()).isBlank();
        assertThat(error.status()).isEqualTo("empty");

        String metadataUrl = "https://news.example.com/item/metadata-only";
        String metadataHtml = "<html><head><meta name='description' content='热点概述'>"
                + "<meta property='og:image' content='https://cdn.example.com/cover.jpg'></head><body>"
                + "<article><h1>热点标题</h1><p>热点概述</p>"
                + "<img src='https://cdn.example.com/cover.jpg'></article></body></html>";
        when(webArticleClient.fetch(metadataUrl))
                .thenReturn(new WebArticleClient.ArticleResponse(metadataUrl, metadataUrl, metadataHtml));

        OriginalContentExtractor.ExtractionResult metadata = service().extract(metadataUrl);

        assertThat(metadata.contentBody()).isBlank();
        assertThat(metadata.status()).isEqualTo("empty");
    }

    @Test
    void repeatedRankingCardsAreRejectedInsteadOfSelectingOneCardAs正文() {
        String url = "https://news.example.com/ranking";
        StringBuilder cards = new StringBuilder();
        for (int index = 1; index <= 8; index++) {
            cards.append("<article class='ranking-card'><a href='/item/")
                    .append(index)
                    .append("'><img src='/cover/")
                    .append(index)
                    .append(".jpg'><h2>榜单栏目 ")
                    .append(index)
                    .append("</h2></a><p>这是栏目摘要，不是某条热点的原始正文。</p></article>");
        }
        String html = "<html><head><title>总排行</title></head><body><main class='ranking-list'>"
                + cards + "</main></body></html>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));
        when(readabilityWorkerClient.extract(url, html)).thenReturn(Optional.empty());

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.contentBody()).isBlank();
        assertThat(result.contentFormat()).isEqualTo("none");
        assertThat(result.status()).isEqualTo("empty");
    }

    @Test
    void applicationStateIgnoresSerializedFormatsAndReplyContent() {
        String url = "https://bbs.example.com/posts/42";
        String reply = "<p>这是一段很长的回复内容，但它不属于主帖正文。</p>".repeat(20);
        String serializedFormat = "{\"htmlV3\":\"<p>这只是序列化编辑器状态，不应直接展示。</p>\"}";
        String html = "<html><head><title>纯图片主帖</title></head><body><div id='app'></div>"
                + "<script id='__NEXT_DATA__' type='application/json'>{\"props\":{\"pageProps\":{"
                + "\"detail\":{\"thread\":{\"content\":\"<p><img src='/image.jpg'></p>\","
                + "\"format\":\"" + serializedFormat.replace("\"", "\\\"") + "\"},"
                + "\"replies\":{\"list\":[{\"content\":\"" + reply + "\"}]}}}}}</script>"
                + "</body></html>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));
        when(readabilityWorkerClient.extract(url, html)).thenReturn(Optional.empty());

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.contentBody()).isBlank();
        assertThat(result.status()).isEqualTo("empty");
    }

    @Test
    void jsoupFallbackReadsAssignedContentText() {
        String url = "https://ckxxapp.ckxx.net/pages/42.html";
        String body = "<p>这是页面脚本明确赋值的参考消息正文，包含完整事实与来源。</p>".repeat(10);
        String jsonString = "\"" + body.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        String html = "<html><head><title>参考消息</title></head><body><div id='articleContent'></div>"
                + "<script>var contentTxt =" + jsonString + ";</script></body></html>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));
        when(readabilityWorkerClient.extract(url, html)).thenReturn(Optional.empty());

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.extractor()).isEqualTo("jsoup-inline-assignment");
        assertThat(result.contentBody()).contains("参考消息正文");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void jsoupFallbackReadsArticleBodyFromAssignedApplicationState() {
        String url = "https://news.example.com/article/469809";
        String paragraph = "这是内联状态中的文章正文，包含完整的事实依据和解释。".repeat(14);
        String html = """
                <html><head><title>状态文章</title></head><body>
                  <div id="root"><header>登录 注册 下载客户端</header></div>
                  <script>window.INITIAL_STORE={"articleStore":{"article":{"content":"<p>%s</p>"}}};</script>
                </body></html>
                """.formatted(paragraph);
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.extractor()).isEqualTo("jsoup-inline-state");
        assertThat(result.extractorVersion()).isEqualTo("7");
        assertThat(result.contentBody()).contains("内联状态中的文章正文");
        assertThat(result.status()).isEqualTo("ready");
    }

    @Test
    void jsoupFallbackDoesNotTreatAnUnstructuredPageShellAsArticleContent() {
        String url = "https://news.example.com/no-article";
        String html = "<html><head><title>列表页</title></head><body><main>"
                + "<nav>导航</nav><div>登录 注册 下载客户端 推荐 热门 作者卡与推荐列表</div>"
                + "</main></body></html>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));
        when(readabilityWorkerClient.extract(url, html)).thenReturn(Optional.empty());

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.contentBody()).isBlank();
        assertThat(result.contentFormat()).isEqualTo("none");
        assertThat(result.quality()).isEqualByComparingTo("0.0000");
        assertThat(result.status()).isEqualTo("empty");
    }

    @Test
    void staticFetchFailureCanReturnTrustedBrowserMediaWithoutInventingTextBody() {
        String url = "https://video.example.com/watch/42";
        when(webArticleClient.fetch(url)).thenThrow(new IllegalStateException("static fetch failed"));
        when(fallbackWorkerClient.extractWithBrowser(url)).thenReturn(Optional.of(
                new HotspotContentFallbackWorkerClient.FallbackResult(
                        "动态视频", "", "", "", "", "视频站点", "zh-CN", 0,
                        "playwright-media", "playwright-1.61.1", url, url, "",
                        List.of(new HotspotSourceMediaDTO(
                                "video",
                                "https://cdn.example.com/video/42.m3u8",
                                "page_browser",
                                "application/vnd.apple.mpegurl",
                                "动态视频",
                                0L,
                                120L,
                                1280,
                                720
                        ))
                )
        ));
        OriginalContentExtractor service = service();

        OriginalContentExtractor.ExtractionResult result = service.extract(url);

        assertThat(result.status()).isEqualTo("ready");
        assertThat(result.contentBody()).isBlank();
        assertThat(result.contentFormat()).isEqualTo("none");
        assertThat(result.extractor()).isEqualTo("playwright-media");
        assertThat(result.media()).extracting(HotspotSourceMediaDTO::sourceUrl)
                .containsExactly("https://cdn.example.com/video/42.m3u8");
    }

    private OriginalContentExtractor service() {
        return new OriginalContentExtractor(
                webArticleClient,
                readabilityWorkerClient,
                new OriginalMediaExtractor(),
                fallbackWorkerClient
        );
    }
}
