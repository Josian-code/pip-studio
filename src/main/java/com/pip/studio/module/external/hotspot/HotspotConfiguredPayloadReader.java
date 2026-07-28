package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 配置化热点渠道 payload 读取策略。
 */
final class HotspotConfiguredPayloadReader {

    private HotspotConfiguredPayloadReader() {
    }

    /**
     * 按别名读取第一个对象字段。
     *
     * @param node   配置节点
     * @param fields 字段别名
     * @return 对象字段，不存在时返回 null
     */
    public static JsonNode firstObjectField(JsonNode node, String... fields) {
        JsonNode value = firstExistingField(node, fields);
        return value == null || !value.isObject() ? null : value;
    }

    /**
     * 按别名读取第一个存在字段。
     *
     * @param node   配置节点
     * @param fields 字段别名
     * @return 字段节点，不存在时返回 null
     */
    public static JsonNode firstExistingField(JsonNode node, String... fields) {
        if (node == null || fields == null) {
            return null;
        }
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    /**
     * 按别名读取对象字段，并转成字符串 Map。
     *
     * @param node   配置节点
     * @param fields 字段别名
     * @return 字符串 Map
     */
    public static Map<String, String> stringMapField(JsonNode node, String... fields) {
        return stringMap(firstObjectField(node, fields));
    }

    /**
     * 对象节点转字符串 Map，空 key 和空 value 会被丢弃。
     *
     * @param objectNode 对象节点
     * @return 字符串 Map
     */
    private static Map<String, String> stringMap(JsonNode objectNode) {
        if (objectNode == null || !objectNode.isObject()) {
            return Map.of();
        }
        LinkedHashMap<String, String> result = new LinkedHashMap<>();
        objectNode.fields().forEachRemaining(entry -> {
            String name = JsonPayloads.valueOrEmpty(entry.getKey()).strip();
            String value = JsonPayloads.nodeText(entry.getValue()).strip();
            if (!name.isBlank() && !value.isBlank()) {
                result.put(name, value);
            }
        });
        return result;
    }

    /**
     * 按别名读取对象字段，渲染时间占位符后转成字符串 Map。
     *
     * @param node      配置节点
     * @param nowMillis 当前毫秒时间戳
     * @param fields    字段别名
     * @return 字符串 Map
     */
    public static Map<String, String> renderedStringMapField(JsonNode node, long nowMillis, String... fields) {
        return renderedStringMapField(node, nowMillis, null, fields);
    }

    /**
     * 按别名读取对象字段，渲染时间和运行时占位符后转成字符串 Map。
     *
     * @param node      配置节点
     * @param nowMillis 当前毫秒时间戳
     * @param context   运行时上下文
     * @param fields    字段别名
     * @return 字符串 Map
     */
    public static Map<String, String> renderedStringMapField(
            JsonNode node,
            long nowMillis,
            HotspotEndpointUrlRenderer.HotspotRuntimeContext context,
            String... fields
    ) {
        return renderedStringMap(firstObjectField(node, fields), nowMillis, context);
    }

    /**
     * 对象节点渲染时间占位符后转字符串 Map，空 key 和空 value 会被丢弃。
     *
     * @param objectNode 对象节点
     * @param nowMillis  当前毫秒时间戳
     * @return 字符串 Map
     */
    private static Map<String, String> renderedStringMap(
            JsonNode objectNode,
            long nowMillis,
            HotspotEndpointUrlRenderer.HotspotRuntimeContext context
    ) {
        if (objectNode == null || !objectNode.isObject()) {
            return Map.of();
        }
        LinkedHashMap<String, String> result = new LinkedHashMap<>();
        objectNode.fields().forEachRemaining(entry -> {
            String name = JsonPayloads.valueOrEmpty(entry.getKey()).strip();
            String value = HotspotEndpointUrlRenderer.renderRuntimeText(JsonPayloads.nodeText(entry.getValue()), nowMillis, context).strip();
            if (!name.isBlank() && !value.isBlank()) {
                result.put(name, value);
            }
        });
        return result;
    }
}
