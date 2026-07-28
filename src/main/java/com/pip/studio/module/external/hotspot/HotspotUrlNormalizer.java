package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;

import java.net.URI;
import java.util.Locale;

/**
 * 热点渠道 URL 归一化策略。
 */
final class HotspotUrlNormalizer {

    private HotspotUrlNormalizer() {
    }

    /**
     * 将来源返回的 URL 归一为可跳转地址。
     *
     * @param value       来源返回的 URL
     * @param referer     来源页面地址，优先作为相对地址 base
     * @param endpointUrl 当前采集 endpoint，referer 为空时作为 base
     * @return 归一后的 URL
     */
    public static String normalize(String value, String referer, String endpointUrl) {
        String text = JsonPayloads.valueOrEmpty(value).strip();
        if (text.isBlank() || looksAbsoluteUrl(text)) {
            return text;
        }
        String base = firstNotBlank(referer, endpointUrl);
        if (text.startsWith("//") && base.isBlank()) {
            return "https:" + text;
        }
        if (base.isBlank()) {
            return text;
        }
        try {
            URI baseUri = URI.create(base);
            if (text.startsWith("//")) {
                return JsonPayloads.blankDefault(baseUri.getScheme(), "https") + ":" + text;
            }
            return baseUri.resolve(text).toString();
        } catch (Exception ignored) {
            return text;
        }
    }

    /**
     * 判断 URL 是否已经是 HTTP(S) 绝对地址。
     *
     * @param value URL
     * @return 是否为绝对地址
     */
    public static boolean looksAbsoluteUrl(String value) {
        String text = JsonPayloads.valueOrEmpty(value).strip().toLowerCase(Locale.ROOT);
        return text.startsWith("http://") || text.startsWith("https://");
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
