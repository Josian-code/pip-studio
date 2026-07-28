package com.pip.studio.module.external.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.ai.model.dto.ImageModelGenerationRequestDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 图片模型外部协议客户端，负责供应商 payload、签名、轮询、下载和错误转换。
 */
@Component
@RequiredArgsConstructor
public class ImageModelGenerationClient {

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    /**
     * 异步图片任务轮询间隔。
     */
    private static final int POLL_INTERVAL_SECONDS = 2;
    /**
     * Replicate 轮询最大等待时间。
     */
    private static final int REPLICATE_POLL_TIMEOUT_SECONDS = 300;
    /**
     * 即梦轮询最大次数。
     */
    private static final int JIMENG_POLL_MAX_ATTEMPTS = 60;
    /**
     * 图片 provider 支持的结束状态。
     */
    private static final Set<String> TERMINAL_REPLICATE_STATUSES = Set.of("succeeded", "failed", "canceled");

    private final ImageModelHttpClient imageModelHttpClient;
    private final ImageModelAgentScopeClient imageModelAgentScopeClient;

    public byte[] generateDoubaoImage(ImageModelGenerationRequestDTO request) {
        ObjectNode payload = JsonPayloads.objectNode();
        payload.put("model", text(request.model()));
        payload.put("prompt", JsonPayloads.valueOrEmpty(request.prompt()));
        payload.put("response_format", "url");
        payload.put("size", request.size());
        payload.put("stream", false);
        payload.put("watermark", false);
        ObjectNode data = agentScopeImageJson(request, "/images/generations", payload, "Doubao");
        return imageBytesFromDataArray(data, "图片模型没有返回图片链接：");
    }

    public byte[] generateOpenAiImage(ImageModelGenerationRequestDTO request) {
        ObjectNode payload = JsonPayloads.objectNode();
        String model = text(request.model());
        payload.put("model", model);
        payload.put("prompt", JsonPayloads.valueOrEmpty(request.prompt()));
        payload.put("n", 1);
        payload.put("size", request.size());
        if (model.startsWith("gpt-image-")) {
            payload.put("quality", "high");
            payload.put("output_format", "png");
        } else {
            payload.put("response_format", "url");
        }
        ObjectNode data = agentScopeImageJson(request, "/v1/images/generations", payload, "OpenAI");
        return imageBytesFromDataArray(data, "图片模型没有返回图片数据：");
    }

    public byte[] generateGeminiImage(ImageModelGenerationRequestDTO request) {
        ObjectNode textPart = JsonPayloads.objectNode();
        textPart.put("text", JsonPayloads.valueOrEmpty(request.prompt()));
        ObjectNode payload = JsonPayloads.objectNode();
        payload.set("contents", arrayOf(objectOf("parts", arrayOf(textPart))));
        payload.set("generationConfig", objectOf("responseModalities", arrayOf("TEXT", "IMAGE")));
        ObjectNode data = imageModelHttpClient.postJson(
                endpointUrl(request.baseUrl(), "/models/" + text(request.model()) + ":generateContent"),
                Map.of("x-goog-api-key", text(request.apiKey())),
                payload,
                "Gemini",
                Set.of(200)
        );
        ArrayNode candidates = arrayValue(data.get("candidates"));
        ObjectNode first = candidates.isEmpty() ? null : objectValue(candidates.get(0));
        ObjectNode content = first == null ? null : objectValue(first.get("content"));
        ArrayNode parts = content == null ? null : arrayValue(content.get("parts"));
        if (parts != null) {
            for (int i = 0; i < parts.size(); i++) {
                ObjectNode part = objectValue(parts.get(i));
                ObjectNode inline = part == null ? null : objectValue(part.get("inlineData"));
                String mimeType = inline == null ? "" : text(inline.get("mimeType"));
                String b64 = inline == null ? "" : text(inline.get("data"));
                if (mimeType.startsWith("image/") && !b64.isBlank()) {
                    return Base64.getDecoder().decode(b64);
                }
            }
        }
        throw new BusinessException(Code.IMAGE_MODEL_OUTPUT_INVALID);
    }

