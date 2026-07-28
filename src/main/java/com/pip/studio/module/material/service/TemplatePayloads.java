package com.pip.studio.module.material.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;

import java.util.Iterator;
import java.util.Map;

/**
 * Template 模块内部文本和 payload 字段清洗工具。
 */
final class TemplatePayloads {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private TemplatePayloads() {
    }

    static ObjectMapper mapper() {
        return OBJECT_MAPPER;
    }

    static JsonNode node(Object value) {
        if (value == null) {
            return NullNode.getInstance();
        }
        if (value instanceof TemplatePayloadObject || value instanceof TemplatePayloadArray) {
            return (JsonNode) value;
        }
        if (value instanceof JsonNode node) {
            if (node.isObject()) {
                return object(node);
            }
            if (node.isArray()) {
                return array(node);
            }
            return node;
        }
        JsonNode converted = OBJECT_MAPPER.valueToTree(value);
        if (converted != null && converted.isObject()) {
            return object(converted);
        }
        if (converted != null && converted.isArray()) {
            return array(converted);
        }
        return converted == null ? NullNode.getInstance() : converted;
    }

    static TemplatePayloadObject object(Object value) {
        if (value instanceof TemplatePayloadObject object) {
            return object;
        }
        JsonNode node = nodeRaw(value);
        TemplatePayloadObject result = new TemplatePayloadObject();
        if (node != null && node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                result.set(entry.getKey(), node(entry.getValue()));
            }
        }
        return result;
    }

    static TemplatePayloadArray array(Object value) {
        if (value instanceof TemplatePayloadArray array) {
            return array;
        }
        TemplatePayloadArray result = new TemplatePayloadArray();
        if (value instanceof Iterable<?> iterable && !(value instanceof JsonNode)) {
            for (Object item : iterable) {
                result.add(item);
            }
            return result;
        }
        JsonNode node = nodeRaw(value);
        if (node != null && node.isArray()) {
            for (JsonNode item : node) {
                result.add(item);
            }
        }
        return result;
    }

    static String prettyJson(Object value) {
        try {
            return OBJECT_MAPPER.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(value == null ? OBJECT_MAPPER.createObjectNode() : value);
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

    static String toJsonString(Object value) {
        try {
            return OBJECT_MAPPER.writeValueAsString(value == null ? OBJECT_MAPPER.createObjectNode() : value);
        } catch (Exception ignored) {
            return "{}";
        }
    }

    private static JsonNode nodeRaw(Object value) {
        if (value == null) {
            return NullNode.getInstance();
        }
        if (value instanceof JsonNode node) {
            return node;
        }
        return OBJECT_MAPPER.valueToTree(value);
    }
}
