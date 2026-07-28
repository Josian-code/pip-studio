package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.IDN;
import java.net.InetAddress;
import java.net.URI;
import java.net.URLEncoder;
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

/**
 * 只访问提供方注册表中的固定官方 oEmbed endpoint。
 */
@Component
@Slf4j
public class OfficialOEmbedClient {

    private static final Duration REQUEST_TIMEOUT = Duration.ofMillis(2500);
    private static final int MAX_REDIRECTS = 2;
    private static final int MAX_RESPONSE_BYTES = 256 * 1024;

    private final HotspotMediaProviderRegistry registry;
    private final OEmbedHttpClient httpClient;
    private final HostResolver hostResolver;

    @Autowired
    public OfficialOEmbedClient(HotspotMediaProviderRegistry registry) {
        this(registry, new JdkOEmbedHttpClient(), host -> List.of(InetAddress.getAllByName(host)));
    }

    OfficialOEmbedClient(
            HotspotMediaProviderRegistry registry,
            OEmbedHttpClient httpClient,
            HostResolver hostResolver
    ) {
        this.registry = registry;
        this.httpClient = httpClient;
        this.hostResolver = hostResolver;
    }

    /**
     * 查询官方 oEmbed 元数据；未登记、失败或响应不可信时安静降级。
     */
    public Optional<OEmbedMetadata> fetch(String provider, String pageUrl, String sourceUrl) {
        Optional<HotspotMediaProviderRegistry.ProviderMatch> match = registry.oEmbedMatch(
                provider,
                pageUrl,
                sourceUrl
        );
        if (match.isEmpty()) {
            return Optional.empty();
        }
        HotspotMediaProviderRegistry.ProviderMatch safeMatch = match.get();
        URI current = requestUri(safeMatch);
        try {
            for (int redirectCount = 0; redirectCount <= MAX_REDIRECTS; redirectCount++) {
                validateEndpoint(safeMatch.definition(), current);
                OEmbedHttpResponse response = httpClient.get(current, REQUEST_TIMEOUT);
                if (isRedirect(response.statusCode())) {
                    String location = firstHeader(response.headers(), "location");
                    if (location.isBlank() || redirectCount == MAX_REDIRECTS) {
                        return Optional.empty();
                    }
                    current = current.resolve(location);
                    continue;
                }
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    return Optional.empty();
                }
                String contentType = firstHeader(response.headers(), "content-type").toLowerCase(Locale.ROOT);
                if (!contentType.startsWith("application/json") && !contentType.startsWith("text/json")) {
                    return Optional.empty();
                }
                byte[] body = response.body() == null ? new byte[0] : response.body();
                if (body.length == 0 || body.length > MAX_RESPONSE_BYTES) {
                    return Optional.empty();
                }
                return metadata(safeMatch.definition(), body);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (Exception ex) {
            log.debug("官方oEmbed元数据查询降级 provider={}", provider, ex);
        }
        return Optional.empty();
    }

    private URI requestUri(HotspotMediaProviderRegistry.ProviderMatch match) {
        String separator = match.definition().oEmbedEndpoint().getRawQuery() == null ? "?" : "&";
        return URI.create(match.definition().oEmbedEndpoint()
                + separator
                + "format=json&url="
                + URLEncoder.encode(match.sourceUrl(), StandardCharsets.UTF_8));
    }

    private Optional<OEmbedMetadata> metadata(
            HotspotMediaProviderRegistry.ProviderDefinition definition,
            byte[] body
    ) {
        JsonNode root = JsonPayloads.parseJson(new String(body, StandardCharsets.UTF_8));
        if (root == null || !root.isObject()) {
            return Optional.empty();
        }
        return Optional.of(new OEmbedMetadata(
                definition.key(),
                clean(JsonPayloads.textField(root, "title")),
                safePublicUrl(JsonPayloads.textField(root, "thumbnail_url")),
                Math.max(0, JsonPayloads.intField(root, "thumbnail_width")),
                Math.max(0, JsonPayloads.intField(root, "thumbnail_height")),
                clean(JsonPayloads.textField(root, "author_name")),
                clean(JsonPayloads.textField(root, "provider_name")),
                HotspotMediaProviderRegistry.VERSION
        ));
    }

    private void validateEndpoint(HotspotMediaProviderRegistry.ProviderDefinition definition, URI uri) throws IOException {
        if (!registry.endpointAllowed(definition, uri)) {
            throw new IOException("oEmbed endpoint is outside provider registry");
        }
        String host;
        try {
            host = IDN.toASCII(clean(uri.getHost()).toLowerCase(Locale.ROOT));
        } catch (Exception ex) {
            throw new IOException("oEmbed endpoint host is invalid", ex);
        }
        List<InetAddress> addresses = hostResolver.resolve(host);
        if (addresses == null || addresses.isEmpty() || addresses.stream().anyMatch(this::blockedAddress)) {
            throw new IOException("oEmbed endpoint resolved to a blocked address");
        }
    }

    private boolean blockedAddress(InetAddress address) {
        if (address == null
                || address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] raw = address.getAddress();
        return raw.length == 16 && ((raw[0] & 0xfe) == 0xfc)
                || raw.length == 4
                && (raw[0] & 0xff) == 169
                && (raw[1] & 0xff) == 254
                && (raw[2] & 0xff) == 169
                && (raw[3] & 0xff) == 254;
    }

    private String safePublicUrl(String value) {
        try {
            URI uri = URI.create(clean(value));
            String scheme = clean(uri.getScheme()).toLowerCase(Locale.ROOT);
            String host = clean(uri.getHost()).toLowerCase(Locale.ROOT);
            if (!("https".equals(scheme) || "http".equals(scheme))
                    || host.isBlank()
                    || uri.getUserInfo() != null
                    || "localhost".equals(host)
                    || host.endsWith(".localhost")
                    || host.endsWith(".local")) {
                return "";
            }
            return uri.toString();
        } catch (Exception ignored) {
            return "";
        }
    }

    private boolean isRedirect(int statusCode) {
        return statusCode == 301 || statusCode == 302 || statusCode == 303 || statusCode == 307 || statusCode == 308;
    }

    private String firstHeader(Map<String, List<String>> headers, String name) {
        if (headers == null) {
            return "";
        }
        return headers.entrySet().stream()
                .filter(entry -> entry.getKey() != null && entry.getKey().equalsIgnoreCase(name))
                .flatMap(entry -> Optional.ofNullable(entry.getValue()).orElse(List.of()).stream())
                .findFirst()
                .orElse("");
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    public record OEmbedMetadata(
            String provider,
            String title,
            String thumbnailUrl,
            int thumbnailWidth,
            int thumbnailHeight,
            String authorName,
            String providerName,
            String registryVersion
    ) {
    }

    record OEmbedHttpResponse(int statusCode, Map<String, List<String>> headers, byte[] body) {
    }

    interface OEmbedHttpClient {
        OEmbedHttpResponse get(URI uri, Duration timeout) throws IOException, InterruptedException;
    }

    interface HostResolver {
        List<InetAddress> resolve(String host) throws IOException;
    }

    private static final class JdkOEmbedHttpClient implements OEmbedHttpClient {
        private final HttpClient client = HttpClient.newBuilder()
                .connectTimeout(REQUEST_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();

        @Override
        public OEmbedHttpResponse get(URI uri, Duration timeout) throws IOException, InterruptedException {
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(timeout == null ? REQUEST_TIMEOUT : timeout)
                    .header("Accept", "application/json")
                    .header("User-Agent", "Pip-Studio-oEmbed/1.0")
                    .GET()
                    .build();
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            byte[] body;
            try (InputStream stream = response.body()) {
                body = stream == null ? new byte[0] : stream.readNBytes(MAX_RESPONSE_BYTES + 1);
            }
            Map<String, List<String>> headers = new LinkedHashMap<>();
            response.headers().map().forEach((key, values) -> headers.put(key.toLowerCase(Locale.ROOT), values));
            return new OEmbedHttpResponse(response.statusCode(), headers, body);
        }
    }
}
