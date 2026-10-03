package com.pip.studio.module.external.ai.client;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.common.enums.ModelUsageEvidenceStatusEnum;
import com.pip.studio.common.enums.ModelUsageMetricEnum;
import com.pip.studio.module.external.ai.model.dto.TextModelCallEvidenceDTO;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 请求局部的 OpenAI 兼容响应证据采集器。SDK 会补零并生成 ID，因此在其反序列化前读取白名单字段；
 * 不保留原始响应、正文、错误文字或请求，不负责协议执行、价格换算和用量落账。
 */
final class TextModelEvidenceCollector {
    /** 严格拒绝重复键和尾随内容；使用项目既有 Jackson 基线。 */
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();
    /** 证据旁路单个响应体/事件读取上限，单位字符；超限不阻止原客户端消费。 */
    private static final int MAX_EVIDENCE_CHARACTERS = 2_000_000;
    /** 元数据只允许有界标识字符，不能存入多行正文或任意 JSON。 */
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.:/-]{0,254}");
    /** 完整非流式 OpenAI Chat Completions 响应的协议对象名。 */
    private static final String COMPLETION_OBJECT = "chat.completion";
    /** OpenAI 兼容响应体计数的提取语义版本。 */
    private static final String OPENAI_FORMAT = "openai-chat-response-v1";
    /** 尚无可追溯提取链路的协议格式。 */
    private static final String UNAVAILABLE_FORMAT = "unavailable-v1";
    /** 部分 transport 会透传结束标记，不能将其作为损坏 JSON。 */
    private static final String STREAM_DONE = "[DONE]";
    /** OpenAI 兼容协议名称。 */
    private static final String OPENAI_PROTOCOL = "openai";

    private final boolean supported;
    private final String requestCredential;
    private final EnumMap<ModelUsageMetricEnum, Long> units = new EnumMap<>(ModelUsageMetricEnum.class);
    private String responseId;
    private String responseModel;
    private String finishReason;
    private boolean usageSeen;
    private boolean invalid;
    private boolean conflicting;
    private boolean sealed;
    private boolean completeResponseObserved;

    TextModelEvidenceCollector(String protocol, String requestCredential) {
        supported = OPENAI_PROTOCOL.equals(protocol);
        this.requestCredential = requestCredential == null ? "" : requestCredential.trim();
    }

    // 同步保护超时取消与迟到响应的竞争；终态快照发布后不再修改证据。
    synchronized void observe(String body) {
        observe(body, false);
    }

    synchronized void observeCompleteResponse(String body) {
        observe(body, true);
    }

    private void observe(String body, boolean nonStreaming) {
        if (!supported || sealed || body == null || body.isBlank() || STREAM_DONE.equals(body.trim())) {
            return;
        }
        if (body.length() > MAX_EVIDENCE_CHARACTERS) {
            invalid = true;
            return;
        }
        try {
            JsonNode root = JSON.readTree(body);
            if (root == null || !root.isObject()) {
                invalid = true;
                return;
            }
            responseId = consistentIdentifier(responseId, root.get("id"));
            responseModel = consistentIdentifier(responseModel, root.get("model"));
            JsonNode choices = root.get("choices");
            if (choices != null && !choices.isNull()) {
                if (!choices.isArray()) {
                    invalid = true;
                } else if (choices.size() > 1) {
                    conflicting = true;
                } else if (!choices.isEmpty()) {
                    JsonNode choice = choices.get(0);
                    if (!choice.isObject()) {
                        invalid = true;
                    } else {
                        finishReason = consistentIdentifier(finishReason, choice.get("finish_reason"));
                    }
                }
            }
            JsonNode usage = root.get("usage");
            if (usage == null || usage.isNull()) {
                return;
            }
            usageSeen = true;
            if (!usage.isObject()) {
                invalid = true;
                return;
            }
            observeCount(usage, "prompt_tokens", ModelUsageMetricEnum.INPUT);
            observeCount(usage, "completion_tokens", ModelUsageMetricEnum.OUTPUT);
            observeCount(usage, "total_tokens", ModelUsageMetricEnum.TOTAL);
            JsonNode prompt = details(usage, "prompt_tokens_details");
            observeCount(prompt, "cached_tokens", ModelUsageMetricEnum.CACHED_INPUT);
            observeCount(prompt, "audio_tokens", ModelUsageMetricEnum.AUDIO_INPUT);
            JsonNode completion = details(usage, "completion_tokens_details");
            observeCount(completion, "reasoning_tokens", ModelUsageMetricEnum.REASONING_OUTPUT);
            observeCount(completion, "audio_tokens", ModelUsageMetricEnum.AUDIO_OUTPUT);
            observeCount(completion, "accepted_prediction_tokens", ModelUsageMetricEnum.ACCEPTED_PREDICTION);
            observeCount(completion, "rejected_prediction_tokens", ModelUsageMetricEnum.REJECTED_PREDICTION);
            validateCounts();
            if (nonStreaming && COMPLETION_OBJECT.equals(root.path("object").asText())
                    && choices != null && choices.isArray() && choices.size() == 1
                    && choices.get(0).path("message").isObject() && finishReason != null
                    && responseId != null && responseModel != null
                    && units.containsKey(ModelUsageMetricEnum.INPUT) && units.containsKey(ModelUsageMetricEnum.OUTPUT)
                    && units.containsKey(ModelUsageMetricEnum.TOTAL) && !invalid && !conflicting) {
                completeResponseObserved = true;
            }
        } catch (Exception ignored) {
            // 证据旁路失败不能改变原文本协议；错误内容不记录到日志。
            invalid = true;
        }
    }

    synchronized TextModelCallEvidenceDTO finish(ModelCallObservationStatusEnum callStatus) {
        sealed = true;
        ModelUsageEvidenceStatusEnum status;
        if (!supported) {
            status = ModelUsageEvidenceStatusEnum.UNAVAILABLE;
        } else if (conflicting) {
            status = ModelUsageEvidenceStatusEnum.CONFLICTING;
        } else if (invalid) {
            status = ModelUsageEvidenceStatusEnum.INVALID;
        } else if (!usageSeen) {
            status = ModelUsageEvidenceStatusEnum.MISSING;
        } else if (units.containsKey(ModelUsageMetricEnum.INPUT) && units.containsKey(ModelUsageMetricEnum.OUTPUT)) {
            status = ModelUsageEvidenceStatusEnum.REPORTED;
        } else {
            status = ModelUsageEvidenceStatusEnum.PARTIAL;
        }
        return new TextModelCallEvidenceDTO(supported ? OPENAI_FORMAT : UNAVAILABLE_FORMAT, callStatus, status,
                responseId, responseModel, finishReason, finishReason != null, completeResponseObserved, Map.copyOf(units));
    }

    private JsonNode details(JsonNode usage, String field) {
        JsonNode value = usage.get(field);
        if (value != null && !value.isNull() && !value.isObject()) {
            invalid = true;
        }
        return value != null && value.isObject() ? value : null;
    }

    private void observeCount(JsonNode parent, String field, ModelUsageMetricEnum metric) {
        JsonNode value = parent == null ? null : parent.get(field);
        if (value == null || value.isNull()) {
            return;
        }
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < 0) {
            invalid = true;
            return;
        }
        Long previous = units.putIfAbsent(metric, value.longValue());
        if (previous != null && previous.longValue() != value.longValue()) {
            // 不累加重复事件，也不把未知的增量/累计语义自行解释成计费规则。
            conflicting = true;
        }
    }

    private String consistentIdentifier(String previous, JsonNode node) {
        if (node == null || node.isNull() || (node.isTextual() && node.textValue().isEmpty())) {
            return previous;
        }
        if (!node.isTextual() || !IDENTIFIER.matcher(node.textValue()).matches()
                || node.textValue().startsWith("sk-")
                || (!requestCredential.isEmpty() && node.textValue().contains(requestCredential))) {
            invalid = true;
            return previous;
        }
        String value = node.textValue();
        if (previous != null && !Objects.equals(previous, value)) {
            conflicting = true;
        }
        return previous == null ? value : previous;
    }

    private void validateCounts() {
        Long input = units.get(ModelUsageMetricEnum.INPUT);
        Long output = units.get(ModelUsageMetricEnum.OUTPUT);
        Long total = units.get(ModelUsageMetricEnum.TOTAL);
        if (input != null && output != null && total != null) {
            try {
                invalid |= Math.addExact(input, output) != total;
            } catch (ArithmeticException ignored) {
                invalid = true;
            }
        }
        validateSubset(ModelUsageMetricEnum.CACHED_INPUT, input);
        validateSubset(ModelUsageMetricEnum.AUDIO_INPUT, input);
        validateSubset(ModelUsageMetricEnum.REASONING_OUTPUT, output);
        validateSubset(ModelUsageMetricEnum.AUDIO_OUTPUT, output);
        validateSubset(ModelUsageMetricEnum.ACCEPTED_PREDICTION, output);
        validateSubset(ModelUsageMetricEnum.REJECTED_PREDICTION, output);
    }

    private void validateSubset(ModelUsageMetricEnum metric, Long parent) {
        Long child = units.get(metric);
        invalid |= child != null && parent != null && child > parent;
    }
}
