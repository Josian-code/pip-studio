package com.pip.studio.module.external.ai.client;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.ai.model.dto.TextModelCallRequestDTO;
import com.pip.studio.module.external.ai.model.dto.TextModelCallResultDTO;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.SystemMessage;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.UserMessage;
import io.agentscope.core.model.AnthropicChatModel;
import io.agentscope.core.model.ChatModelBase;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.ExecutionConfig;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.OpenAIChatModel;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 文本模型 AgentScope 外部客户端，负责 SDK 调用、协议兼容和异常转换。
 */
@Component
public class TextModelClient {

    /**
     * 模型调用最小超时时间，单位秒。
     */
    private static final int MIN_TIMEOUT_SECONDS = 1;
    /**
     * AgentScope 阻塞等待额外宽限时间，单位秒。
     */
    private static final long BLOCK_TIMEOUT_GRACE_SECONDS = 2L;
    /**
     * 外部模型单次请求最大尝试次数。
     */
    private static final int MODEL_MAX_ATTEMPTS = 1;
    /**
     * 对外展示的模型错误文案最大长度，避免第三方 HTML 或网关错误撑大响应。
     */
    private static final int MODEL_ERROR_MESSAGE_LIMIT = 1200;
    /**
     * AgentScope OpenAI 响应解析异常里的原始响应体标记。
     */
    private static final String RESPONSE_BODY_MARKER = "Response body:";
    /**
     * OpenAI 兼容流式响应行前缀。
     */
    private static final String SSE_DATA_PREFIX = "data:";

    /**
     * 发起非流式文本模型调用。
     *
     * @param request 调用请求
     * @return 调用结果
     */
    public TextModelCallResultDTO invokeText(TextModelCallRequestDTO request) {
        return callModel(request == null ? emptyRequest(false) : request.withStream(false), null);
    }

    /**
     * 发起流式文本模型调用，并把新增文本片段回调给调用方。
     *
     * @param request       调用请求
     * @param chunkConsumer 文本片段接收器
     * @return 调用结果
     */
    public TextModelCallResultDTO streamText(TextModelCallRequestDTO request, Consumer<String> chunkConsumer) {
        return callModel(request == null ? emptyRequest(true) : request.withStream(true), chunkConsumer);
    }

