package com.pip.studio.module.external.ai.client;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.common.enums.ModelUsageEvidenceStatusEnum;
import com.pip.studio.common.enums.ModelUsageMetricEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.ai.model.dto.*;
import okhttp3.*;

import java.io.IOException;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** 当前 AgentScope 版本没有 Responses 适配器；复用项目 OkHttp，实现一次有界的原生联网调用。 */
final class TextModelWebSearchTransport implements AutoCloseable {
    /** 解压后响应最多 2 MB，防止网关返回无限正文。 */
    private static final int MAX_BYTES = 2_000_000;
    /** 每次规划最多执行三次搜索工具，限制调用成本和耗时。 */
    private static final int MAX_TOOL_CALLS = 3;
    /** 与规划存储的数组上限保持一致，最多保留三十二个来源。 */
    private static final int MAX_SOURCES = 32;
    private final ObjectMapper mapper = new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private final OkHttpClient client = new OkHttpClient.Builder().retryOnConnectionFailure(false)
            .followRedirects(false).followSslRedirects(false).authenticator(Authenticator.NONE)
            .proxyAuthenticator(Authenticator.NONE).build();

    /** null 只表示明确不支持；超时、5xx 或不完整响应绝不触发第二次模型调用。 */
    TextModelCallResultDTO call(TextModelCallRequestDTO input, Consumer<TextModelCallEvidenceDTO> observer) {
        if (!"openai".equals(input.protocol())) return null;
        var evidence = evidence(null, ModelCallObservationStatusEnum.NOT_STARTED);
        boolean unsupported = false;
        try {
            var body = mapper.createObjectNode().put("model", input.model()).put("store", false).put("stream", false)
                    .put("max_output_tokens", input.maxTokens()).put("max_tool_calls", MAX_TOOL_CALLS)
                    .put("instructions", input.systemPrompt()).put("input", input.userPrompt()).put("tool_choice", "required");
            body.putArray("tools").addObject().put("type", "web_search");
            body.putArray("include").add("web_search_call.action.sources");
            var url = HttpUrl.get(input.baseUrl().replaceAll("/+$", ""));
            var target = url.newBuilder();
            if (!url.encodedPath().matches(".*/v[0-9]+")) target.addPathSegment("v1");
            var request = new Request.Builder().url(target.addPathSegment("responses").build())
                    .header("Authorization", "Bearer " + input.apiKey())
                    .post(RequestBody.create(mapper.writeValueAsBytes(body), MediaType.get("application/json"))).build();
            var exchanged = new AtomicBoolean();
            Duration timeout = Duration.ofSeconds(Math.max(1, input.timeoutSeconds()));
            var builder = client.newBuilder();
            if (ModelNetworkScope.proxy() != null) builder.proxy(ModelNetworkScope.proxy().toJavaProxy());
            var scoped = builder.callTimeout(timeout).connectTimeout(timeout).readTimeout(timeout).writeTimeout(timeout)
                    .addNetworkInterceptor(chain -> {
                        if (!exchanged.compareAndSet(false, true)) throw new IOException("Repeated model exchange");
                        return chain.proceed(chain.request());
                    }).build();
            evidence = evidence(null, ModelCallObservationStatusEnum.INTERRUPTED);
            try (var response = scoped.newCall(request).execute()) {
                var responseBody = response.body();
                if (responseBody == null || responseBody.contentLength() > MAX_BYTES) throw new IOException("Invalid model response");
                byte[] bytes = responseBody.byteStream().readNBytes(MAX_BYTES + 1);
                if (bytes.length > MAX_BYTES) throw new IOException("Model response too large");
                if (Set.of(404, 405, 501).contains(response.code())) {
                    unsupported = true;
                    return null;
                }
                JsonNode raw = mapper.readTree(bytes);
                if (response.code() == 400 && unsupportedTool(raw)) {
                    unsupported = true;
                    return null;
                }
                if (!response.isSuccessful()) throw new IOException("Model request rejected");
                evidence = evidence(raw, ModelCallObservationStatusEnum.RETURNED);
                if (!evidence.completeResponseObserved() || !"stop".equals(evidence.finishReason())) {
                    throw new IOException("Incomplete model response");
                }
                var sources = new LinkedHashMap<String, TextModelWebSearchDTO.Source>();
                var reply = new StringBuilder();
                boolean searched = false;
                for (JsonNode item : raw.path("output")) {
                    if ("web_search_call".equals(item.path("type").asText()) && "completed".equals(item.path("status").asText())) {
                        searched = true;
                        for (JsonNode source : item.path("action").path("sources")) addSource(sources, source);
                    }
                    if (!"message".equals(item.path("type").asText()) || !"assistant".equals(item.path("role").asText())) continue;
                    for (JsonNode content : item.path("content")) {
                        if (!"output_text".equals(content.path("type").asText())) continue;
                        reply.append(content.path("text").asText());
                        for (JsonNode source : content.path("annotations")) {
                            if ("url_citation".equals(source.path("type").asText())) addSource(sources, source);
                        }
                    }
                }
                // 不支持工具却返回 200 的兼容网关也不能伪装已经联网，更不能重发收费请求。
                if (!searched || reply.isEmpty()) throw new IOException("Web search was not completed");
                return new TextModelCallResultDTO("openai", reply.toString(), evidence,
                        new TextModelWebSearchDTO(true, List.copyOf(sources.values())));
            }
        } catch (Exception exception) {
            throw new BusinessException(Code.TEXT_MODEL_REQUEST_FAILED, "模型联网资料准备未完成，请检查当前模型是否支持联网搜索。", exception);
        } finally {
            if (!unsupported && observer != null) {
                try { observer.accept(evidence); } catch (RuntimeException ignored) { /* 观测失败不能重发模型。 */ }
            }
        }
    }

