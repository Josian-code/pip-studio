package com.pip.studio.module.material.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 模板 payload 对象封装。
 */
final class TemplatePayloadObject extends ObjectNode {

    TemplatePayloadObject() {
        super(JsonNodeFactory.instance);
    }

    TemplatePayloadObject(Object value) {
        this();
        setAll(TemplatePayloads.object(value));
    }

    static TemplatePayloadObject parse(String value) {
        try {
            JsonNode node = TemplatePayloads.mapper().readTree(TemplatePayloads.blankDefault(value, "{}"));
            if (node == null || !node.isObject()) {
                throw new BusinessException(Code.TEMPLATE_PARAM_INVALID);
            }
            return TemplatePayloads.object(node);
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.TEMPLATE_PARAM_INVALID, ex);
        }
    }

    static String toJSONString(Object value) {
        return TemplatePayloads.toJsonString(value);
    }

    TemplatePayloadObject put(String fieldName, Object value) {
        set(fieldName, TemplatePayloads.node(value));
        return this;
    }

    public TemplatePayloadObject put(String fieldName, JsonNode value) {
        return put(fieldName, (Object) value);
    }

    @Override
    public TemplatePayloadObject put(String fieldName, String value) {
        return put(fieldName, (Object) value);
    }

    @Override
    public TemplatePayloadObject put(String fieldName, int value) {
        return put(fieldName, (Object) value);
    }

    @Override
    public TemplatePayloadObject put(String fieldName, Integer value) {
        return put(fieldName, (Object) value);
    }

    @Override
    public TemplatePayloadObject put(String fieldName, long value) {
        return put(fieldName, (Object) value);
    }

    @Override
    public TemplatePayloadObject put(String fieldName, Long value) {
        return put(fieldName, (Object) value);
    }

    @Override
    public TemplatePayloadObject put(String fieldName, boolean value) {
        return put(fieldName, (Object) value);
    }

    @Override
    public TemplatePayloadObject put(String fieldName, Boolean value) {
        return put(fieldName, (Object) value);
    }

    JsonNode putIfAbsent(String fieldName, Object value) {
        JsonNode existing = get(fieldName);
        if (existing != null && !existing.isNull()) {
            return existing;
        }
        JsonNode next = TemplatePayloads.node(value);
        set(fieldName, next);
        return next;
    }

    TemplatePayloadArray array(String fieldName) {
        return TemplatePayloads.array(get(fieldName));
    }

    TemplatePayloadObject object(String fieldName) {
        return TemplatePayloads.object(get(fieldName));
    }

    String string(String fieldName) {
        return TemplatePayloads.text(get(fieldName));
    }

    Integer integer(String fieldName) {
        try {
            String text = string(fieldName);
            return text.isBlank() ? null : Integer.parseInt(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    Long longValue(String fieldName) {
        try {
            String text = string(fieldName);
            return text.isBlank() ? null : Long.parseLong(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    Boolean booleanObject(String fieldName) {
        JsonNode value = get(fieldName);
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        String text = TemplatePayloads.text(value).toLowerCase(Locale.ROOT);
        if (text.isBlank()) {
            return null;
        }
        return "1".equals(text) || "true".equals(text) || "yes".equals(text) || "on".equals(text);
    }

    boolean booleanValue(String fieldName) {
        return Boolean.TRUE.equals(booleanObject(fieldName));
    }

    int intValue(String fieldName) {
        Integer value = integer(fieldName);
        return value == null ? 0 : value;
    }

    boolean containsKey(String fieldName) {
        return has(fieldName);
    }

    Object getOrDefault(String fieldName, Object defaultValue) {
        JsonNode value = get(fieldName);
        return value == null || value.isNull() ? defaultValue : value;
    }

    Set<String> keySet() {
        Set<String> result = new LinkedHashSet<>();
        fieldNames().forEachRemaining(result::add);
        return result;
    }

    String toJsonString() {
        return TemplatePayloads.toJsonString(this);
    }
}
