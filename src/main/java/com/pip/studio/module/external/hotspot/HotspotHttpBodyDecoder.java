package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 热点外部 HTTP 响应体解码器，统一公开渠道抓取和原文预览的 charset 识别规则。
 */
final class HotspotHttpBodyDecoder {

    /**
     * HTTP Content-Type 字符集匹配规则。
     */
    private static final Pattern CONTENT_TYPE_CHARSET_PATTERN = Pattern.compile("(?i)charset\\s*=\\s*\"?([^;\\s\"]+)\"?");
    /**
     * XML 声明字符集匹配规则。
     */
    private static final Pattern XML_ENCODING_PATTERN = Pattern.compile("(?is)^\\s*<\\?xml[^>]*encoding\\s*=\\s*['\"]([^'\"]+)['\"]");
    /**
     * HTML meta charset 声明匹配规则。
     */
    private static final Pattern HTML_META_CHARSET_PATTERN = Pattern.compile(
            "(?is)<meta\\b[^>]*\\bcharset\\s*=\\s*['\"]?\\s*([^\\s'\">;]+)"
    );
    /**
     * HTML http-equiv Content-Type 中的 charset 声明匹配规则。
     */
    private static final Pattern HTML_META_CONTENT_TYPE_PATTERN = Pattern.compile(
            "(?is)<meta\\b[^>]*\\bcontent\\s*=\\s*['\"][^'\"]*?charset\\s*=\\s*([^\\s;\"']+)"
                    + "[^>]*\\bhttp-equiv\\s*=\\s*['\"]?content-type"
                    + "|<meta\\b[^>]*\\bhttp-equiv\\s*=\\s*['\"]?content-type[^>]*"
                    + "\\bcontent\\s*=\\s*['\"][^'\"]*?charset\\s*=\\s*([^\\s;\"']+)"
    );

    private HotspotHttpBodyDecoder() {
    }

    /**
     * 解码 HTTP 响应体。优先读取 Content-Type charset，再读取 XML encoding 声明，最后回退 UTF-8。
     *
     * @param body        响应字节
     * @param contentType Content-Type 响应头
     * @return 解码后的文本
     */
    public static String decode(byte[] body, String contentType) {
        if (body == null || body.length == 0) {
            return "";
        }
        Charset charset = charsetFromContentType(contentType);
        if (charset == null) {
            charset = charsetFromXmlDeclaration(body);
        }
        if (charset == null) {
            charset = charsetFromHtmlDeclaration(body);
        }
        return new String(body, charset == null ? StandardCharsets.UTF_8 : charset);
    }

    private static Charset charsetFromContentType(String contentType) {
        Matcher matcher = CONTENT_TYPE_CHARSET_PATTERN.matcher(JsonPayloads.valueOrEmpty(contentType));
        if (!matcher.find()) {
            return null;
        }
        return charsetByName(matcher.group(1));
    }

    private static Charset charsetFromXmlDeclaration(byte[] body) {
        String prefix = new String(body, 0, Math.min(body.length, 256), StandardCharsets.ISO_8859_1);
        Matcher matcher = XML_ENCODING_PATTERN.matcher(prefix);
        if (!matcher.find()) {
            return null;
        }
        return charsetByName(matcher.group(1));
    }

    private static Charset charsetFromHtmlDeclaration(byte[] body) {
        String prefix = new String(body, 0, Math.min(body.length, 16 * 1024), StandardCharsets.ISO_8859_1);
        Matcher direct = HTML_META_CHARSET_PATTERN.matcher(prefix);
        if (direct.find()) {
            Charset charset = charsetByName(direct.group(1));
            if (charset != null) {
                return charset;
            }
        }
        Matcher contentType = HTML_META_CONTENT_TYPE_PATTERN.matcher(prefix);
        while (contentType.find()) {
            String value = contentType.group(1) == null ? contentType.group(2) : contentType.group(1);
            Charset charset = charsetByName(value);
            if (charset != null) {
                return charset;
            }
        }
        return null;
    }

    private static Charset charsetByName(String charsetName) {
        String cleanName = JsonPayloads.valueOrEmpty(charsetName).strip();
        if (cleanName.isBlank()) {
            return null;
        }
        try {
            return Charset.forName(cleanName);
        } catch (Exception ex) {
            return null;
        }
    }
}