    public byte[] generateDashScopeImage(ImageModelGenerationRequestDTO request) {
        ObjectNode payload = JsonPayloads.objectNode();
        payload.put("model", text(request.model()));
        payload.set("input", objectOf("messages", arrayOf(
                objectOf("role", "user", "content", arrayOf(objectOf("text", JsonPayloads.valueOrEmpty(request.prompt()))))
        )));
        payload.set("parameters", objectOf("prompt_extend", false, "size", text(request.size()).replace("x", "*"), "watermark", false));
        ObjectNode data = imageModelHttpClient.postJson(
                endpointUrl(request.baseUrl(), "/services/aigc/multimodal-generation/generation"),
                bearerHeaders(request.apiKey()),
                payload,
                "DashScope",
                Set.of(200)
        );
        ObjectNode output = objectValue(data.get("output"));
        String image = output == null ? "" : text(output.get("result_image"));
        if (image.isBlank() && output != null && !output.isEmpty()) {
            ArrayNode choices = arrayValue(output.get("choices"));
            ObjectNode choice = choices.isEmpty() ? null : objectValue(choices.get(0));
            ObjectNode message = choice == null ? null : objectValue(choice.get("message"));
            ArrayNode content = message == null ? null : arrayValue(message.get("content"));
            if (content != null) {
                for (int i = 0; i < content.size(); i++) {
                    ObjectNode item = objectValue(content.get(i));
                    image = item == null ? "" : text(item.get("image"));
                    if (!image.isBlank()) {
                        break;
                    }
                }
            }
        }
        if (image.isBlank()) {
            throw new BusinessException(Code.IMAGE_MODEL_OUTPUT_INVALID);
        }
        return image.startsWith("http") ? imageModelHttpClient.downloadImage(image) : Base64.getDecoder().decode(stripDataUrlPrefix(image));
    }

    public byte[] generateMiniMaxImage(ImageModelGenerationRequestDTO request) {
        Size parsed = parseSize(request.size(), 1024, 1024);
        ObjectNode payload = JsonPayloads.objectNode();
        payload.put("model", text(request.model()));
        payload.put("prompt", JsonPayloads.valueOrEmpty(request.prompt()));
        payload.put("response_format", "base64");
        payload.put("width", parsed.width());
        payload.put("height", parsed.height());
        payload.put("n", 1);
        ObjectNode data = imageModelHttpClient.postJson(
                endpointUrl(request.baseUrl(), "/image_generation"),
                bearerHeaders(request.apiKey()),
                payload,
                "MiniMax",
                Set.of(200)
        );
        ObjectNode result = objectValue(data.get("data"));
        ArrayNode b64List = result == null ? null : arrayValue(result.get("image_base64"));
        String b64 = b64List == null || b64List.isEmpty() ? "" : text(b64List.get(0));
        if (b64.isBlank()) {
            throw new BusinessException(Code.IMAGE_MODEL_OUTPUT_INVALID);
        }
        return Base64.getDecoder().decode(stripDataUrlPrefix(b64));
    }

    public byte[] generateReplicateImage(ImageModelGenerationRequestDTO request) {
        String aspect = sizeToAspect(request.size());
        Map<String, String> headers = bearerHeaders(request.apiKey());
        headers.put("Prefer", "wait=60");
        ObjectNode payload = objectOf("input", objectOf(
                "prompt", JsonPayloads.valueOrEmpty(request.prompt()),
                "aspect_ratio", aspect,
                "number_of_images", 1,
                "output_format", "png"
        ));
        ObjectNode data = imageModelHttpClient.postJson(
                endpointUrl(request.baseUrl(), "/models/" + text(request.model()) + "/predictions"),
                headers,
                payload,
                "Replicate",
                Set.of(200, 201)
        );
        long deadline = System.nanoTime() + Duration.ofSeconds(REPLICATE_POLL_TIMEOUT_SECONDS).toNanos();
        while (!TERMINAL_REPLICATE_STATUSES.contains(text(data.get("status")))) {
            if (System.nanoTime() > deadline) {
                throw new BusinessException(Code.IMAGE_MODEL_REQUEST_FAILED);
            }
            sleepQuietly(POLL_INTERVAL_SECONDS);
            ObjectNode urls = objectValue(data.get("urls"));
            String pollUrl = urls == null ? "" : text(urls.get("get"));
            if (pollUrl.isBlank()) {
                throw new BusinessException(Code.IMAGE_MODEL_OUTPUT_INVALID);
            }
            data = imageModelHttpClient.getJson(pollUrl, headers, "Replicate");
        }
        if (!"succeeded".equals(text(data.get("status")))) {
            throw new BusinessException(Code.IMAGE_MODEL_REQUEST_FAILED);
        }
        JsonNode output = data.get("output");
        String url = "";
        if (output != null && output.isArray() && !output.isEmpty()) {
            url = imageUrlFromNode(output.get(0));
        } else {
            url = imageUrlFromNode(output);
        }
        if (url.isBlank()) {
            throw new BusinessException(Code.IMAGE_MODEL_OUTPUT_INVALID);
        }
        return imageModelHttpClient.downloadImage(url);
    }

