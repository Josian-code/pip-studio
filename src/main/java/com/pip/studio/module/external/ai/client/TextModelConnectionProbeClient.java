package com.pip.studio.module.external.ai.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.ai.model.dto.TextModelConnectionProbeRequestDTO;
import com.pip.studio.module.external.ai.model.dto.TextModelConnectionProbeResultDTO;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;

/**
 * 文本模型连通性外部探测客户端，负责发送最小真实请求并按 HTTP 状态判断连通结果。
 */
@Component
public class TextModelConnectionProbeClient {

    /**
     * 默认探测超时时间，单位秒。
     */
    private static final int DEFAULT_TIMEOUT_SECONDS = 20;
    /**
     * 最小探测超时时间，单位秒。
     */
    private static final int MIN_TIMEOUT_SECONDS = 1;
    /**
     * 连通性测试最大输出 token 数，控制上游消耗。
     */
    private static final int TEST_MAX_TOKENS = 16;
    /**
     * 上游响应预览最大字符数。
     */
    private static final int RESPONSE_PREVIEW_MAX_CHARS = 320;
    /**
     * 自动补 /v1 后的响应预览最大字符数，需要给提示文本留空间。
     */
    private static final int V1_RETRY_RESPONSE_PREVIEW_MAX_CHARS = 280;
    /**
     * OpenAI 兼容 chat completions 路径。
     */
    private static final String OPENAI_CHAT_COMPLETIONS_PATH = "/chat/completions";
    /**
     * Anthropic messages 路径。
     */
    private static final String ANTHROPIC_MESSAGES_PATH = "/messages";
    /**
     * HTTP 404 状态码，用于自动补 /v1 重试。
     */
    private static final int HTTP_NOT_FOUND = 404;
    /**
     * 默认 User-Agent，避免部分上游拒绝 Java 默认客户端标识。
     */
    private static final String DEFAULT_USER_AGENT = "PipStudio/ModelConnectionTest";
    /**
     * Anthropic 官方 API 版本。
     */
    private static final String ANTHROPIC_VERSION = "2023-06-01";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final ProbeHttpSender httpSender;

