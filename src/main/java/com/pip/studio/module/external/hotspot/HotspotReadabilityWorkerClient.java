package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.config.HotspotReadabilityWorkerProperties;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * 固定调用受控 Mozilla Readability Worker，不接受用户提供的 Worker 地址。
 */
@Component
public class HotspotReadabilityWorkerClient {

    private static final int MAX_RESPONSE_BYTES = 1024 * 1024;

    private final HotspotReadabilityWorkerProperties properties;
    private final HttpClient httpClient;
    private final Semaphore permits;

    public HotspotReadabilityWorkerClient(HotspotReadabilityWorkerProperties properties) {
        this.properties = properties;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(250, properties.getConnectTimeoutMillis())))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        this.permits = new Semaphore(Math.max(1, properties.getMaxConcurrentRequests()));
    }

    /**
     * 使用 Readability 抽取正文；未启用、繁忙或 Worker 失败时返回 empty 由本地抽取降级。
     */
    public Optional<ReadabilityResult> extract(String url, String html) {
        String baseUrl = clean(properties.getBaseUrl());
        if (!properties.isEnabled() || baseUrl.isBlank() || clean(html).isBlank()) {
            return Optional.empty();
        }
        boolean acquired = false;
        try {
            acquired = permits.tryAcquire(
                    Math.max(1, properties.getAcquireTimeoutMillis()),
                    TimeUnit.MILLISECONDS
            );
            if (!acquired) {
                return Optional.empty();
            }
            ObjectNode payload = JsonPayloads.objectNode();
            payload.put("url", clean(url));
            payload.put("html", html);
            HttpRequest.Builder request = HttpRequest.newBuilder(
                            URI.create(baseUrl.replaceAll("/+$", "") + "/extract")
                    )
                    .timeout(Duration.ofMillis(Math.max(1000, properties.getResponseTimeoutMillis())))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8));
            if (!clean(properties.getAuthToken()).isBlank()) {
                request.header("Authorization", "Bearer " + clean(properties.getAuthToken()));
            }
            HttpResponse<byte[]> response = httpClient.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
            byte[] body = response.body() == null ? new byte[0] : response.body();
            if (response.statusCode() < 200 || response.statusCode() >= 300 || body.length > MAX_RESPONSE_BYTES) {
                return Optional.empty();
            }
            JsonNode root = JsonPayloads.parseJson(new String(body, StandardCharsets.UTF_8));
            if (root == null || !root.path("ok").asBoolean(false)) {
                return Optional.empty();
            }
            return Optional.of(new ReadabilityResult(
                    JsonPayloads.textField(root, "title"),
                    JsonPayloads.textField(root, "byline"),
                    JsonPayloads.textField(root, "excerpt"),
                    JsonPayloads.textField(root, "content"),
                    JsonPayloads.textField(root, "textContent"),
                    JsonPayloads.textField(root, "siteName"),
                    JsonPayloads.textField(root, "lang"),
                    Math.max(0, JsonPayloads.intField(root, "length")),
                    JsonPayloads.textField(root, "version")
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

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    public record ReadabilityResult(
            String title,
            String byline,
            String excerpt,
            String content,
            String textContent,
            String siteName,
            String lang,
            int length,
            String version
    ) {
    }
}
