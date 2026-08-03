package com.pip.studio.module.external.hotspot;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotHttpBodyDecoderTest {

    @Test
    void decodesBodyUsingContentTypeCharset() throws Exception {
        byte[] body = "热点中文".getBytes(Charset.forName("GBK"));

        assertThat(decode(body, "text/html; charset=GBK"))
                .isEqualTo("热点中文");
    }

    @Test
    void decodesXmlBodyUsingEncodingDeclarationWhenContentTypeHasNoCharset() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"GBK\"?><rss><title>热点中文</title></rss>";
        byte[] body = xml.getBytes(Charset.forName("GBK"));

        assertThat(decode(body, "application/rss+xml"))
                .isEqualTo(xml);
    }

    @Test
    void fallsBackToUtf8WhenCharsetIsInvalidOrMissing() throws Exception {
        byte[] body = "fallback 热点".getBytes(StandardCharsets.UTF_8);

        assertThat(decode(body, "text/html; charset=not-a-real-charset"))
                .isEqualTo("fallback 热点");
        assertThat(decode(body, ""))
                .isEqualTo("fallback 热点");
    }

    @Test
    void decodesHtmlUsingMetaCharsetWhenHttpHeaderOmitsCharset() throws Exception {
        String html = "<html><head><meta charset=\"gbk\"></head><body>热点中文</body></html>";
        byte[] body = html.getBytes(Charset.forName("GBK"));

        assertThat(decode(body, "text/html"))
                .isEqualTo(html);
    }

    @Test
    void decodesHtmlUsingHttpEquivContentTypeCharset() throws Exception {
        String html = "<html><head><meta http-equiv=\"Content-Type\" content=\"text/html; charset=gbk\"></head>"
                + "<body>热点中文</body></html>";
        byte[] body = html.getBytes(Charset.forName("GBK"));

        assertThat(decode(body, "text/html"))
                .isEqualTo(html);
    }

    private String decode(byte[] body, String contentType) throws Exception {
        Class<?> decoderClass = Class.forName("com.pip.studio.module.external.hotspot.HotspotHttpBodyDecoder");
        Method method = decoderClass.getMethod("decode", byte[].class, String.class);
        return (String) method.invoke(null, body, contentType);
    }
}
