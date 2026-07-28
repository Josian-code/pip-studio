package com.pip.studio.module.material.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * Media 模块内部媒体 payload 的 JSON/text 协议工具。
 */
final class MediaPayloads {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private MediaPayloads() {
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
        if (value instanceof JsonNode node) {
            if (node.isMissingNode() || node.isNull()) {
                return "";
            }
            return node.isValueNode() ? node.asText() : node.toString();
        }
        return value == null ? "" : String.valueOf(value).trim();
    }

    static String blankDefault(Object value, String defaultValue) {
        String text = text(value);
        return text.isBlank() ? defaultValue : text;
    }

    static String valueOrEmpty(Object value) {
        if (value instanceof JsonNode node) {
            if (node.isMissingNode() || node.isNull()) {
                return "";
            }
            return node.isValueNode() ? node.asText() : node.toString();
        }
        return value == null ? "" : String.valueOf(value);
    }
}