    public byte[] generateAzureOpenAiImage(ImageModelGenerationRequestDTO request) {
        String baseUrl = text(request.baseUrl());
        if (baseUrl.isBlank()) {
            throw new BusinessException(Code.IMAGE_MODEL_CONFIG_INVALID);
        }
        String deployment = blankDefault(request.deployment(), request.model());
        ObjectNode payload = JsonPayloads.objectNode();
        payload.put("prompt", JsonPayloads.valueOrEmpty(request.prompt()));
        payload.put("size", request.size());
        payload.put("n", 1);
        payload.put("quality", "medium");
        ObjectNode data = imageModelHttpClient.postJson(
                endpointUrl(baseUrl, "/deployments/" + urlEncodePathSegment(deployment) + "/images/generations?api-version=2025-04-01-preview"),
                Map.of("api-key", text(request.apiKey())),
                payload,
                "Azure OpenAI",
                Set.of(200)
        );
        return imageBytesFromDataArray(data, "Azure OpenAI 响应中没有图片数据：");
    }

    public byte[] generateOpenRouterImage(ImageModelGenerationRequestDTO request) {
        ObjectNode payload = JsonPayloads.objectNode();
        payload.put("model", text(request.model()));
        payload.set("messages", arrayOf(objectOf("role", "user", "content", JsonPayloads.valueOrEmpty(request.prompt()))));
        payload.set("modalities", arrayOf("image"));
        payload.put("stream", false);
        payload.set("image_config", objectOf("aspect_ratio", sizeToAspect(request.size())));
        payload.set("provider", objectOf("require_parameters", true));
        ObjectNode data = imageModelHttpClient.postJson(
                endpointUrl(request.baseUrl(), "/chat/completions"),
                bearerHeaders(request.apiKey()),
                payload,
                "OpenRouter",
                Set.of(200)
        );
        ArrayNode choices = arrayValue(data.get("choices"));
        ObjectNode choice = choices.isEmpty() ? null : objectValue(choices.get(0));
        ObjectNode message = choice == null ? null : objectValue(choice.get("message"));
        String image = imageFromOpenRouterMessage(message);
        if (image.isBlank()) {
            throw new BusinessException(Code.IMAGE_MODEL_OUTPUT_INVALID);
        }
        return image.startsWith("http") ? imageModelHttpClient.downloadImage(image) : Base64.getDecoder().decode(stripDataUrlPrefix(image));
    }

