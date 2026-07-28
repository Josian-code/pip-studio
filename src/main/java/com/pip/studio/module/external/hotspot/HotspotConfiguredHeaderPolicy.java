package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;

import java.util.Locale;
import java.util.Set;

/**
 * 配置化热点渠道 HTTP Header 透传策略。
 */
final class HotspotConfiguredHeaderPolicy {

    // 公共采集配置禁止透传的敏感或连接级请求头。
    private static final Set<String> DISALLOWED_PUBLIC_REQUEST_HEADER_NAMES = Set.of(
            "authorization", "cookie", "set-cookie", "proxy-authorization", "host", "content-length",
            "connection", "transfer-encoding", "expect", "upgrade"
    );
    // 公共采集配置允许直接透传的标准请求头。
    private static final Set<String> ALLOWED_PUBLIC_REQUEST_HEADER_NAMES = Set.of(
            "user-agent", "referer", "origin", "accept-language", "accept"
    );
    // 仅允许受控采集运行时派生的条件请求头或公开客户端协议头。
    private static final Set<String> ALLOWED_RUNTIME_ONLY_HEADER_NAMES = Set.of(
            "if-none-match", "if-modified-since", "cache-control", "shield",
            "xy-direction", "xy-platform-info", "xy-common-params"
    );

    private HotspotConfiguredHeaderPolicy() {
    }

    /**
     * 判断渠道配置里的公开请求头是否允许被外部采集请求透传。
     *
     * @param name Header 名称
     * @return 是否允许透传
     */
    public static boolean isAllowedPublicRequestHeader(String name) {
        String lowerName = normalizedHeaderName(name);
        if (lowerName.isBlank()
                || DISALLOWED_PUBLIC_REQUEST_HEADER_NAMES.contains(lowerName)
                || isPrivateConfiguredHeaderName(lowerName)) {
            return false;
        }
        return ALLOWED_PUBLIC_REQUEST_HEADER_NAMES.contains(lowerName) || lowerName.startsWith("x-");
    }

    /**
     * 判断 adapter 内部运行时派生 Header 是否允许透传。运行时 Header 不来自静态渠道配置，
     * 可承载预请求派生 Cookie 和受控签名 Header，但仍禁止 Authorization、Host 等高风险头。
     *
     * @param name Header 名称
     * @return 是否允许透传
     */
    public static boolean isAllowedRuntimeRequestHeader(String name) {
        String lowerName = normalizedHeaderName(name);
        if (lowerName.isBlank()
                || "authorization".equals(lowerName)
                || "proxy-authorization".equals(lowerName)
                || "host".equals(lowerName)
                || "content-length".equals(lowerName)
                || "connection".equals(lowerName)
                || "transfer-encoding".equals(lowerName)
                || "expect".equals(lowerName)
                || "upgrade".equals(lowerName)) {
            return false;
        }
        return "cookie".equals(lowerName)
                || ALLOWED_PUBLIC_REQUEST_HEADER_NAMES.contains(lowerName)
                || ALLOWED_RUNTIME_ONLY_HEADER_NAMES.contains(lowerName)
                || lowerName.startsWith("x-");
    }

    /**
     * 判断渠道配置里的 Header 是否携带敏感认证、签名或会话信息。
     *
     * @param name  Header 名称
     * @param value Header 值
     * @return 是否敏感
     */
    public static boolean isSensitiveConfiguredHeader(String name, String value) {
        String lowerName = normalizedHeaderName(name);
        String lowerValue = JsonPayloads.valueOrEmpty(value).strip().toLowerCase(Locale.ROOT);
        return DISALLOWED_PUBLIC_REQUEST_HEADER_NAMES.contains(lowerName)
                || isPrivateConfiguredHeaderName(lowerName)
                || isSensitiveHeaderValue(lowerValue);
    }

    private static boolean isPrivateConfiguredHeaderName(String lowerName) {
        return HotspotSensitiveConfigPolicy.isSensitiveHeaderName(lowerName);
    }

    private static boolean isSensitiveHeaderValue(String value) {
        return HotspotSensitiveConfigPolicy.containsSensitiveConfigText(value);
    }

    private static String normalizedHeaderName(String value) {
        return JsonPayloads.valueOrEmpty(value).strip().toLowerCase(Locale.ROOT);
    }

}