    private TextModelCallResultDTO callModel(TextModelCallRequestDTO request, Consumer<String> chunkConsumer) {
        String protocol = "anthropic".equals(request.protocol()) ? "anthropic" : "openai";
        int timeoutSeconds = safeTimeoutSeconds(request.timeoutSeconds());
        try {
            GenerateOptions options = buildGenerateOptions(request, protocol, timeoutSeconds);
            ChatModelBase model = createChatModel(request, protocol, options);
            List<Msg> messages = List.of(
                    new SystemMessage(JsonPayloads.valueOrEmpty(request.systemPrompt())),
                    new UserMessage(JsonPayloads.valueOrEmpty(request.userPrompt()))
            );
            if (request.stream()) {
                StringBuilder reply = new StringBuilder();
                model.stream(messages, List.of(), options)
                        .doOnNext(response -> appendStreamResponse(reply, response, chunkConsumer))
                        .blockLast(Duration.ofSeconds(timeoutSeconds + BLOCK_TIMEOUT_GRACE_SECONDS));
                return new TextModelCallResultDTO(protocol, reply.toString());
            }
            List<ChatResponse> responses = model.stream(messages, List.of(), options)
                    .collectList()
                    .block(Duration.ofSeconds(timeoutSeconds + BLOCK_TIMEOUT_GRACE_SECONDS));
            return new TextModelCallResultDTO(protocol, extractReply(responses));
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.TEXT_MODEL_REQUEST_FAILED, modelRequestFailedMessage(ex), ex);
        }
    }

    private TextModelCallRequestDTO emptyRequest(boolean stream) {
        return new TextModelCallRequestDTO("", "", "", "", "", "", 0.0, 0, MIN_TIMEOUT_SECONDS, stream);
    }

    private void appendStreamResponse(StringBuilder reply, ChatResponse response, Consumer<String> chunkConsumer) {
        String text = extractReply(List.of(response));
        if (text.isBlank()) {
            return;
        }
        String current = reply.toString();
        String delta = streamDelta(current, text);
        if (text.startsWith(current)) {
            reply.setLength(0);
            reply.append(text);
        } else {
            reply.append(delta);
        }
        if (chunkConsumer != null) {
            chunkConsumer.accept(delta);
        }
    }

    private GenerateOptions buildGenerateOptions(TextModelCallRequestDTO request, String protocol, int timeoutSeconds) {
        int maxTokens = Math.max(request.maxTokens(), 1);
        GenerateOptions.Builder builder = GenerateOptions.builder()
                .temperature(request.temperature())
                .stream(request.stream())
                .executionConfig(ExecutionConfig.builder()
                        .timeout(Duration.ofSeconds(timeoutSeconds))
                        .maxAttempts(MODEL_MAX_ATTEMPTS)
                        .build());
        if (isMimoModelOrEndpoint(request)) {
            builder.maxCompletionTokens(maxTokens)
                    .additionalHeader("api-key", JsonPayloads.text(request.apiKey()));
        } else {
            builder.maxTokens(maxTokens);
        }
        if ("openai".equals(protocol) && shouldDisableThinking(request)) {
            builder.additionalBodyParam("thinking", Map.of("type", "disabled"));
        }
        return builder.build();
    }

    private ChatModelBase createChatModel(TextModelCallRequestDTO request, String protocol, GenerateOptions options) {
        String apiKey = JsonPayloads.text(request.apiKey());
        String baseUrl = trimTrailingSlash(request.baseUrl());
        String modelName = JsonPayloads.text(request.model());
        if ("anthropic".equals(protocol)) {
            return AnthropicChatModel.builder()
                    .apiKey(apiKey)
                    .baseUrl(baseUrl)
                    .modelName(modelName)
                    .stream(request.stream())
                    .defaultOptions(options)
                    .build();
        }
        return OpenAIChatModel.builder()
                .apiKey(apiKey)
                .baseUrl(baseUrl)
                .modelName(modelName)
                .stream(request.stream())
                .generateOptions(options)
                .build();
    }

    private boolean shouldDisableThinking(TextModelCallRequestDTO request) {
        String baseUrl = JsonPayloads.text(request.baseUrl()).toLowerCase(Locale.ROOT);
        String model = normalizeTextModelName(request.model()).toLowerCase(Locale.ROOT);
        return baseUrl.contains("deepseek.com") || model.startsWith("deepseek-") || isMimoModelOrEndpoint(request);
    }

    private boolean isMimoModelOrEndpoint(TextModelCallRequestDTO request) {
        String baseUrl = JsonPayloads.text(request.baseUrl()).toLowerCase(Locale.ROOT);
        String model = normalizeTextModelName(request.model()).toLowerCase(Locale.ROOT);
        return baseUrl.contains("xiaomimimo.com") || model.startsWith("mimo-");
    }

    private String extractReply(List<ChatResponse> responses) {
        if (responses == null || responses.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (ChatResponse response : responses) {
            if (response == null || response.getContent() == null) {
                continue;
            }
            for (Object block : response.getContent()) {
                if (block instanceof TextBlock textBlock) {
                    builder.append(textBlock.getText());
                }
            }
        }
        return builder.toString();
    }

    /**
     * 将流响应统一折算为本次新增文本片段。
     *
     * @param currentReply 当前累计回复
     * @param nextText     本次模型返回文本
     * @return 本次新增片段
     */
    String streamDelta(String currentReply, String nextText) {
        String current = currentReply == null ? "" : currentReply;
        String next = nextText == null ? "" : nextText;
        if (next.startsWith(current)) {
            return next.substring(current.length());
        }
        return next;
    }

    private int safeTimeoutSeconds(int timeoutSeconds) {
        return Math.max(timeoutSeconds, MIN_TIMEOUT_SECONDS);
    }

    private String normalizeTextModelName(String value) {
        String text = JsonPayloads.text(value);
        if (text.isBlank()) {
            return "";
        }
        String normalized = text.replaceAll("\\s+", "-").toLowerCase(Locale.ROOT);
        normalized = normalized.replaceAll("^mimo-v(2(?:\\.5)?)-(pro|omni|flash)$", "mimo-v$1-$2");
        normalized = normalized.replaceAll("^mimo-v(2\\.5)-standard$", "mimo-v$1");
        return switch (normalized) {
            case "mimo-v2.5-pro" -> "mimo-v2.5-pro";
            case "mimo-v2.5" -> "mimo-v2.5";
            case "mimo-v2-pro" -> "mimo-v2-pro";
            case "mimo-v2-omni" -> "mimo-v2-omni";
            case "mimo-v2-flash" -> "mimo-v2-flash";
            default -> text;
        };
    }

    private String trimTrailingSlash(String value) {
        String result = JsonPayloads.text(value);
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private String rootMessage(Throwable throwable) {
        Throwable cursor = throwable;
        while (cursor.getCause() != null && cursor.getCause() != cursor) {
            cursor = cursor.getCause();
        }
        String message = JsonPayloads.text(cursor.getMessage());
        if (message.isBlank()) {
            message = JsonPayloads.text(throwable.getMessage());
        }
        return message.isBlank() ? throwable.getClass().getSimpleName() : message;
    }

    String modelRequestFailedMessage(Throwable throwable) {
        String responseBody = extractProviderResponseBody(throwable);
        if (!responseBody.isBlank()) {
            return responseBody;
        }
        String direct = sanitizeProviderMessage(JsonPayloads.text(throwable == null ? "" : throwable.getMessage()));
        String root = sanitizeProviderMessage(rootMessage(throwable));
        if (!direct.isBlank() && !Code.TEXT_MODEL_REQUEST_FAILED.getMessage().equals(direct)) {
            if (!root.isBlank() && !root.equals(direct)) {
                return direct + " | " + root;
            }
            return direct;
        }
        if (!root.isBlank()) {
            return root;
        }
        return Code.TEXT_MODEL_REQUEST_FAILED.getMessage();
    }

    private String extractProviderResponseBody(Throwable throwable) {
        Throwable cursor = throwable;
        while (cursor != null) {
            String body = extractProviderResponseBody(JsonPayloads.text(cursor.getMessage()));
            if (!body.isBlank()) {
                return body;
            }
            cursor = cursor.getCause();
        }
        return "";
    }

    private String extractProviderResponseBody(String message) {
        String text = JsonPayloads.text(message);
        if (text.isBlank()) {
            return "";
        }
        int markerIndex = text.indexOf(RESPONSE_BODY_MARKER);
        if (markerIndex < 0) {
            return "";
        }
        String body = text.substring(markerIndex + RESPONSE_BODY_MARKER.length()).trim();
        String normalized = normalizeProviderResponseBody(body);
        return normalized.isBlank() ? "" : sanitizeProviderMessage("响应：" + normalized);
    }

    private String normalizeProviderResponseBody(String body) {
        String text = JsonPayloads.text(body);
        if (text.isBlank()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (String line : text.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isBlank()) {
                continue;
            }
            if (trimmed.startsWith(SSE_DATA_PREFIX)) {
                trimmed = trimmed.substring(SSE_DATA_PREFIX.length()).trim();
            }
            if (trimmed.startsWith("[DONE]")) {
                continue;
            }
            if (!builder.isEmpty()) {
                builder.append('\n');
            }
            builder.append(trimmed);
        }
        return builder.isEmpty() ? text : builder.toString();
    }

    private String sanitizeProviderMessage(String message) {
        String text = JsonPayloads.text(message);
        if (text.isBlank()) {
            return "";
        }
        String masked = text
                .replaceAll("sk-[A-Za-z0-9_\\-]{8,}", "sk-***")
                .replaceAll("(?i)(api[_-]?key|authorization|token|secret)\\s*[:=]\\s*[^\\s,;]+", "$1=***");
        return masked.length() <= MODEL_ERROR_MESSAGE_LIMIT ? masked : masked.substring(0, MODEL_ERROR_MESSAGE_LIMIT);
    }
}
