package com.pip.studio.common.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;

/**
 * JSON/text payload 解析工具。
 */
public final class JsonPayloads {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private JsonPayloads() {
    }

    public static List<String> parseTextArray(String value) {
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

    public static JsonNode parseJson(String value) {
        try {
            return OBJECT_MAPPER.readTree(blankDefault(value, "{}"));
        } catch (Exception ignored) {
            return null;
        }
    }

    public static ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    /**
     * 创建 JSON 数组节点。
     *
     * @return 空数组节点
     */
    public static ArrayNode arrayNode() {
        return OBJECT_MAPPER.createArrayNode();
    }

    public static String toJsonString(JsonNode value) {
        return value == null ? "{}" : value.toString();
    }

    public static JsonNode toJsonNode(Object value) {
        if (value == null) {
            return objectNode();
        }
        try {
            return OBJECT_MAPPER.valueToTree(value);
        } catch (Exception ignored) {
            return objectNode();
        }
    }

    public static String toJsonString(Object value) {
        if (value == null) {
            return "{}";
        }
        if (value instanceof JsonNode node) {
            return toJsonString(node);
        }
        return toJsonString(toJsonNode(value));
    }

    public static String toTextArrayJson(List<String> values) {
        ArrayNode result = OBJECT_MAPPER.createArrayNode();
        if (values != null) {
            for (String value : values) {
                String text = text(value);
                if (!text.isBlank()) {
                    result.add(text);
                }
            }
        }
        return result.toString();
    }

    public static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    public static String blankDefault(Object value, String defaultValue) {
        String text = text(value);
        return text.isBlank() ? defaultValue : text;
    }

    public static String valueOrEmpty(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    public static String nodeText(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return "";
        }
        if (node.isValueNode()) {
            return node.asText().trim();
        }
        return node.toString().trim();
    }

    public static String textField(JsonNode node, String field) {
        return nodeText(node == null ? null : node.get(field));
    }

    public static int intField(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || value.isMissingNode() || value.isNull()) {
            return 0;
        }
        if (value.isNumber()) {
            return value.asInt();
        }
        try {
            return Integer.parseInt(nodeText(value));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
