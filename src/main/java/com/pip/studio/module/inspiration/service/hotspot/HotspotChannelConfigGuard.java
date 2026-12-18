package com.pip.studio.module.inspiration.service.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotChannelConfigSecurityPolicy;
import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;
import org.springframework.stereotype.Component;

/**
 * 热点渠道配置安全护栏，统一校验渠道 configJson，避免保存 Cookie、Authorization、Token、签名和密钥。
 */
@Component
public class HotspotChannelConfigGuard {


    /**
     * 校验热点渠道原始配置 JSON。对象配置会递归拦截敏感 header 和请求体字段。
     *
     * @param value 原始配置 JSON
     * @return 归一化后的 JSON 字符串
     */
    public String validateRawConfigJson(String value) {
        String text = clean(value);
        JsonNode root = JsonPayloads.parseJson(text);
        if (root == null || !root.isObject()) {
            throw new BusinessException(Code.REQUEST_BODY_INVALID);
        }
        HotspotChannelConfigSecurityPolicy.assertSafePublicSourceConfig(root);
        if (HotspotSubscriptionProviderProperties.isXFeed(root)) return text;
        if ("fxtwitter".equals(root.path("providerType").asText()) && root.path("requiresInstantiation").asBoolean()
                && root.path("feedUrlTemplate").asText("").matches("https://(api[.])?fxtwitter[.]com/.*")) return text;
        if (!"rsshub".equals(root.path("providerType").asText()) || root.has("feedUrl")
                || root.has("runtimeProviderType") || root.has("providerBaseUrl") || root.has("bridgeBaseUrl")) {
            throw new BusinessException(Code.REQUEST_BODY_INVALID, "仅支持 RSSHub 渠道配置");
        }
        if (!root.path("requiresInstantiation").asBoolean()) {
            HotspotSubscriptionProviderProperties.requireRoute(root.path("route").asText(""));
        } else if (!root.path("routeTemplate").asText("").startsWith("/")) {
            throw new BusinessException(Code.REQUEST_BODY_INVALID, "RSSHub 模板路由无效");
        }
        return root.toString();
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }
}
