package com.pip.studio.module.content.service;

import com.pip.studio.module.content.model.dto.WebpageReferenceDTO;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WebpageReferenceServiceTest {

    private final WebpageReferenceService service = new WebpageReferenceService(null);

    @Test
    void extractsGenericArticleReference() {
        String html = """
                <html>
                  <head>
                    <meta property="og:title" content="外部文章标题">
                  </head>
                  <body>
                    <nav>导航内容应该被移除</nav>
                    <article>
                      <h1>外部文章标题</h1>
                      <p>第一段内容用于描述这篇外部文章的背景和核心问题，长度足够进入正文摘要。</p>
                      <p>第二段内容继续补充上下文，确保普通网页提取结果达到最低长度要求。</p>
                      <blockquote>引用内容会被转换成 Markdown 引用。</blockquote>
                      <ul><li>列表项目也会被保留为要点。</li></ul>
                    </article>
                  </body>
                </html>
                """;

        WebpageReferenceDTO result = service.extractReference("https://example.com/article", html);

        assertThat(result.url()).isEqualTo("https://example.com/article");
        assertThat(result.title()).isEqualTo("外部文章标题");
        assertThat(result.markdown()).contains("# 外部文章标题");
        assertThat(result.markdown()).contains("> 引用内容会被转换成 Markdown 引用。");
        assertThat(result.markdown()).contains("- 列表项目也会被保留为要点。");
        assertThat(result.markdown()).doesNotContain("导航内容应该被移除");
    }

    @Test
    void extractsWechatReference() {
        String html = """
                <html>
                  <body>
                    <h1 id="activity-name">公众号文章标题</h1>
                    <div id="js_content">
                      <p>公众号正文第一段，介绍贴图创作场景和内容来源。</p>
                      <p>公众号正文第二段，继续提供足够的摘要信息。</p>
                    </div>
                  </body>
                </html>
                """;

        WebpageReferenceDTO result = service.extractReference("https://mp.weixin.qq.com/s/example", html);

        assertThat(result.url()).isEqualTo("https://mp.weixin.qq.com/s/example");
        assertThat(result.title()).isEqualTo("公众号文章标题");
        assertThat(result.markdown()).startsWith("# 公众号文章标题");
        assertThat(result.markdown()).contains("公众号正文第一段");
    }
}
