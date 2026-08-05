package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import org.brotli.dec.BrotliInputStream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.IDN;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

/**
 * 热点原文 HTTP 客户端，只负责安全请求、重定向校验、响应限制和字符集解码。
 */
@Component
public class WebArticleClient {

    /**
     * 原文抓取请求超时时间。
     */
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
    /**
     * 最大重定向次数。
     */
    private static final int MAX_REDIRECTS = 5;
    /**
     * 原文预览响应最大字节数。只用于按需抽取摘要，不承担完整素材下载。
     */
    private static final int MAX_RESPONSE_BYTES = 1024 * 1024;
    /**
     * 桌面浏览器 UA。
     */
    private static final String USER_AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124 Safari/537.36";
    /**
     * 可接受的原文 Content-Type。
     */
    private static final List<String> ALLOWED_CONTENT_TYPES = List.of(
            "text/",
            "application/json",
            "application/xml",
            "application/rss+xml",
            "application/atom+xml",
            "application/xhtml+xml"
    );

    private final ArticleHttpClient httpClient;
    private final HostResolver hostResolver;
    private final boolean allowFakeIpNetwork;

    /**
     * 使用 JDK HttpClient 构造默认热点原文抓取适配器。
     */
    @Autowired
    public WebArticleClient(HotspotFetchProperties fetchProperties) {
        this(
                new JdkArticleHttpClient(fetchProperties),
                host -> List.of(InetAddress.getAllByName(host)),
                allowProxyFakeIpNetwork(fetchProperties)
        );
    }

    WebArticleClient(ArticleHttpClient httpClient, HostResolver hostResolver) {
        this(httpClient, hostResolver, false);
    }

    WebArticleClient(
            ArticleHttpClient httpClient,
            HostResolver hostResolver,
            boolean allowFakeIpNetwork
    ) {
        this.httpClient = httpClient;
        this.hostResolver = hostResolver;
        this.allowFakeIpNetwork = allowFakeIpNetwork;
    }

    /**
     * 抓取网页原始 HTML。方法会校验初始 URL、DNS 解析结果和每次重定向目标，拒绝内网、localhost 和元数据地址。
     *
     * @param sourceUrl 原文 URL
     * @return 原文 HTTP 响应
     */
    public ArticleResponse fetch(String sourceUrl) {
        URI requestUri = parseUri(sourceUrl, Code.HOTSPOT_URL_BLOCKED);
        URI current = requestUri;
        try {
            for (int redirectCount = 0; redirectCount <= MAX_REDIRECTS; redirectCount++) {
                validateUri(current, redirectCount == 0 ? Code.HOTSPOT_URL_BLOCKED : Code.HOTSPOT_URL_REDIRECT_BLOCKED);
                ArticleHttpResponse response = httpClient.get(current, REQUEST_TIMEOUT);
                int statusCode = response.statusCode();
                if (isRedirect(statusCode)) {
                    String location = firstHeader(response.headers(), "location");
                    if (location.isBlank()) {
                        throw new BusinessException(Code.HOTSPOT_ARTICLE_FETCH_FAILED);
                    }
                    current = current.resolve(location.strip());
                    if (redirectCount == MAX_REDIRECTS) {
                        throw new BusinessException(Code.HOTSPOT_URL_REDIRECT_BLOCKED);
                    }
                    continue;
                }
                if (statusCode < 200 || statusCode >= 300) {
                    throw new BusinessException(Code.HOTSPOT_ARTICLE_FETCH_FAILED);
                }
                String contentType = firstHeader(response.headers(), "content-type");
                assertContentLengthSupported(firstHeader(response.headers(), "content-length"));
                byte[] body = response.body() == null ? new byte[0] : response.body();
                if (body.length > MAX_RESPONSE_BYTES) {
                    throw new BusinessException(Code.HOTSPOT_ARTICLE_TOO_LARGE);
                }
                body = decodeContentEncoding(body, firstHeader(response.headers(), "content-encoding"));
                assertContentTypeSupported(contentType, body);
                String html = HotspotHttpBodyDecoder.decode(body, contentType);
                return new ArticleResponse(requestUri.toString(), current.toString(), html);
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessException(Code.HOTSPOT_ARTICLE_FETCH_FAILED, ex);
        } catch (IOException ex) {
            throw new BusinessException(Code.HOTSPOT_ARTICLE_FETCH_FAILED, ex);
        }
        throw new BusinessException(Code.HOTSPOT_ARTICLE_FETCH_FAILED);
    }

    private void validateUri(URI uri, Code blockedCode) {
        if (uri == null || uri.getScheme() == null || uri.getHost() == null) {
            throw new BusinessException(blockedCode);
        }
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new BusinessException(blockedCode);
        }
        if (uri.getUserInfo() != null) {
            throw new BusinessException(blockedCode);
        }
        String host = normalizeHost(uri.getHost());
        if (host.isBlank() || isBlockedHostLiteral(host)) {
            throw new BusinessException(blockedCode);
        }
        List<InetAddress> addresses;
        try {
            addresses = hostResolver.resolve(host);
        } catch (Exception ex) {
            throw new BusinessException(blockedCode, ex);
        }
        if (addresses == null || addresses.isEmpty() || addresses.stream().anyMatch(this::isBlockedAddress)) {
            throw new BusinessException(blockedCode);
        }
    }

