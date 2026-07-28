package com.pip.studio.module.operation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * Operation 模块内部聚合 payload 的 JSON/text 协议工具。
 */
final class OperationPayloads {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private OperationPayloads() {
    }

    static JsonNode parseJsonNode(String value) {
        try {
            JsonNode parsed = OBJECT_MAPPER.readTree(blankDefault(value, "{}"));
            return parsed == null || parsed.isNull() ? OBJECT_MAPPER.createObjectNode() : parsed;
        } catch (Exception ignored) {
            return OBJECT_MAPPER.createObjectNode();
        }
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
