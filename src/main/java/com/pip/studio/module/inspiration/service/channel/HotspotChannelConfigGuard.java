package com.pip.studio.module.inspiration.service.channel;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.HotspotChannelConfigSecurityPolicy;
import com.pip.studio.module.external.hotspot.HotspotChannelPlanCompiler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 热点渠道配置安全护栏，统一校验渠道 configJson，避免保存 Cookie、Authorization、Token、签名和密钥。
 */
@Component
@RequiredArgsConstructor
public class HotspotChannelConfigGuard {

    private final HotspotChannelPlanCompiler channelPlanCompiler;

    /**
     * 校验热点渠道原始配置 JSON。空值保持 null，空字符串归一为 `{}`，对象配置会递归拦截敏感 header 和请求体字段。
     *
     * @param value 原始配置 JSON
     * @return 归一化后的 JSON 字符串
     */
    public String validateRawConfigJson(String value) {
        if (value == null) {
            return null;
        }
        String text = clean(value);
        if (text.isBlank()) {
            return "{}";
        }
        JsonNode root = JsonPayloads.parseJson(text);
        if (root == null || !root.isObject()) {
            throw new BusinessException(Code.REQUEST_BODY_INVALID);
        }
        HotspotChannelConfigSecurityPolicy.assertSafePublicSourceConfig(root);
        return channelPlanCompiler.validateAndNormalize(root.toString());
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }
}
