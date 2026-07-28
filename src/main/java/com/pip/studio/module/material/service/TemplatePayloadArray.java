package com.pip.studio.module.material.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * 模板 payload 数组封装。
 */
final class TemplatePayloadArray extends ArrayNode {

    TemplatePayloadArray() {
        super(JsonNodeFactory.instance);
    }

    TemplatePayloadArray(Iterable<?> values) {
        this();
        addValues(values);
    }

    static TemplatePayloadArray of(Object... values) {
        TemplatePayloadArray result = new TemplatePayloadArray();
        if (values != null) {
            for (Object value : values) {
                result.add(value);
            }
        }
        return result;
    }

    static TemplatePayloadArray parse(String value) {
        try {
            JsonNode node = TemplatePayloads.mapper().readTree(TemplatePayloads.blankDefault(value, "[]"));
            if (node == null || !node.isArray()) {
                throw new BusinessException(Code.TEMPLATE_PARAM_INVALID);
            }
            return TemplatePayloads.array(node);
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.TEMPLATE_PARAM_INVALID, ex);
        }
    }

    TemplatePayloadArray add(Object value) {
        super.add(TemplatePayloads.node(value));
        return this;
    }

    @Override
    public TemplatePayloadArray add(JsonNode value) {
        return add((Object) value);
    }

    TemplatePayloadArray add(int index, Object value) {
        insert(Math.max(0, Math.min(index, size())), TemplatePayloads.node(value));
        return this;
    }

    TemplatePayloadObject object(int index) {
        return TemplatePayloads.object(get(index));
    }

    TemplatePayloadArray array(int index) {
        return TemplatePayloads.array(get(index));
    }

    String string(int index) {
        return TemplatePayloads.text(get(index));
    }

    boolean contains(Object value) {
        String target = TemplatePayloads.text(value);
        for (JsonNode item : this) {
            if (target.equals(TemplatePayloads.text(item))) {
                return true;
            }
        }
        return false;
    }

    void addValues(Iterable<?> values) {
        if (values != null) {
            for (Object value : values) {
                add(value);
            }
        }
    }

    void clear() {
        removeAll();
    }

    void sort(Comparator<Object> comparator) {
        List<JsonNode> values = new ArrayList<>();
        for (JsonNode item : this) {
            values.add(item);
        }
        if (comparator != null) {
            values.sort((left, right) -> comparator.compare(left, right));
        }
        removeAll();
        for (JsonNode value : values) {
            add(value);
        }
    }

    List<JsonNode> subList(int fromIndex, int toIndex) {
        List<JsonNode> result = new ArrayList<>();
        int from = Math.max(0, fromIndex);
        int to = Math.min(size(), Math.max(from, toIndex));
        for (int index = from; index < to; index++) {
            result.add(get(index));
        }
        return result;
    }

    Stream<JsonNode> stream() {
        List<JsonNode> values = new ArrayList<>();
        for (JsonNode item : this) {
            values.add(item);
        }
        return values.stream();
    }

    String toJsonString() {
        return TemplatePayloads.toJsonString(this);
    }
}
