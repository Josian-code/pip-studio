package com.pip.studio.module.inspiration.service.content;

import com.pip.studio.module.external.hotspot.HotspotContentFallbackWorkerClient;
import com.pip.studio.module.external.hotspot.HotspotReadabilityWorkerClient;
import com.pip.studio.module.external.hotspot.WebArticleClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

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
                        "<article><script>alert(1)</script><p>正文内容</p><img src='/images/body.jpg'></article>",
                        "正文内容", "示例站点", "zh-CN", 240, "0.6.0"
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
        service.setFallbackWorkerClient(fallbackWorkerClient);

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
        service.setFallbackWorkerClient(fallbackWorkerClient);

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
        when(readabilityWorkerClient.extract(url, html)).thenReturn(Optional.empty());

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
    void jsoupFallbackDoesNotTreatAnUnstructuredPageShellAsArticleContent() {
        String url = "https://news.example.com/no-article";
        String html = "<html><head><title>列表页</title></head><body><nav>导航</nav><div>作者卡与推荐列表</div></body></html>";
        when(webArticleClient.fetch(url)).thenReturn(new WebArticleClient.ArticleResponse(url, url, html));
        when(readabilityWorkerClient.extract(url, html)).thenReturn(Optional.empty());

        OriginalContentExtractor.ExtractionResult result = service().extract(url);

        assertThat(result.contentBody()).isBlank();
        assertThat(result.contentFormat()).isEqualTo("none");
        assertThat(result.quality()).isEqualByComparingTo("0.0000");
        assertThat(result.status()).isEqualTo("partial");
    }

    private OriginalContentExtractor service() {
        return new OriginalContentExtractor(webArticleClient, readabilityWorkerClient);
    }
}
