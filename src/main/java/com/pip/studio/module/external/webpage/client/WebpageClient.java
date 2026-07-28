package com.pip.studio.module.external.webpage.client;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.webpage.model.dto.WebpageResponse;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Pattern;

/**
 * 外部网页 HTTP 客户端，只负责请求、响应校验和字符集解码。
 */
@Component
public class WebpageClient {

    private static final int TIMEOUT_SECONDS = 10;
    private static final String DESKTOP_USER_AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36";
    private static final Pattern CHARSET_PATTERN = Pattern.compile("(?i)charset\\s*=\\s*\"?([^;\\s\"]+)");

    private final HttpClient httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(TIMEOUT_SECONDS))
            .build();

    /**
     * 获取网页原始 HTML。
     *
     * @param sourceUrl 网页地址，仅支持 http/https
     * @return 外部网页响应；不支持的地址和非 2xx 响应返回空响应
     */
    public WebpageResponse fetch(String sourceUrl) {
        String url = text(sourceUrl);
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return WebpageResponse.empty(url);
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(TIMEOUT_SECONDS))
                    .header("User-Agent", DESKTOP_USER_AGENT)
                    .GET()
                    .build();
            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return WebpageResponse.empty(url);
            }
            String html = decodeHttpBody(response.body(), response.headers().firstValue("Content-Type").orElse(""));
            return new WebpageResponse(url, html.strip());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessException(Code.WEBPAGE_FETCH_FAILED);
        } catch (IOException | IllegalArgumentException ex) {
            throw new BusinessException(Code.WEBPAGE_FETCH_FAILED);
        }
    }

    private String decodeHttpBody(byte[] body, String contentType) {
        byte[] safeBody = body == null ? new byte[0] : body;
        return new String(safeBody, charsetFromContentType(contentType));
    }

    private Charset charsetFromContentType(String contentType) {
        java.util.regex.Matcher matcher = CHARSET_PATTERN.matcher(valueOrEmpty(contentType));
        if (!matcher.find()) {
            return StandardCharsets.UTF_8;
        }
        try {
            return Charset.forName(matcher.group(1).strip());
        } catch (Exception ignored) {
            return StandardCharsets.UTF_8;
        }
    }

    private String text(Object value) {
        return valueOrEmpty(value).trim();
    }

    private String valueOrEmpty(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
