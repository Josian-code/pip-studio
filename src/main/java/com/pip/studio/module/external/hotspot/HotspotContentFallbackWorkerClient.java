package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.config.HotspotBrowserWorkerProperties;
import com.pip.studio.module.external.hotspot.config.HotspotTrafilaturaWorkerProperties;
import com.pip.studio.module.external.hotspot.model.dto.HotspotSourceMediaDTO;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * 固定调用受控正文降级 Worker，不接受用户提供的 Worker 地址。
 */
@Component
public class HotspotContentFallbackWorkerClient {

    private static final int MAX_RESPONSE_BYTES = 1024 * 1024;

    private final HotspotTrafilaturaWorkerProperties trafilatura;
    private final HotspotBrowserWorkerProperties browser;
    private final HttpClient httpClient;
    private final Semaphore trafilaturaPermits;
    private final Semaphore browserPermits;

    public HotspotContentFallbackWorkerClient(
            HotspotTrafilaturaWorkerProperties trafilatura,
            HotspotBrowserWorkerProperties browser
    ) {
        this.trafilatura = trafilatura;
        this.browser = browser;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(
                        250,
                        Math.max(trafilatura.getConnectTimeoutMillis(), browser.getConnectTimeoutMillis())
                )))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        this.trafilaturaPermits = new Semaphore(Math.max(1, trafilatura.getMaxConcurrentRequests()));
        this.browserPermits = new Semaphore(Math.max(1, browser.getMaxConcurrentRequests()));
    }

    /**
     * Trafilatura 只处理应用已经安全抓取的 HTML，不自行访问来源 URL。
     */
    public Optional<FallbackResult> extractWithTrafilatura(String url, String html) {
        if (!trafilatura.isEnabled() || clean(trafilatura.getBaseUrl()).isBlank() || clean(html).isBlank()) {
            return Optional.empty();
        }
        ObjectNode payload = JsonPayloads.objectNode();
        payload.put("url", clean(url));
        payload.put("html", html);
        return request(
                trafilatura.getBaseUrl(),
                trafilatura.getAuthToken(),
                trafilatura.getAcquireTimeoutMillis(),
                trafilatura.getResponseTimeoutMillis(),
                trafilaturaPermits,
                payload
        );
    }

    /**
     * Playwright Worker 在独立容器中按受控网络策略渲染动态网页。
     */
    public Optional<FallbackResult> extractWithBrowser(String url) {
        if (!browser.isEnabled() || clean(browser.getBaseUrl()).isBlank() || clean(url).isBlank()) {
            return Optional.empty();
        }
        ObjectNode payload = JsonPayloads.objectNode();
        payload.put("url", clean(url));
        return request(
                browser.getBaseUrl(),
                browser.getAuthToken(),
                browser.getAcquireTimeoutMillis(),
                browser.getResponseTimeoutMillis(),
                browserPermits,
                payload
        );
    }

    private Optional<FallbackResult> request(
            String baseUrl,
            String authToken,
            int acquireTimeoutMillis,
            int responseTimeoutMillis,
            Semaphore permits,
            ObjectNode payload
    ) {
        boolean acquired = false;
        try {
            acquired = permits.tryAcquire(Math.max(1, acquireTimeoutMillis), TimeUnit.MILLISECONDS);
            if (!acquired) {
                return Optional.empty();
            }
            HttpRequest.Builder request = HttpRequest.newBuilder(
                            URI.create(clean(baseUrl).replaceAll("/+$", "") + "/extract")
                    )
                    .timeout(Duration.ofMillis(Math.max(1000, responseTimeoutMillis)))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8));
            if (!clean(authToken).isBlank()) {
                request.header("Authorization", "Bearer " + clean(authToken));
            }
            HttpResponse<InputStream> response = httpClient.send(
                    request.build(),
                    HttpResponse.BodyHandlers.ofInputStream()
            );
            byte[] body;
            try (InputStream stream = response.body()) {
                body = stream == null ? new byte[0] : stream.readNBytes(MAX_RESPONSE_BYTES + 1);
            }
            if (response.statusCode() < 200
                    || response.statusCode() >= 300
                    || body.length == 0
                    || body.length > MAX_RESPONSE_BYTES) {
                return Optional.empty();
            }
            JsonNode root = JsonPayloads.parseJson(new String(body, StandardCharsets.UTF_8));
            if (root == null || !root.path("ok").asBoolean(false)) {
                return Optional.empty();
            }
            String content = JsonPayloads.textField(root, "content");
            List<HotspotSourceMediaDTO> media = media(root.path("media"));
            if (clean(content).isBlank() && media.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(new FallbackResult(
                    JsonPayloads.textField(root, "title"),
                    firstNotBlank(JsonPayloads.textField(root, "author"), JsonPayloads.textField(root, "byline")),
                    JsonPayloads.textField(root, "excerpt"),
                    content,
                    JsonPayloads.textField(root, "textContent"),
                    JsonPayloads.textField(root, "siteName"),
                    JsonPayloads.textField(root, "lang"),
                    Math.max(0, JsonPayloads.intField(root, "length")),
                    JsonPayloads.textField(root, "extractor"),
                    JsonPayloads.textField(root, "version"),
                    JsonPayloads.textField(root, "finalUrl"),
                    JsonPayloads.textField(root, "canonicalUrl"),
                    JsonPayloads.textField(root, "coverUrl"),
                    media
            ));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception ignored) {
            return Optional.empty();
        } finally {
            if (acquired) {
                permits.release();
            }
        }
    }

    private String firstNotBlank(String... values) {
        if (values != null) {
            for (String value : values) {
                if (!clean(value).isBlank()) {
                    return clean(value);
                }
            }
        }
        return "";
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private List<HotspotSourceMediaDTO> media(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<HotspotSourceMediaDTO> result = new ArrayList<>();
        for (JsonNode item : node) {
            if (item == null || clean(JsonPayloads.textField(item, "sourceUrl")).isBlank()) {
                continue;
            }
            result.add(new HotspotSourceMediaDTO(
                    JsonPayloads.textField(item, "type"),
                    JsonPayloads.textField(item, "sourceUrl"),
                    JsonPayloads.textField(item, "source"),
                    JsonPayloads.textField(item, "mimeType"),
                    JsonPayloads.textField(item, "title"),
                    Math.max(0L, item.path("sizeBytes").asLong(0L)),
                    Math.max(0L, item.path("durationSeconds").asLong(0L)),
                    Math.max(0, JsonPayloads.intField(item, "width")),
                    Math.max(0, JsonPayloads.intField(item, "height"))
            ));
        }
        return List.copyOf(result);
    }

    public record FallbackResult(
            String title,
            String author,
            String excerpt,
            String content,
            String textContent,
            String siteName,
            String lang,
            int length,
            String extractor,
            String version,
            String finalUrl,
            String canonicalUrl,
            String coverUrl,
            List<HotspotSourceMediaDTO> media
    ) {

        public FallbackResult(
                String title,
                String author,
                String excerpt,
                String content,
                String textContent,
                String siteName,
                String lang,
                int length,
                String extractor,
                String version,
                String finalUrl,
                String canonicalUrl,
                String coverUrl
        ) {
            this(
                    title,
                    author,
                    excerpt,
                    content,
                    textContent,
                    siteName,
                    lang,
                    length,
                    extractor,
                    version,
                    finalUrl,
                    canonicalUrl,
                    coverUrl,
                    List.of()
            );
        }

        public FallbackResult {
            media = media == null ? List.of() : List.copyOf(media);
        }
    }
}
