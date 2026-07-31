package com.pip.studio.module.external.hotspot;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotTextSanitizerTest {

    @Test
    void cleanHtmlTextRemovesMarkupDecodesEntitiesAndCompactsWhitespace() {
        String text = HotspotTextSanitizer.cleanHtmlText("""
                <p>AI&nbsp;<strong>热点</strong><br>
                继续 &amp; 升温</p>
                """);

        assertThat(text).isEqualTo("AI 热点 继续 & 升温");
    }

    @Test
    void summaryCleansHtmlAndCapsLengthAfterWhitespaceCompaction() {
        String text = HotspotTextSanitizer.summary("""
                <div>123&nbsp;456&nbsp;789</div>
                """, 7);

        assertThat(text).isEqualTo("123 456");
    }

    @Test
    void summaryKeepsCleanTextWhenMaxLengthIsNotPositive() {
        assertThat(HotspotTextSanitizer.summary("<p>热点&nbsp;摘要</p>", 0))
                .isEqualTo("热点 摘要");
    }

    @Test
    void sanitizeContentKeepsSemanticHtmlAndPlayableMediaButRemovesExecutableMarkup() {
        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeContent("""
                <article onclick="alert(1)">
                  <p>第一段 <a href="/posts/2">继续阅读</a></p>
                  <video src="/media/demo.mp4" poster="/media/demo.jpg" controls playsinline>
                    <source src="/media/demo.webm" type="video/webm">
                  </video>
                  <audio controls><source src="/media/demo.mp3" type="audio/mpeg"></audio>
                  <script>alert(2)</script>
                  <iframe src="https://unsafe.example.com"></iframe>
                </article>
                """, "html", "https://example.com/posts/1");

        assertThat(content.format()).isEqualTo("html");
        assertThat(content.body())
                .contains("<article>")
                .contains("https://example.com/posts/2")
                .contains("https://example.com/media/demo.mp4")
                .contains("https://example.com/media/demo.webm")
                .contains("https://example.com/media/demo.mp3")
                .contains("controls")
                .doesNotContain("onclick")
                .doesNotContain("script")
                .doesNotContain("iframe")
                .doesNotContain("alert");
    }

    @Test
    void sanitizeContentPreservesTextAndMarkdownLineStructure() {
        String text = "第一段\n\n\n    保留缩进\n第二段";

        assertThat(HotspotTextSanitizer.sanitizeContent(text, "text", "").body())
                .isEqualTo(text);
        assertThat(HotspotTextSanitizer.sanitizeContent(text, "markdown", "").body())
                .isEqualTo(text);
    }

    @Test
    void sanitizeContentUnwrapsCdataAndCorrectsMisdeclaredHtml() {
        HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeContent(
                "<![CDATA[<p>雪球正文 <strong>重点</strong></p><script>alert(1)</script>]]>",
                "text",
                "https://xueqiu.com/"
        );

        assertThat(content.format()).isEqualTo("html");
        assertThat(content.body())
                .contains("<p>雪球正文 <strong>重点</strong></p>")
                .doesNotContain("CDATA", "script", "alert");
    }
}
