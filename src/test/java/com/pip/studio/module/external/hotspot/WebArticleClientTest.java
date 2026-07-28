package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebArticleClientTest {

    @Test
    void rejectsLocalhostBeforeSendingHttpRequest() {
        AtomicInteger calls = new AtomicInteger();
        WebArticleClient adapter = adapter(
                (uri, timeout) -> {
                    calls.incrementAndGet();
                    return htmlResponse("<html></html>");
                },
                host -> List.of(InetAddress.getByName("127.0.0.1"))
        );

        assertThatThrownBy(() -> adapter.fetch("http://localhost/news"))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.HOTSPOT_URL_BLOCKED.getCode());
        assertThat(calls).hasValue(0);
    }

    @Test
    void rejectsRedirectToPrivateAddress() {
        WebArticleClient adapter = adapter(
                (uri, timeout) -> {
                    if ("example.com".equals(uri.getHost())) {
                        return new WebArticleClient.ArticleHttpResponse(
                                302,
                                headers("Location", "http://127.0.0.1/admin"),
                                ""
                        );
                    }
                    return htmlResponse("<html></html>");
                },
                host -> List.of(InetAddress.getByName("example.com".equals(host) ? "93.184.216.34" : "127.0.0.1"))
        );

        assertThatThrownBy(() -> adapter.fetch("https://example.com/news"))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.HOTSPOT_URL_REDIRECT_BLOCKED.getCode());
    }

    @Test
    void rejectsUnsupportedContentType() {
        WebArticleClient adapter = adapter(
                (uri, timeout) -> new WebArticleClient.ArticleHttpResponse(
                        200,
                        headers("Content-Type", "application/octet-stream"),
                        "binary"
                ),
                publicResolver()
        );

        assertThatThrownBy(() -> adapter.fetch("https://example.com/news"))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.HOTSPOT_ARTICLE_CONTENT_TYPE_UNSUPPORTED.getCode());
    }

    @Test
    void returnsDecodedHtmlWithoutApplyingBusinessExtraction() {
        WebArticleClient adapter = adapter(
                (uri, timeout) -> htmlResponse("""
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
                        """),
                publicResolver()
        );

        WebArticleClient.ArticleResponse result = adapter.fetch("https://example.com/news-1");

        assertThat(result.requestUrl()).isEqualTo("https://example.com/news-1");
        assertThat(result.finalUrl()).isEqualTo("https://example.com/news-1");
        assertThat(result.html()).contains("OpenAI 发布新产品", "第一段正文足够长");
    }

    private WebArticleClient adapter(WebArticleClient.ArticleHttpClient client, WebArticleClient.HostResolver resolver) {
        return new WebArticleClient(client, resolver);
    }

    private WebArticleClient.HostResolver publicResolver() {
        return host -> List.of(InetAddress.getByName("93.184.216.34"));
    }

    private WebArticleClient.ArticleHttpResponse htmlResponse(String body) {
        return new WebArticleClient.ArticleHttpResponse(
                200,
                headers("Content-Type", "text/html; charset=utf-8", "Content-Length", String.valueOf(body.getBytes(StandardCharsets.UTF_8).length)),
                body
        );
    }

    private Map<String, List<String>> headers(String... values) {
        Map<String, List<String>> headers = new LinkedHashMap<>();
        for (int i = 0; i + 1 < values.length; i += 2) {
            headers.put(values[i].toLowerCase(), List.of(values[i + 1]));
        }
        return headers;
    }
}
