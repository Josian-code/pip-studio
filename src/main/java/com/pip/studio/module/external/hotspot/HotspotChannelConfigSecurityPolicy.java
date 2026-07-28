package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;

import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * 热点渠道配置安全策略，统一拦截普通公开渠道中的 Cookie、Authorization、token、signature 和会话类敏感配置。
 */
public final class HotspotChannelConfigSecurityPolicy {

    /**
     * 普通渠道配置中需要递归检查的请求体字段。
     */
    private static final Set<String> SOURCE_CONFIG_BODY_FIELDS = Set.of("body", "jsonbody", "formbody");
    /**
     * 普通 JSON API 来源运行时需要额外检查的查询参数字段。
     */
    private static final Set<String> JSON_RUNTIME_QUERY_FIELDS = Set.of("queryparams");
    private HotspotChannelConfigSecurityPolicy() {
    }

    /**
     * 校验公开热点渠道 rawConfigJson，不允许携带私有 Header 或认证类请求体。
     *
     * @param config 渠道配置
     */
    public static void assertSafePublicSourceConfig(JsonNode config) {
        assertNoSensitiveHeaders(config);
        assertNoSensitiveRequestBodies(config);
    }

    /**
     * 校验 JSON API adapter 运行时配置，在公开渠道护栏基础上额外拦截 queryParams 中的敏感字段。
     *
     * @param config 渠道配置
     */
    static void assertSafeJsonApiRuntimeConfig(JsonNode config) {
        assertSafePublicSourceConfig(config);
        assertNoSensitiveQueryParams(config);
    }

    private static void assertNoSensitiveHeaders(JsonNode node) {
        if (node == null || node.isNull()) {
            return;
        }
        if (node.isArray()) {
            node.forEach(HotspotChannelConfigSecurityPolicy::assertNoSensitiveHeaders);
            return;
        }
        if (!node.isObject()) {
            return;
        }
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            JsonNode fieldValue = field.getValue();
            if ("headers".equalsIgnoreCase(clean(field.getKey())) && fieldValue != null && fieldValue.isObject()) {
                assertNoSensitiveHeaderValues(fieldValue);
            }
            assertNoSensitiveHeaders(fieldValue);
        }
    }

    private static void assertNoSensitiveHeaderValues(JsonNode headers) {
        Iterator<Map.Entry<String, JsonNode>> fields = headers.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> header = fields.next();
            if (HotspotConfiguredHeaderPolicy.isSensitiveConfiguredHeader(header.getKey(), JsonPayloads.nodeText(header.getValue()))) {
                throw new BusinessException(Code.REQUEST_BODY_INVALID, "热点渠道配置包含敏感 Header");
            }
        }
    }

    private static void assertNoSensitiveRequestBodies(JsonNode node) {
        if (node == null || node.isNull()) {
            return;
        }
        if (node.isArray()) {
            node.forEach(HotspotChannelConfigSecurityPolicy::assertNoSensitiveRequestBodies);
            return;
        }
        if (!node.isObject()) {
            return;
        }
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            JsonNode fieldValue = field.getValue();
            if (SOURCE_CONFIG_BODY_FIELDS.contains(normalizedSourceConfigKey(field.getKey()))) {
                assertNoSensitiveRequestBodyPayload(fieldValue);
            }
            assertNoSensitiveRequestBodies(fieldValue);
        }
    }

    private static void assertNoSensitiveQueryParams(JsonNode node) {
        if (node == null || node.isNull()) {
            return;
        }
        if (node.isArray()) {
            node.forEach(HotspotChannelConfigSecurityPolicy::assertNoSensitiveQueryParams);
            return;
        }
        if (!node.isObject()) {
            return;
        }
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            JsonNode fieldValue = field.getValue();
            if (JSON_RUNTIME_QUERY_FIELDS.contains(normalizedSourceConfigKey(field.getKey()))) {
                assertNoSensitiveRequestBodyPayload(fieldValue);
            }
            assertNoSensitiveQueryParams(fieldValue);
        }
    }

    private static void assertNoSensitiveRequestBodyPayload(JsonNode node) {
        if (node == null || node.isNull()) {
            return;
        }
        if (node.isArray()) {
            node.forEach(HotspotChannelConfigSecurityPolicy::assertNoSensitiveRequestBodyPayload);
            return;
        }
        if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                if (HotspotSensitiveConfigPolicy.isSensitiveRequestFieldName(field.getKey())) {
                    throw new BusinessException(Code.REQUEST_BODY_INVALID, "热点渠道配置包含敏感请求字段");
                }
                assertNoSensitiveRequestBodyPayload(field.getValue());
            }
            return;
        }
        if (node.isValueNode() && HotspotSensitiveConfigPolicy.containsSensitiveConfigText(JsonPayloads.nodeText(node))) {
            throw new BusinessException(Code.REQUEST_BODY_INVALID, "热点渠道配置包含敏感请求值");
        }
    }

    private static String normalizedSourceConfigKey(String value) {
        return clean(value).toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }
}
