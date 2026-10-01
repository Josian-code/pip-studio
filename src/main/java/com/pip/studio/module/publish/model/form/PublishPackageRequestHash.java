package com.pip.studio.module.publish.model.form;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Map;
import java.util.TreeMap;

/** 发布包准备请求的规范化摘要；表单兼容构造器与 Owner 共用同一算法。 */
public final class PublishPackageRequestHash {
    private static final int SCHEMA_VERSION = 1;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private PublishPackageRequestHash() {
    }

    public static String sha256(String requestType, Long workspaceId, Long planTargetId,
            Long expectedTargetVersion, Long expectedCurrentVersionId, String payloadJson) {
        try {
            ObjectNode identity = MAPPER.createObjectNode()
                    .put("schemaVersion", SCHEMA_VERSION)
                    .put("requestType", requestType)
                    .put("workspaceId", String.valueOf(workspaceId))
                    .put("planTargetId", String.valueOf(planTargetId))
                    .put("expectedTargetVersion", String.valueOf(expectedTargetVersion));
            if (expectedCurrentVersionId == null) identity.putNull("expectedCurrentVersionId");
            else identity.put("expectedCurrentVersionId", String.valueOf(expectedCurrentVersionId));
            JsonNode payload = MAPPER.readTree(payloadJson);
            if (payload == null || !payload.isObject()) throw new IllegalArgumentException("平台载荷必须是对象");
            identity.set("payload", canonical(payload));
            return DigestUtil.sha256Hex(MAPPER.writeValueAsString(identity));
        } catch (Exception exception) {
            throw new IllegalArgumentException("无法计算发布包请求摘要", exception);
        }
    }

    private static JsonNode canonical(JsonNode node) {
        if (node == null || node.isValueNode() || node.isNull()) return node;
        if (node.isArray()) {
            ArrayNode result = MAPPER.createArrayNode();
            node.forEach(item -> result.add(canonical(item)));
            return result;
        }
        ObjectNode result = MAPPER.createObjectNode();
        Map<String, JsonNode> fields = new TreeMap<>();
        node.fields().forEachRemaining(entry -> fields.put(entry.getKey(), entry.getValue()));
        fields.forEach((key, value) -> result.set(key, canonical(value)));
        return result;
    }
}
