package com.pip.studio.module.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Model 模块内部模型配置归一化和 JSON/text 协议工具。
 */
final class ModelProfilePayloads {

    static final String DEFAULT_OPENAI_BASE_URL = ModelProviderCatalogService.DEFAULT_OPENAI_BASE_URL;
    static final String DEFAULT_TEXT_MODEL = ModelProviderCatalogService.DEFAULT_TEXT_MODEL;
    static final String DEFAULT_IMAGE_MODEL = ModelProviderCatalogService.DEFAULT_IMAGE_MODEL;

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    private ModelProfilePayloads() {
    }

    static String normalizeProtocol(String value, String fallback) {
        return ModelProviderCatalogService.normalizeProtocol(value, fallback);
    }

    static String defaultBaseUrlForProtocol(String protocol) {
        return ModelProviderCatalogService.defaultBaseUrlForProtocol(protocol);
    }

    static String normalizeImageProvider(String value, String fallback) {
        return ModelProviderCatalogService.normalizeImageProvider(value, fallback);
    }

    static String resolveImageProvider(String value, String baseUrl, String model, String fallback) {
        return ModelProviderCatalogService.resolveImageProvider(value, baseUrl, model, fallback);
    }

    static String defaultImageBaseUrlForProvider(String provider) {
        return ModelProviderCatalogService.defaultImageBaseUrlForProvider(provider);
    }

    static String defaultImageModelForProvider(String provider) {
        return ModelProviderCatalogService.defaultImageModelForProvider(provider);
    }

    static String normalizeTextModelName(String value) {
        String text = text(value);
        if (text.isBlank()) {
            return "";
        }
        String normalized = text.replaceAll("\\s+", "-").toLowerCase();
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

    static String toJsonString(JsonNode value) {
        return value == null || value.isNull() ? "{}" : value.toString();
    }

    static ObjectNode objectNode() {
        return JSON_MAPPER.createObjectNode();
    }

    static ArrayNode arrayNode() {
        return JSON_MAPPER.createArrayNode();
    }

    static ObjectNode objectValue(JsonNode value) {
        if (value != null && value.isObject()) {
            return (ObjectNode) value;
        }
        return objectNode();
    }

    static ObjectNode objectValue(String value) {
        String text = text(value);
        if (text.isBlank()) {
            return objectNode();
        }
        try {
            JsonNode node = JSON_MAPPER.readTree(text);
            return objectValue(node);
        } catch (Exception ignored) {
            return objectNode();
        }
    }

    static ArrayNode arrayValue(JsonNode value) {
        if (value != null && value.isArray()) {
            return (ArrayNode) value;
        }
        return arrayNode();
    }

    static String text(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof JsonNode node) {
            if (node.isNull() || node.isMissingNode()) {
                return "";
            }
            if (node.isValueNode()) {
                return node.asText("").trim();
            }
            return node.toString().trim();
        }
        return String.valueOf(value).trim();
    }

    static String blankDefault(Object value, String defaultValue) {
        String text = text(value);
        return text.isBlank() ? defaultValue : text;
    }

    static String valueOrEmpty(Object value) {
        if (value instanceof JsonNode node) {
            if (node.isNull() || node.isMissingNode()) {
                return "";
            }
            return node.isValueNode() ? node.asText("") : node.toString();
        }
        return value == null ? "" : String.valueOf(value);
    }

}
