package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.URI;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPOutputStream;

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
    void acceptsHtmlWhenUpstreamOmitsContentType() {
        String html = "<!doctype html><html><body><article><p>正文内容</p></article></body></html>";
        WebArticleClient adapter = adapter(
                (uri, timeout) -> new WebArticleClient.ArticleHttpResponse(200, Map.of(), html),
                publicResolver()
        );

        WebArticleClient.ArticleResponse result = adapter.fetch("https://example.com/news");

        assertThat(result.html()).contains("正文内容");
    }

    @Test
    void rejectsHeaderlessBinaryPayload() {
        WebArticleClient adapter = adapter(
                (uri, timeout) -> new WebArticleClient.ArticleHttpResponse(
                        200,
                        Map.of(),
                        new byte[]{0x00, 0x01, 0x02, 0x03}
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

    @Test
    void decodesGzipAndDeflateResponsesBeforeCharsetHandling() throws Exception {
        String html = "<html><body><article><p>压缩响应中的真实正文</p></article></body></html>";
        for (Map.Entry<String, byte[]> sample : Map.of(
                "gzip", gzip(html),
                "deflate", deflate(html)
        ).entrySet()) {
            WebArticleClient adapter = adapter(
                    (uri, timeout) -> new WebArticleClient.ArticleHttpResponse(
                            200,
                            headers(
                                    "Content-Type", "text/html; charset=utf-8",
                                    "Content-Encoding", sample.getKey(),
                                    "Content-Length", String.valueOf(sample.getValue().length)
                            ),
                            sample.getValue()
                    ),
                    publicResolver()
            );

            WebArticleClient.ArticleResponse result = adapter.fetch("https://example.com/" + sample.getKey());

            assertThat(result.html()).as(sample.getKey()).contains("压缩响应中的真实正文");
        }
    }

    @Test
    void rejectsCompressedResponseWhenDecodedBodyExceedsLimit() throws Exception {
        byte[] compressed = gzip("x".repeat(1024 * 1024 + 1));
        WebArticleClient adapter = adapter(
                (uri, timeout) -> new WebArticleClient.ArticleHttpResponse(
                        200,
                        headers(
                                "Content-Type", "text/html; charset=utf-8",
                                "Content-Encoding", "gzip",
                                "Content-Length", String.valueOf(compressed.length)
                        ),
                        compressed
                ),
                publicResolver()
        );

        assertThatThrownBy(() -> adapter.fetch("https://example.com/compressed-too-large"))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.HOTSPOT_ARTICLE_TOO_LARGE.getCode());
    }

    @Test
    void fakeIpNetworkIsAllowedOnlyBehindAnExplicitlyConfiguredProxy() throws Exception {
        WebArticleClient.ArticleHttpClient client = (uri, timeout) -> htmlResponse(
                "<html><body><article><p>代理后的正文</p></article></body></html>"
        );
        WebArticleClient.HostResolver fakeIpResolver = host -> List.of(InetAddress.getByName("198.18.0.43"));

        assertThatThrownBy(() -> new WebArticleClient(client, fakeIpResolver).fetch("https://example.com/news"))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt")
                .isEqualTo(Code.HOTSPOT_URL_BLOCKED.getCode());

        WebArticleClient.ArticleResponse result = new WebArticleClient(client, fakeIpResolver, true)
                .fetch("https://example.com/news");
        assertThat(result.html()).contains("代理后的正文");
    }

    @Test
    void fakeIpConfigurationRequiresBothSwitchAndUsableProxyEndpoint() {
        HotspotFetchProperties properties = new HotspotFetchProperties();
        properties.setAllowFakeIpNetwork(true);
        assertThat(WebArticleClient.allowProxyFakeIpNetwork(properties)).isFalse();

        properties.setProxyHost("127.0.0.1");
        properties.setProxyPort(7890);
        assertThat(WebArticleClient.allowProxyFakeIpNetwork(properties)).isTrue();

        properties.setAllowFakeIpNetwork(false);
        assertThat(WebArticleClient.allowProxyFakeIpNetwork(properties)).isFalse();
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

    private byte[] gzip(String value) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(output)) {
            gzip.write(value.getBytes(StandardCharsets.UTF_8));
        }
        return output.toByteArray();
    }

    private byte[] deflate(String value) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (DeflaterOutputStream deflate = new DeflaterOutputStream(output)) {
            deflate.write(value.getBytes(StandardCharsets.UTF_8));
        }
        return output.toByteArray();
    }
}
