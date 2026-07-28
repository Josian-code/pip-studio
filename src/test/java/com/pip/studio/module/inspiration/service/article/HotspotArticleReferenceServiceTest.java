package com.pip.studio.module.inspiration.service.article;

import com.pip.studio.module.external.hotspot.WebArticleClient;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotArticleReferenceServiceTest {

    private final HotspotArticleReferenceService service = new HotspotArticleReferenceService(
            null,
            null,
            null,
            null,
            null,
            null,
            null
    );

    @Test
    void extractsReferenceMetadataSummaryAndExcerptsInBusinessModule() {
        String html = """
                <html>
                  <head>
                    <title>Fallback title</title>
                    <link rel="canonical" href="https://example.com/canonical/news-1" />
                    <meta property="og:title" content="OpenAI 发布新产品" />
                    <meta name="author" content="Pip Reporter" />
                    <meta property="article:published_time" content="2026-07-06T10:15:00+08:00" />
                    <meta name="description" content="这是面向创作者的热点摘要。" />
                  </head>
                  <body>
                    <article>
                      <p>第一段正文足够长，用来验证引用摘录会被抽取，但不会把完整正文作为数据库资产保存。</p>
                      <p>第二段正文继续提供背景信息，方便 AI 发散时引用事实和背景。</p>
                    </article>
                  </body>
                </html>
                """;

        HotspotArticleReferenceService.ArticleExtraction result = service.extractArticle(
                new WebArticleClient.ArticleResponse(
                        "https://example.com/news-1",
                        "https://example.com/news-1",
                        html
                )
        );

        assertThat(result.title()).isEqualTo("OpenAI 发布新产品");
        assertThat(result.author()).isEqualTo("Pip Reporter");
        assertThat(result.canonicalUrl()).isEqualTo("https://example.com/canonical/news-1");
        assertThat(result.summary()).isEqualTo("这是面向创作者的热点摘要。");
        assertThat(result.excerpts()).hasSize(2);
        assertThat(result.contentHash()).hasSize(64);
        assertThat(result.extractStatus()).isEqualTo("success");
    }
}
