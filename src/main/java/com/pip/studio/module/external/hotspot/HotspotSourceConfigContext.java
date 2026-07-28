package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;

/**
 * 热点外部来源配置上下文，只保留请求和解析第三方响应需要的参数。
 *
 * @param sourceName     渠道展示名
 * @param referer        请求来源页
 * @param sourceTimezone 渠道时区
 */
record HotspotSourceConfigContext(
        String sourceName,
        String referer,
        String sourceTimezone
) {

    /**
     * 从渠道配置和渠道信息中构造外部请求上下文。
     *
     * @param channel     来源渠道
     * @param config      渠道原始配置
     * @param endpointUrl 当前采集 endpoint，用于 referer 兜底
     * @return 外部请求上下文
     */
    static HotspotSourceConfigContext from(HotspotFetchChannelDTO channel, JsonNode config, String endpointUrl) {
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
        return new HotspotSourceConfigContext(
                firstNotBlank(JsonPayloads.textField(config, "sourceName"), safeChannel.sourceName(), safeChannel.sourceKey()),
                firstNotBlank(JsonPayloads.textField(config, "referer"), safeChannel.homeUrl(), endpointUrl),
                firstNotBlank(JsonPayloads.textField(config, "sourceTimezone"), safeChannel.sourceTimezone())
        );
    }

    /**
     * 生成委托 Feed adapter 使用的最小 RSS 配置 JSON。
     *
     * @param endpointUrl Feed endpoint
     * @return Feed adapter 原始配置
     */
    String feedRawConfig(String endpointUrl) {
        ObjectNode result = JsonPayloads.objectNode();
        result.put("feedUrl", JsonPayloads.valueOrEmpty(endpointUrl).strip());
        result.put("sourceName", sourceName());
        result.put("referer", referer());
        result.put("sourceTimezone", sourceTimezone());
        return JsonPayloads.toJsonString(result);
    }

    private static String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            String text = JsonPayloads.valueOrEmpty(value).strip();
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }
}
