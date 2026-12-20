package com.pip.studio.module.external.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Set;

/**
 * 图片模型外部 HTTP 客户端，负责第三方图片模型协议请求、响应解析和图片下载。
 */
@Component
public class ImageModelHttpClient {

    /**
     * 图片模型 HTTP 默认超时时间。
     */
    private static final int DEFAULT_TIMEOUT_SECONDS = 120;
    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(DEFAULT_TIMEOUT_SECONDS))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /**
     * 发送 JSON POST 请求。
     *
     * @param url          请求地址
     * @param headers      请求头
     * @param payload      请求体
     * @param providerName 服务商名称
     * @param okStatuses   成功状态码集合
     * @return 响应 JSON
     */
    public ObjectNode postJson(String url, Map<String, String> headers, JsonNode payload, String providerName, Set<Integer> okStatuses) {
        byte[] body = JsonPayloads.toJsonString(payload).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return postJsonBytes(url, headers, body, providerName, okStatuses);
    }

    /**
     * 发送原始 JSON 字节请求。
     *
     * @param url          请求地址
     * @param headers      请求头
     * @param body         请求体字节
     * @param providerName 服务商名称
     * @param okStatuses   成功状态码集合
     * @return 响应 JSON
     */
    public ObjectNode postJsonBytes(String url, Map<String, String> headers, byte[] body, String providerName, Set<Integer> okStatuses) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(trimTrailingSlash(url)))
                    .timeout(Duration.ofSeconds(DEFAULT_TIMEOUT_SECONDS))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body));
            appendHeaders(builder, headers);
            HttpResponse<String> response = ModelNetworkScope.http(httpClient).send(builder.build(), HttpResponse.BodyHandlers.ofString());
            ObjectNode data = parseJsonBody(response.body(), providerName, response.statusCode());
            if (!okStatuses.contains(response.statusCode())) {
                throw new BusinessException(Code.IMAGE_MODEL_REQUEST_FAILED);
            }
            return data;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.IMAGE_MODEL_REQUEST_FAILED, ex);
        }
    }

    /**
     * 发送 JSON GET 请求。
     *
     * @param url          请求地址
     * @param headers      请求头
     * @param providerName 服务商名称
     * @return 响应 JSON
     */
    public ObjectNode getJson(String url, Map<String, String> headers, String providerName) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(DEFAULT_TIMEOUT_SECONDS))
                    .GET();
            appendHeaders(builder, headers);
            HttpResponse<String> response = ModelNetworkScope.http(httpClient).send(builder.build(), HttpResponse.BodyHandlers.ofString());
            ObjectNode data = parseJsonBody(response.body(), providerName, response.statusCode());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new BusinessException(Code.IMAGE_MODEL_REQUEST_FAILED);
            }
            return data;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.IMAGE_MODEL_REQUEST_FAILED, ex);
        }
    }

    /**
     * 下载外部图片二进制。
     *
     * @param url 图片地址
     * @return 图片二进制
     */
    public byte[] downloadImage(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(DEFAULT_TIMEOUT_SECONDS))
                    .GET()
                    .build();
            HttpResponse<byte[]> response = ModelNetworkScope.http(httpClient).send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new BusinessException(Code.IMAGE_DOWNLOAD_FAILED);
            }
            return response.body();
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.IMAGE_DOWNLOAD_FAILED, ex);
        }
    }

    /**
     * 解析 JSON 响应。
     *
     * @param body         响应正文
     * @param providerName 服务商名称
     * @param statusCode   状态码
     * @return JSON 对象
     */
    ObjectNode parseJsonBody(String body, String providerName, int statusCode) {
        try {
            JsonNode node = JSON_MAPPER.readTree(JsonPayloads.valueOrEmpty(body));
            if (node == null || !node.isObject()) {
                throw new BusinessException(Code.IMAGE_MODEL_OUTPUT_INVALID);
            }
            return (ObjectNode) node;
        } catch (Exception ex) {
            String text = JsonPayloads.valueOrEmpty(body).replace("\n", " ").strip();
            if (text.isBlank()) {
                text = "<empty response>";
            }
            throw new BusinessException(Code.IMAGE_MODEL_OUTPUT_INVALID, ex);
        }
    }

    /**
     * 尝试解析 JSON 响应，失败时返回空对象，供 SDK 异常响应提取错误文案。
     *
     * @param body 响应正文
     * @return JSON 对象或空对象
     */
    ObjectNode parseJsonBodyOrEmpty(String body) {
        try {
            JsonNode node = JSON_MAPPER.readTree(JsonPayloads.valueOrEmpty(body));
            return node != null && node.isObject() ? (ObjectNode) node : JsonPayloads.objectNode();
        } catch (Exception ignored) {
            return JsonPayloads.objectNode();
        }
    }

    private void appendHeaders(HttpRequest.Builder builder, Map<String, String> headers) {
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (!JsonPayloads.text(entry.getValue()).isBlank()) {
                builder.header(entry.getKey(), entry.getValue());
            }
        }
    }

    String errorMessage(ObjectNode data) {
        ObjectNode error = data == null ? null : objectValue(data.get("error"));
        if (error != null && !error.isEmpty() && !JsonPayloads.nodeText(error.get("message")).isBlank()) {
            return JsonPayloads.nodeText(error.get("message"));
        }
        if (data != null && !JsonPayloads.nodeText(data.get("message")).isBlank()) {
            return JsonPayloads.nodeText(data.get("message"));
        }
        return String.valueOf(data);
    }

    private ObjectNode objectValue(JsonNode value) {
        return value != null && value.isObject() ? (ObjectNode) value : null;
    }

    private String trimTrailingSlash(String value) {
        String result = JsonPayloads.text(value);
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

}