    public byte[] generateJimengImage(ImageModelGenerationRequestDTO request) {
        if (text(request.apiSecret()).isBlank()) {
            throw new BusinessException(Code.IMAGE_MODEL_CONFIG_INVALID);
        }
        Size parsed = parseSize(request.size(), 1024, 1024);
        ObjectNode submit = jimengRequest(request, "CVSync2AsyncSubmitTask", objectOf(
                "req_key", text(request.model()),
                "prompt", JsonPayloads.valueOrEmpty(request.prompt()),
                "width", parsed.width(),
                "height", parsed.height()
        ));
        ObjectNode submitData = objectValue(submit.get("data"));
        String taskId = submitData == null ? "" : text(submitData.get("task_id"));
        if (taskId.isBlank()) {
            throw new BusinessException(Code.IMAGE_MODEL_OUTPUT_INVALID);
        }
        for (int i = 0; i < JIMENG_POLL_MAX_ATTEMPTS; i++) {
            sleepQuietly(POLL_INTERVAL_SECONDS);
            ObjectNode result = jimengRequest(request, "CVSync2AsyncGetResult", objectOf(
                    "req_key", text(request.model()),
                    "task_id", taskId
            ));
            Integer code = intValue(result.get("code"));
            if (code != null && code == 10000) {
                ObjectNode data = objectValue(result.get("data"));
                ArrayNode b64List = data == null ? null : arrayValue(data.get("binary_data_base64"));
                if (b64List != null && !b64List.isEmpty()) {
                    return Base64.getDecoder().decode(stripDataUrlPrefix(text(b64List.get(0))));
                }
                ArrayNode urls = data == null ? null : arrayValue(data.get("image_urls"));
                String url = urls == null || urls.isEmpty() ? "" : text(urls.get(0));
                if (!url.isBlank()) {
                    return imageModelHttpClient.downloadImage(url);
                }
                throw new BusinessException(Code.IMAGE_MODEL_OUTPUT_INVALID);
            }
            ObjectNode data = objectValue(result.get("data"));
            String status = data == null ? "" : text(data.get("status"));
            if (code != null && Set.of("failed", "canceled").contains(status)) {
                throw new BusinessException(Code.IMAGE_MODEL_REQUEST_FAILED);
            }
        }
        throw new BusinessException(Code.IMAGE_MODEL_REQUEST_FAILED);
    }

    private ObjectNode agentScopeImageJson(ImageModelGenerationRequestDTO request, String endpoint, ObjectNode payload, String providerName) {
        return imageModelAgentScopeClient.callImageJson(
                text(request.apiKey()),
                text(request.baseUrl()),
                endpoint,
                payload,
                providerName,
                text(request.model())
        );
    }

    private byte[] imageBytesFromDataArray(ObjectNode data, String missingPrefix) {
        ArrayNode rows = arrayValue(data.get("data"));
        ObjectNode first = rows.isEmpty() ? null : objectValue(rows.get(0));
        if (first == null) {
            throw new BusinessException(Code.IMAGE_MODEL_OUTPUT_INVALID);
        }
        String b64 = text(first.get("b64_json"));
        if (!b64.isBlank()) {
            return Base64.getDecoder().decode(stripDataUrlPrefix(b64));
        }
        String url = text(first.get("url"));
        if (!url.isBlank()) {
            return imageModelHttpClient.downloadImage(url);
        }
        throw new BusinessException(Code.IMAGE_MODEL_OUTPUT_INVALID);
    }

    private String imageFromOpenRouterMessage(ObjectNode message) {
        if (message == null || message.isEmpty()) {
            return "";
        }
        ArrayNode images = arrayValue(message.get("images"));
        if (!images.isEmpty()) {
            String image = imageUrlFromNode(images.get(0));
            if (!image.isBlank()) {
                return image;
            }
        }
        JsonNode contentValue = message.get("content");
        if (contentValue != null && contentValue.isArray()) {
            ArrayNode content = arrayValue(contentValue);
            for (int i = 0; i < content.size(); i++) {
                ObjectNode item = objectValue(content.get(i));
                if (item == null || !"image".equals(text(item.get("type")))) {
                    continue;
                }
                String url = text(item.get("url"));
                if (url.isBlank()) {
                    ObjectNode imageUrl = objectValue(item.get("image_url"));
                    url = imageUrl == null ? "" : text(imageUrl.get("url"));
                }
                if (!url.isBlank()) {
                    return url;
                }
            }
        }
        return "";
    }

    private String imageUrlFromNode(JsonNode value) {
        if (value == null || value.isNull()) {
            return "";
        }
        if (value.isTextual()) {
            return text(value);
        }
        ObjectNode object = objectValue(value);
        return object == null ? "" : firstText(object.get("url"), object.get("uri"), object.get("image"));
    }

