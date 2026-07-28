package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Publish 模块内部发布 payload 的 JSON/text 协议工具。
 */
final class PublishPayloads {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private PublishPayloads() {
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

    static JsonNode parseJsonNode(String value) {
        try {
            JsonNode parsed = OBJECT_MAPPER.readTree(blankDefault(value, "{}"));
            return parsed == null || parsed.isNull() ? OBJECT_MAPPER.createObjectNode() : parsed;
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

    static String toJsonString(Object value) {
        try {
            return OBJECT_MAPPER.writeValueAsString(value == null ? objectNode() : value);
        } catch (Exception ignored) {
            return "{}";
        }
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
