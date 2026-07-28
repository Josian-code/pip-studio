package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.util.JsonPayloads;

import java.util.Locale;
import java.util.Set;

/**
 * 热点渠道敏感配置策略，统一识别和脱敏 Cookie、Authorization、token、签名和会话类配置。
 */
final class HotspotSensitiveConfigPolicy {

    /**
     * 请求体和 query 参数中禁止作为公开渠道配置保存的敏感字段名，字段名会先去掉分隔符再比较。
     */
    private static final Set<String> SENSITIVE_REQUEST_FIELD_NAMES = Set.of(
            "authorization", "cookie", "setcookie", "proxyauthorization",
            "token", "accesstoken", "apikey", "secret", "signature", "sign",
            "session", "sessionid", "csrftoken", "clientsecret", "appsecret",
            "password", "passwd"
    );
    /**
     * 风险证据 JSON 中需要脱敏的敏感字段片段。
     */
    private static final Set<String> SENSITIVE_EVIDENCE_FIELD_FRAGMENTS = Set.of(
            "authorization", "cookie", "setcookie", "proxyauthorization",
            "token", "accesstoken", "apikey", "secret", "signature",
            "session", "sessionid", "csrftoken", "clientsecret", "appsecret",
            "password", "passwd"
    );
    private HotspotSensitiveConfigPolicy() {
    }

    /**
     * 判断请求体或 query 参数字段名是否属于公开渠道禁止保存的敏感字段。
     *
     * @param fieldName 字段名
     * @return 是否敏感
     */
    public static boolean isSensitiveRequestFieldName(String fieldName) {
        String normalized = normalizedConfigKey(fieldName);
        return !normalized.isBlank() && SENSITIVE_REQUEST_FIELD_NAMES.contains(normalized);
    }

    /**
     * 判断风险台账证据 JSON 字段名是否需要脱敏。
     *
     * @param fieldName 字段名
     * @return 是否敏感
     */
    private static boolean isSensitiveEvidenceFieldName(String fieldName) {
        String normalized = normalizedConfigKey(fieldName);
        return !normalized.isBlank()
                && (SENSITIVE_REQUEST_FIELD_NAMES.contains(normalized)
                || SENSITIVE_EVIDENCE_FIELD_FRAGMENTS.stream().anyMatch(normalized::contains));
    }

    /**
     * 判断 Header 名称是否属于认证、签名或会话类敏感 Header。
     *
     * @param headerName Header 名称
     * @return 是否敏感
     */
    public static boolean isSensitiveHeaderName(String headerName) {
        return isSensitiveEvidenceFieldName(headerName);
    }

    /**
     * 判断文本中是否含有认证、签名或会话类敏感配置。
     *
     * @param value 文本值
     * @return 是否敏感
     */
    public static boolean containsSensitiveConfigText(String value) {
        String text = clean(value).toLowerCase(Locale.ROOT);
        if (text.isBlank()) {
            return false;
        }
        String compact = normalizedConfigKey(text);
        return text.contains("bearer ")
                || text.contains("basic ")
                || text.contains("private-token")
                || text.contains("private-session")
                || text.contains("sessionid=")
                || text.contains("sid=")
                || text.contains("\"token\"")
                || text.contains("token=")
                || text.contains("token:")
                || text.contains("\"sign\"")
                || text.contains("sign=")
                || text.contains("sign:")
                || compact.contains("authorization")
                || compact.contains("cookie")
                || compact.contains("accesstoken")
                || compact.contains("apikey")
                || compact.contains("secret")
                || compact.contains("signature")
                || compact.contains("password");
    }

    private static String normalizedConfigKey(String value) {
        return clean(value).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }
}