    private boolean unsupportedTool(JsonNode raw) {
        var error = raw.path("error");
        String message = error.path("message").asText("").toLowerCase(Locale.ROOT);
        String param = error.path("param").asText("");
        boolean tool = param.startsWith("tools") || param.equals("tool_choice") || message.contains("web_search");
        return tool && (message.contains("not support") || message.contains("unsupported") || message.contains("unknown"));
    }

    private void addSource(Map<String, TextModelWebSearchDTO.Source> sources, JsonNode source) {
        String value = source.path("url").asText("");
        if (sources.size() >= MAX_SOURCES || value.length() > 2048) return;
        var url = HttpUrl.parse(value);
        if (url == null || !url.username().isEmpty() || !url.password().isEmpty()) return;
        String title = source.path("title").asText(url.host());
        if (title.length() > 512) title = title.substring(0, 512);
        sources.putIfAbsent(url.toString(), new TextModelWebSearchDTO.Source(title, url.toString()));
    }

    private TextModelCallEvidenceDTO evidence(JsonNode raw, ModelCallObservationStatusEnum status) {
        var units = new EnumMap<ModelUsageMetricEnum, Long>(ModelUsageMetricEnum.class);
        if (raw != null) {
            var usage = raw.path("usage");
            count(units, ModelUsageMetricEnum.INPUT, usage.path("input_tokens"));
            count(units, ModelUsageMetricEnum.OUTPUT, usage.path("output_tokens"));
            count(units, ModelUsageMetricEnum.TOTAL, usage.path("total_tokens"));
        }
        boolean complete = raw != null && "response".equals(raw.path("object").asText())
                && "completed".equals(raw.path("status").asText()) && raw.path("output").isArray();
        var usage = units.containsKey(ModelUsageMetricEnum.INPUT) && units.containsKey(ModelUsageMetricEnum.OUTPUT)
                ? ModelUsageEvidenceStatusEnum.REPORTED : units.isEmpty() ? ModelUsageEvidenceStatusEnum.MISSING : ModelUsageEvidenceStatusEnum.PARTIAL;
        return new TextModelCallEvidenceDTO("openai-responses-web-search-v1", status, usage,
                raw == null ? null : identity(raw.path("id")), raw == null ? null : identity(raw.path("model")),
                complete ? "stop" : null, complete, complete, units);
    }

    private void count(Map<ModelUsageMetricEnum, Long> units, ModelUsageMetricEnum metric, JsonNode value) {
        if (value.isIntegralNumber() && value.canConvertToLong() && value.longValue() >= 0) units.put(metric, value.longValue());
    }

    private String identity(JsonNode value) {
        String text = value.asText("");
        return text.matches("[A-Za-z0-9][A-Za-z0-9_.:/-]{0,254}") ? text : null;
    }

    @Override public void close() {
        client.dispatcher().executorService().shutdown();
        client.connectionPool().evictAll();
    }
}
