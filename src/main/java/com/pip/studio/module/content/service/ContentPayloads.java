package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * Content 模块内部内容 payload 的 JSON/text 协议工具。
 */
final class ContentPayloads {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private ContentPayloads() {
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

    static String toJsonString(Object value) {
        try {
            return OBJECT_MAPPER.writeValueAsString(value == null ? OBJECT_MAPPER.createObjectNode() : value);
        } catch (Exception ignored) {
            return "{}";
        }
    }

    static String text(Object value) {
        return valueOrEmpty(value).trim();
    }

    static String blankDefault(Object value, String defaultValue) {
        String text = text(value);
        return text.isBlank() ? defaultValue : text;
    }

    static String valueOrEmpty(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof JsonNode node) {
            if (node.isNull() || node.isMissingNode()) {
                return "";
            }
            return node.isValueNode() ? node.asText("") : node.toString();
        }
        return String.valueOf(value);
    }
}