    private ObjectNode jimengRequest(ImageModelGenerationRequestDTO request, String action, ObjectNode body) {
        byte[] payload = JsonPayloads.toJsonString(body).getBytes(StandardCharsets.UTF_8);
        String baseUrl = trimTrailingSlash(request.baseUrl());
        String query = "Action=" + action + "&Version=2022-08-31";
        URI uri = URI.create(baseUrl);
        String host = blankDefault(uri.getAuthority(), baseUrl.replace("https://", "").replace("http://", ""));
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json");
        headers.put("Host", host);
        Map<String, String> signedHeaders = jimengSignedHeaders(
                "POST",
                "/",
                query,
                headers,
                payload,
                text(request.apiKey()),
                text(request.apiSecret())
        );
        return imageModelHttpClient.postJsonBytes(baseUrl + "/?" + query, signedHeaders, payload, "Jimeng", Set.of(200));
    }

    private Map<String, String> jimengSignedHeaders(String method, String path, String query, Map<String, String> headers, byte[] payload, String accessKey, String secretKey) {
        Instant now = Instant.now();
        DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);
        DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
        String dateStamp = dateFormatter.format(now);
        String amzDate = dateTimeFormatter.format(now);
        List<String> sortedKeys = headers.keySet().stream().sorted().toList();
        String signedHeaders = sortedKeys.stream().map(key -> key.toLowerCase(Locale.ROOT)).sorted().reduce((a, b) -> a + ";" + b).orElse("");
        StringBuilder canonicalHeaders = new StringBuilder();
        for (String key : sortedKeys) {
            canonicalHeaders.append(key.toLowerCase(Locale.ROOT)).append(":").append(headers.get(key)).append("\n");
        }
        String canonical = String.join("\n",
                method,
                path,
                query,
                canonicalHeaders.toString(),
                signedHeaders,
                sha256Hex(payload)
        );
        String region = "cn-north-1";
        String service = "cv";
        String scope = dateStamp + "/" + region + "/" + service + "/request";
        String stringToSign = String.join("\n",
                "HMAC-SHA256",
                amzDate,
                scope,
                sha256Hex(canonical.getBytes(StandardCharsets.UTF_8))
        );
        byte[] kDate = hmacSha256(secretKey.getBytes(StandardCharsets.UTF_8), dateStamp);
        byte[] kRegion = hmacSha256(kDate, region);
        byte[] kService = hmacSha256(kRegion, service);
        byte[] kSigning = hmacSha256(kService, "request");
        String signature = hex(hmacSha256(kSigning, stringToSign));
        Map<String, String> result = new LinkedHashMap<>(headers);
        result.put("Authorization", "HMAC-SHA256 Credential=" + accessKey + "/" + scope + ", SignedHeaders=" + signedHeaders + ", Signature=" + signature);
        result.put("X-Date", amzDate);
        return result;
    }

    private String sizeToAspect(String size) {
        if (text(size).contains(":")) {
            return text(size);
        }
        Size parsed = parseSize(size, 16, 9);
        double ratio = (double) parsed.width() / parsed.height();
        Map<String, Double> aspects = new LinkedHashMap<>();
        aspects.put("1:1", 1.0);
        aspects.put("16:9", 16.0 / 9.0);
        aspects.put("9:16", 9.0 / 16.0);
        aspects.put("4:3", 4.0 / 3.0);
        aspects.put("3:4", 3.0 / 4.0);
        aspects.put("3:2", 3.0 / 2.0);
        aspects.put("2:3", 2.0 / 3.0);
        for (Map.Entry<String, Double> entry : aspects.entrySet()) {
            if (Math.abs(ratio - entry.getValue()) < 0.15) {
                return entry.getKey();
            }
        }
        return "16:9";
    }

    private Size parseSize(String size, int fallbackWidth, int fallbackHeight) {
        String[] parts = text(size).toLowerCase(Locale.ROOT).replace("×", "x").split("x", 2);
        if (parts.length != 2) {
            return new Size(fallbackWidth, fallbackHeight);
        }
        try {
            int width = Integer.parseInt(parts[0].trim());
            int height = Integer.parseInt(parts[1].trim());
            if (width <= 0 || height <= 0) {
                return new Size(fallbackWidth, fallbackHeight);
            }
            return new Size(width, height);
        } catch (Exception ignored) {
            return new Size(fallbackWidth, fallbackHeight);
        }
    }

    private Map<String, String> bearerHeaders(String apiKey) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer " + text(apiKey));
        return headers;
    }

    private ObjectNode objectOf(Object... entries) {
        ObjectNode node = JsonPayloads.objectNode();
        if (entries == null) {
            return node;
        }
        for (int i = 0; i + 1 < entries.length; i += 2) {
            String key = text(entries[i]);
            if (key.isBlank()) {
                continue;
            }
            putValue(node, key, entries[i + 1]);
        }
        return node;
    }

    private ArrayNode arrayOf(Object... values) {
        ArrayNode node = JSON_MAPPER.createArrayNode();
        if (values == null) {
            return node;
        }
        for (Object value : values) {
            addValue(node, value);
        }
        return node;
    }

    private void putValue(ObjectNode node, String key, Object value) {
        if (value instanceof JsonNode jsonNode) {
            node.set(key, jsonNode);
        } else if (value instanceof Boolean bool) {
            node.put(key, bool);
        } else if (value instanceof Integer integer) {
            node.put(key, integer);
        } else if (value instanceof Long longValue) {
            node.put(key, longValue);
        } else if (value instanceof Double doubleValue) {
            node.put(key, doubleValue);
        } else if (value == null) {
            node.put(key, "");
        } else {
            node.put(key, JsonPayloads.valueOrEmpty(value));
        }
    }

    private void addValue(ArrayNode node, Object value) {
        if (value instanceof JsonNode jsonNode) {
            node.add(jsonNode);
        } else if (value instanceof Boolean bool) {
            node.add(bool);
        } else if (value instanceof Integer integer) {
            node.add(integer);
        } else if (value instanceof Long longValue) {
            node.add(longValue);
        } else if (value instanceof Double doubleValue) {
            node.add(doubleValue);
        } else if (value == null) {
            node.add("");
        } else {
            node.add(JsonPayloads.valueOrEmpty(value));
        }
    }

    private Integer intValue(JsonNode value) {
        if (value == null || value.isNull() || !value.canConvertToInt()) {
            return null;
        }
        return value.asInt();
    }

    private String endpointUrl(String baseUrl, String path) {
        return trimTrailingSlash(baseUrl) + path;
    }

    private String trimTrailingSlash(String value) {
        String result = text(value);
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private String firstText(Object... values) {
        for (Object value : values) {
            String text = text(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private ObjectNode objectValue(JsonNode value) {
        return value != null && value.isObject() ? (ObjectNode) value : null;
    }

    private ArrayNode arrayValue(JsonNode value) {
        return value != null && value.isArray() ? (ArrayNode) value : JSON_MAPPER.createArrayNode();
    }

    private String text(Object value) {
        return value instanceof JsonNode node ? JsonPayloads.nodeText(node) : JsonPayloads.text(value);
    }

    private String blankDefault(Object value, Object defaultValue) {
        String text = text(value);
        return text.isBlank() ? text(defaultValue) : text;
    }

    private String stripDataUrlPrefix(String value) {
        String text = text(value);
        int comma = text.indexOf(',');
        return text.startsWith("data:") && comma >= 0 ? text.substring(comma + 1) : text;
    }

    private String urlEncodePathSegment(String value) {
        return URLEncoder.encode(text(value), StandardCharsets.UTF_8).replace("+", "%20");
    }

    private void sleepQuietly(int seconds) {
        try {
            Thread.sleep(Duration.ofSeconds(seconds).toMillis());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessException(Code.IMAGE_MODEL_REQUEST_FAILED, ex);
        }
    }

    private byte[] hmacSha256(byte[] key, String msg) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(msg.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new BusinessException(Code.IMAGE_MODEL_REQUEST_FAILED, ex);
        }
    }

    private String sha256Hex(byte[] bytes) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception ex) {
            throw new BusinessException(Code.IMAGE_MODEL_REQUEST_FAILED, ex);
        }
    }

    private String hex(byte[] bytes) {
        StringBuilder builder = new StringBuilder();
        for (byte item : bytes) {
            builder.append(String.format("%02x", item));
        }
        return builder.toString();
    }

    private record Size(int width, int height) {
    }
}