    private URI parseUri(String value, Code blockedCode) {
        try {
            return URI.create(valueOrEmpty(value).strip());
        } catch (Exception ex) {
            throw new BusinessException(blockedCode, ex);
        }
    }

    private boolean isBlockedHostLiteral(String host) {
        String value = host.toLowerCase(Locale.ROOT);
        return "localhost".equals(value)
                || value.endsWith(".localhost")
                || value.endsWith(".local")
                || "metadata.google.internal".equals(value);
    }

    private boolean isBlockedAddress(InetAddress address) {
        if (address == null) {
            return true;
        }
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] raw = address.getAddress();
        if (raw.length == 4
                && (raw[0] & 0xff) == 198
                && ((raw[1] & 0xff) == 18 || (raw[1] & 0xff) == 19)) {
            return !allowFakeIpNetwork;
        }
        if (raw.length == 16 && ((raw[0] & 0xfe) == 0xfc)) {
            return true;
        }
        return raw.length == 4
                && (raw[0] & 0xff) == 169
                && (raw[1] & 0xff) == 254
                && (raw[2] & 0xff) == 169
                && (raw[3] & 0xff) == 254;
    }

    private void assertContentTypeSupported(String contentType, byte[] body) {
        String normalized = valueOrEmpty(contentType).toLowerCase(Locale.ROOT);
        if (normalized.isBlank()) {
            if (looksLikeTextDocument(body)) {
                return;
            }
            throw new BusinessException(Code.HOTSPOT_ARTICLE_CONTENT_TYPE_UNSUPPORTED);
        }
        boolean allowed = ALLOWED_CONTENT_TYPES.stream().anyMatch(normalized::startsWith);
        if (!allowed) {
            throw new BusinessException(Code.HOTSPOT_ARTICLE_CONTENT_TYPE_UNSUPPORTED);
        }
    }

    private boolean looksLikeTextDocument(byte[] body) {
        if (body == null || body.length == 0) {
            return false;
        }
        int inspectedBytes = Math.min(body.length, 512);
        String prefix = new String(body, 0, inspectedBytes, StandardCharsets.UTF_8)
                .replace("\uFEFF", "")
                .stripLeading()
                .toLowerCase(Locale.ROOT);
        return prefix.startsWith("<!doctype")
                || prefix.startsWith("<html")
                || prefix.startsWith("<?xml")
                || prefix.startsWith("{")
                || prefix.startsWith("[");
    }

    private void assertContentLengthSupported(String contentLength) {
        String value = valueOrEmpty(contentLength);
        if (value.isBlank()) {
            return;
        }
        try {
            if (Long.parseLong(value) > MAX_RESPONSE_BYTES) {
                throw new BusinessException(Code.HOTSPOT_ARTICLE_TOO_LARGE);
            }
        } catch (NumberFormatException ignored) {
            // 非标准 Content-Length 不作为失败原因，最终仍按实际 body 大小兜底。
        }
    }

    private byte[] decodeContentEncoding(byte[] body, String contentEncoding) throws IOException {
        byte[] decoded = body == null ? new byte[0] : body;
        List<String> encodings = List.of(valueOrEmpty(contentEncoding).toLowerCase(Locale.ROOT).split(","));
        for (int index = encodings.size() - 1; index >= 0; index--) {
            String encoding = encodings.get(index).strip();
            if (encoding.isBlank() || "identity".equals(encoding)) {
                continue;
            }
            try (InputStream input = switch (encoding) {
                case "gzip", "x-gzip" -> new GZIPInputStream(new ByteArrayInputStream(decoded));
                case "deflate" -> new InflaterInputStream(new ByteArrayInputStream(decoded));
                case "br" -> new BrotliInputStream(new ByteArrayInputStream(decoded));
                default -> throw new BusinessException(Code.HOTSPOT_ARTICLE_FETCH_FAILED);
            }) {
                decoded = readBounded(input);
            }
        }
        return decoded;
    }

    private byte[] readBounded(InputStream input) throws IOException {
        byte[] value = input.readNBytes(MAX_RESPONSE_BYTES + 1);
        if (value.length > MAX_RESPONSE_BYTES) {
            throw new BusinessException(Code.HOTSPOT_ARTICLE_TOO_LARGE);
        }
        return value;
    }

    private boolean isRedirect(int statusCode) {
        return statusCode == 301 || statusCode == 302 || statusCode == 303 || statusCode == 307 || statusCode == 308;
    }

    private String firstHeader(Map<String, List<String>> headers, String name) {
        if (headers == null || headers.isEmpty()) {
            return "";
        }
        String target = name.toLowerCase(Locale.ROOT);
        return headers.entrySet().stream()
                .filter(entry -> entry.getKey() != null && entry.getKey().toLowerCase(Locale.ROOT).equals(target))
                .flatMap(entry -> Optional.ofNullable(entry.getValue()).orElse(List.of()).stream())
                .findFirst()
                .orElse("");
    }

    private String normalizeHost(String host) {
        try {
            return IDN.toASCII(valueOrEmpty(host).strip().toLowerCase(Locale.ROOT));
        } catch (Exception ex) {
            return "";
        }
    }

    private String valueOrEmpty(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    static boolean allowProxyFakeIpNetwork(HotspotFetchProperties properties) {
        return properties != null
                && properties.isAllowFakeIpNetwork()
                && HotspotFetchClient.isProxyConfigured(properties.getProxyHost(), properties.getProxyPort());
    }

    public record ArticleResponse(
            String requestUrl,
            String finalUrl,
            String html
    ) {
    }

    record ArticleHttpResponse(int statusCode, Map<String, List<String>> headers, byte[] body) {
        ArticleHttpResponse(int statusCode, Map<String, List<String>> headers, String body) {
            this(statusCode, headers, valueOrEmptyStatic(body).getBytes(StandardCharsets.UTF_8));
        }

        private static String valueOrEmptyStatic(String value) {
            return value == null ? "" : value;
        }
    }

    interface ArticleHttpClient {
        ArticleHttpResponse get(URI uri, Duration timeout) throws IOException, InterruptedException;
    }

    interface HostResolver {
        List<InetAddress> resolve(String host) throws IOException;
    }

    private static final class JdkArticleHttpClient implements ArticleHttpClient {
        private final HttpClient client;

        private JdkArticleHttpClient(HotspotFetchProperties properties) {
            HotspotFetchProperties safeProperties = properties == null
                    ? new HotspotFetchProperties()
                    : properties;
            HttpClient.Builder builder = HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .connectTimeout(Duration.ofMillis(Math.max(250, safeProperties.getConnectTimeoutMillis())));
            if (HotspotFetchClient.isProxyConfigured(
                    safeProperties.getProxyHost(),
                    safeProperties.getProxyPort()
            )) {
                builder.proxy(ProxySelector.of(new InetSocketAddress(
                        safeProperties.getProxyHost().trim(),
                        safeProperties.getProxyPort()
                )));
            }
            this.client = builder.build();
        }

        @Override
        public ArticleHttpResponse get(URI uri, Duration timeout) throws IOException, InterruptedException {
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(timeout == null ? REQUEST_TIMEOUT : timeout)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml,application/json;q=0.9,*/*;q=0.1")
                    .header("Accept-Encoding", "gzip, deflate, br")
                    .GET()
                    .build();
            HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            Map<String, List<String>> headers = new LinkedHashMap<>();
            response.headers().map().forEach((key, values) -> headers.put(key.toLowerCase(Locale.ROOT), values));
            return new ArticleHttpResponse(response.statusCode(), headers, response.body());
        }
    }
}
