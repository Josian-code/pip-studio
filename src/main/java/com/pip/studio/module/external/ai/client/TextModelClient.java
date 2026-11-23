package com.pip.studio.module.external.ai.client;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.ai.model.dto.TextModelCallRequestDTO;
import com.pip.studio.module.external.ai.model.dto.TextModelCallEvidenceDTO;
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
import io.agentscope.core.model.transport.HttpTransportFactory;
import lombok.extern.slf4j.Slf4j;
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
@Slf4j
public class TextModelClient {
    private final TextModelWebSearchTransport webSearch = new TextModelWebSearchTransport();

    @jakarta.annotation.PreDestroy
    void close() { webSearch.close(); }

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
        return invokeText(request, null);
    }

    /**
     * 发起非流式调用，结束时向仅用于观测的接收器交付一次证据，失败也会交付。
     *
     * @param request 调用请求
     * @param evidenceObserver 无秘密证据接收器；不能用作预算提交或可靠账本，接收失败不重试模型
     * @return 文本及证据；模型异常仍按既有业务错误抛出
     */
    public TextModelCallResultDTO invokeText(TextModelCallRequestDTO request, Consumer<TextModelCallEvidenceDTO> evidenceObserver) {
        return callModel(request == null ? emptyRequest(false) : request.withStream(false), null, evidenceObserver);
    }

    /**
     * 发起流式文本模型调用，并把新增文本片段回调给调用方。
     *
     * @param request       调用请求
     * @param chunkConsumer 文本片段接收器
     * @return 调用结果
     */
    public TextModelCallResultDTO streamText(TextModelCallRequestDTO request, Consumer<String> chunkConsumer) {
        return streamText(request, chunkConsumer, null);
    }

    /**
     * 发起流式调用，保留原有文本回调；正常返回、超时及消费中断均交付一次终态观测。
     *
     * @param request 调用请求
     * @param chunkConsumer 文本接收器
     * @param evidenceObserver 仅用于观测的无秘密证据接收器，不承担可靠结算
     * @return 累计文本及证据；不向前台流协议增加事件
     */
    public TextModelCallResultDTO streamText(TextModelCallRequestDTO request, Consumer<String> chunkConsumer,
                                              Consumer<TextModelCallEvidenceDTO> evidenceObserver) {
        return callModel(request == null ? emptyRequest(true) : request.withStream(true), chunkConsumer, evidenceObserver);
    }

    private TextModelCallResultDTO callModel(TextModelCallRequestDTO request, Consumer<String> chunkConsumer,
                                             Consumer<TextModelCallEvidenceDTO> evidenceObserver) {
        if (request.webSearch()) {
            var searched = webSearch.call(request, evidenceObserver);
            if (searched != null) return searched;
            var fallback = callModel(request.withoutWebSearch("当前模型不支持联网工具，本次未进行联网搜索。仅使用已有资料，不猜测原文或新增具体事实，资料缺口须在规划中明确保留。"),
                    chunkConsumer, evidenceObserver);
            return new TextModelCallResultDTO(fallback.protocol(), fallback.reply(), fallback.evidence(),
                    new com.pip.studio.module.external.ai.model.dto.TextModelWebSearchDTO(false, List.of()));
        }
        String protocol = "anthropic".equals(request.protocol()) ? "anthropic" : "openai";
        int timeoutSeconds = safeTimeoutSeconds(request.timeoutSeconds());
        TextModelEvidenceCollector collector = new TextModelEvidenceCollector(protocol, request.apiKey());
        ModelCallObservationStatusEnum callStatus = ModelCallObservationStatusEnum.NOT_STARTED;
        try {
            GenerateOptions options = buildGenerateOptions(request, protocol, timeoutSeconds);
            ChatModelBase model = createChatModel(request, protocol, options, collector);
            List<Msg> messages = List.of(
                    new SystemMessage(JsonPayloads.valueOrEmpty(request.systemPrompt())),
                    new UserMessage(JsonPayloads.valueOrEmpty(request.userPrompt()))
            );
            callStatus = ModelCallObservationStatusEnum.INTERRUPTED;
            if (request.stream()) {
                StringBuilder reply = new StringBuilder();
                model.stream(messages, List.of(), options)
                        .doOnNext(response -> appendStreamResponse(reply, response, chunkConsumer))
                        .blockLast(Duration.ofSeconds(timeoutSeconds + BLOCK_TIMEOUT_GRACE_SECONDS));
                callStatus = ModelCallObservationStatusEnum.RETURNED;
                return new TextModelCallResultDTO(protocol, reply.toString(), collector.finish(callStatus));
            }
            List<ChatResponse> responses = model.stream(messages, List.of(), options)
                    .collectList()
                    .block(Duration.ofSeconds(timeoutSeconds + BLOCK_TIMEOUT_GRACE_SECONDS));
            callStatus = ModelCallObservationStatusEnum.RETURNED;
            return new TextModelCallResultDTO(protocol, extractReply(responses), collector.finish(callStatus));
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.TEXT_MODEL_REQUEST_FAILED, modelRequestFailedMessage(ex), ex);
        } finally {
            TextModelCallEvidenceDTO evidence = collector.finish(callStatus);
            if (evidenceObserver != null) {
                try {
                    evidenceObserver.accept(evidence);
                } catch (RuntimeException ignored) {
                    log.warn("Text model evidence observer failed; model request will not be retried");
                }
            }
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

    private ChatModelBase createChatModel(TextModelCallRequestDTO request, String protocol, GenerateOptions options,
                                          TextModelEvidenceCollector collector) {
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
                .httpTransport(new TextModelEvidenceTransport(HttpTransportFactory.getDefault(), collector))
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