    /**
     * 使用 JDK HttpClient 构造默认探测客户端。
     */
    public TextModelConnectionProbeClient() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(DEFAULT_TIMEOUT_SECONDS))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        this.httpSender = request -> ModelNetworkScope.http(httpClient).send(request, HttpResponse.BodyHandlers.ofString());
    }

    TextModelConnectionProbeClient(ProbeHttpSender httpSender) {
        this.httpSender = httpSender;
    }

    /**
     * 发起文本模型连通性探测。HTTP 小于 400 即视为连通成功，响应体只作为展示摘要。
     *
     * @param request 探测请求
     * @return 探测结果
     */
    public TextModelConnectionProbeResultDTO probe(TextModelConnectionProbeRequestDTO request) {
        TextModelConnectionProbeRequestDTO safeRequest = request == null
                ? new TextModelConnectionProbeRequestDTO("", "", "", "", DEFAULT_TIMEOUT_SECONDS)
                : request;
        String protocol = "anthropic".equals(safeRequest.protocol()) ? "anthropic" : "openai";
        String baseUrl = trimTrailingSlash(safeRequest.baseUrl());
        String endpoint = endpointFor(protocol, baseUrl);
        ObjectNode payload = payloadFor(protocol, safeRequest.model());
        try {
            HttpResponse<String> response = send(endpoint, protocol, safeRequest, payload);
            int httpStatus = response.statusCode();
            if (httpStatus == HTTP_NOT_FOUND && shouldRetryWithV1(protocol, baseUrl)) {
                String v1Endpoint = endpointFor(protocol, baseUrl + "/v1");
                HttpResponse<String> v1Response = send(v1Endpoint, protocol, safeRequest, payload);
                int v1Status = v1Response.statusCode();
                if (isSuccessStatus(v1Status)) {
                    String preview = "Base URL 建议加上 /v1 前缀。" + truncate(v1Response.body(), V1_RETRY_RESPONSE_PREVIEW_MAX_CHARS);
                    return result(v1Status, v1Endpoint, preview, 1);
                }
            }
            return result(httpStatus, endpoint, truncate(response.body(), RESPONSE_PREVIEW_MAX_CHARS), 0);
        } catch (HttpTimeoutException ex) {
            return failedByException(endpoint, "Request timed out: " + JsonPayloads.text(ex.getMessage()), ex);
        } catch (Exception ex) {
            return failedByException(endpoint, "Request failed: " + JsonPayloads.text(ex.getMessage()), ex);
        }
    }

    private HttpResponse<String> send(
            String endpoint,
            String protocol,
            TextModelConnectionProbeRequestDTO request,
            ObjectNode payload
    ) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(Duration.ofSeconds(timeoutSeconds(request.timeoutSeconds())))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("User-Agent", DEFAULT_USER_AGENT)
                .POST(HttpRequest.BodyPublishers.ofString(OBJECT_MAPPER.writeValueAsString(payload)));
        appendAuthHeaders(builder, protocol, request.apiKey());
        return httpSender.send(builder.build());
    }

    private void appendAuthHeaders(HttpRequest.Builder builder, String protocol, String apiKey) {
        String key = JsonPayloads.text(apiKey);
        if (key.isBlank()) {
            return;
        }
        if ("anthropic".equals(protocol)) {
            builder.header("x-api-key", key);
            builder.header("anthropic-version", ANTHROPIC_VERSION);
            return;
        }
        builder.header("Authorization", "Bearer " + key);
    }

    private ObjectNode payloadFor(String protocol, String model) {
        ObjectNode payload = JsonPayloads.objectNode();
        payload.put("model", JsonPayloads.text(model));
        if ("anthropic".equals(protocol)) {
            payload.put("max_tokens", TEST_MAX_TOKENS);
            payload.set("messages", OBJECT_MAPPER.valueToTree(new Object[]{
                    Map.of("role", "user", "content", "hi")
            }));
            return payload;
        }
        payload.put("max_tokens", TEST_MAX_TOKENS);
        payload.set("messages", OBJECT_MAPPER.valueToTree(new Object[]{
                Map.of("role", "user", "content", "hi")
        }));
        return payload;
    }

    private TextModelConnectionProbeResultDTO result(int httpStatus, String endpoint, String responsePreview, int retryCount) {
        String preview = safeProviderText(responsePreview);
        if (isSuccessStatus(httpStatus)) {
            return new TextModelConnectionProbeResultDTO(true, httpStatus, endpoint, preview, retryCount, preview);
        }
        String message = httpErrorMessage(httpStatus, preview);
        return new TextModelConnectionProbeResultDTO(false, httpStatus, endpoint, preview, retryCount, message);
    }

    private TextModelConnectionProbeResultDTO failedByException(String endpoint, String message, Exception ex) {
        String safeMessage = safeProviderText(message);
        return new TextModelConnectionProbeResultDTO(false, 0, endpoint, "", 0, safeMessage.isBlank() ? ex.getClass().getSimpleName() : safeMessage);
    }

    private boolean isSuccessStatus(int statusCode) {
        return statusCode > 0 && statusCode < 400;
    }

    private String httpErrorMessage(int statusCode, String body) {
        HttpStatus status = HttpStatus.resolve(statusCode);
        String statusText = status == null ? String.valueOf(statusCode) : statusCode + " " + status.getReasonPhrase();
        String safeBody = safeProviderText(body);
        return safeBody.isBlank() ? "HTTP " + statusText : "HTTP " + statusText + ": " + safeBody;
    }

    private String endpointFor(String protocol, String baseUrl) {
        String base = trimTrailingSlash(baseUrl);
        String path = "anthropic".equals(protocol) ? ANTHROPIC_MESSAGES_PATH : OPENAI_CHAT_COMPLETIONS_PATH;
        if (base.toLowerCase(Locale.ROOT).endsWith(path)) {
            return base;
        }
        return base + path;
    }

    private boolean shouldRetryWithV1(String protocol, String baseUrl) {
        String normalized = trimTrailingSlash(baseUrl).toLowerCase(Locale.ROOT);
        String path = "anthropic".equals(protocol) ? ANTHROPIC_MESSAGES_PATH : OPENAI_CHAT_COMPLETIONS_PATH;
        return !normalized.endsWith("/v1") && !normalized.endsWith(path);
    }

    private int timeoutSeconds(int timeoutSeconds) {
        return Math.max(timeoutSeconds <= 0 ? DEFAULT_TIMEOUT_SECONDS : timeoutSeconds, MIN_TIMEOUT_SECONDS);
    }

    private String trimTrailingSlash(String value) {
        String result = JsonPayloads.text(value);
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private String truncate(String body, int limit) {
        String text = JsonPayloads.text(body);
        if (text.codePointCount(0, text.length()) <= limit) {
            return text;
        }
        return text.codePoints()
                .limit(limit)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString();
    }

    private String safeProviderText(String message) {
        String text = JsonPayloads.text(message);
        if (text.isBlank()) {
            return "";
        }
        return text
                .replaceAll("sk-[A-Za-z0-9_\\-]{8,}", "sk-***")
                .replaceAll("(?i)(api[_-]?key|authorization|token|secret)\\s*[:=]\\s*[^\\s,;]+", "$1=***");
    }

    @FunctionalInterface
    interface ProbeHttpSender {

        HttpResponse<String> send(HttpRequest request) throws IOException, InterruptedException;
    }
}
