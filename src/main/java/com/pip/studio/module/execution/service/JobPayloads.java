package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Job 模块内部任务 payload 协议工具，只服务任务 input/output 和事实写回边界。
 */
final class JobPayloads {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private JobPayloads() {
    }

    static ObjectNode parseObject(String value) {
        JsonNode parsed = parseJsonNode(value);
        return parsed != null && parsed.isObject() ? parsed.deepCopy() : OBJECT_MAPPER.createObjectNode();
    }

    static List<String> parseTextArray(String value) {
        List<String> result = new ArrayList<>();
        try {
            JsonNode root = OBJECT_MAPPER.readTree(blankDefault(value, "[]"));
            if (root == null || !root.isArray()) {
                return result;
            }
            for (JsonNode item : root) {
                String text = item.isValueNode() ? item.asText() : item.toString();
                if (!text.isBlank()) {
                    result.add(text);
                }
            }
        } catch (Exception ignored) {
            return result;
        }
        return result;
    }

    static ArrayNode textArrayNode(String value) {
        ArrayNode result = OBJECT_MAPPER.createArrayNode();
        for (String text : parseTextArray(value)) {
            result.add(text);
        }
        return result;
    }

    static String toJsonString(Object value) {
        try {
            return OBJECT_MAPPER.writeValueAsString(value == null ? OBJECT_MAPPER.createObjectNode() : value);
        } catch (Exception ignored) {
            return "{}";
        }
    }

    static String toJsonString(JsonNode value) {
        return value == null || value.isMissingNode() || value.isNull() ? "{}" : value.toString();
    }

    static JsonNode parseJsonNode(String value) {
        try {
            JsonNode parsed = OBJECT_MAPPER.readTree(blankDefault(value, "{}"));
            return parsed == null || parsed.isNull() ? OBJECT_MAPPER.createObjectNode() : parsed;
        } catch (Exception ignored) {
            return OBJECT_MAPPER.createObjectNode();
        }
    }

    static JsonNode toJsonNode(Object value) {
        try {
            if (value instanceof JsonNode node) {
                return node;
            }
            return OBJECT_MAPPER.valueToTree(value == null ? OBJECT_MAPPER.createObjectNode() : value);
        } catch (Exception ignored) {
            return OBJECT_MAPPER.createObjectNode();
        }
    }

    static ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    static ArrayNode arrayNode() {
        return OBJECT_MAPPER.createArrayNode();
    }

    static JsonNode emptyObjectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    static String blankDefault(Object value, String defaultValue) {
        String text = text(value);
        return text.isBlank() ? defaultValue : text;
    }

    static String valueOrEmpty(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
