package com.pip.studio.module.inspiration.service.websub;

import com.pip.studio.common.util.JsonPayloads;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 从部署主密钥派生每个 WebSub callback 的独立签名密钥。
 * 数据库只保存版本化引用，明文签名密钥不持久化。
 */
@Component
@RequiredArgsConstructor
public class HotspotWebSubSecretProvider {

    private static final String REF_PREFIX = "derived-hmac-sha256:";
    private static final Pattern KEY_ID_PATTERN = Pattern.compile("[A-Za-z0-9._-]{1,32}");
    private static final Pattern CALLBACK_KEY_PATTERN = Pattern.compile("[A-Za-z0-9_-]{20,64}");

    private final HotspotWebSubProperties properties;

    /**
     * 当前部署是否具备安全启用 WebSub 的必要配置。
     */
    public boolean operational() {
        return properties.isEnabled()
                && validCallbackBaseUrl(properties.getCallbackBaseUrl())
                && validKeyId(properties.getSecretKeyId())
                && clean(properties.getSecretMasterKey()).length() >= 32;
    }

    /**
     * 为新订阅创建不含明文密钥的数据库引用。
     */
    public String secretReference(String callbackKey) {
        String safeCallbackKey = requireCallbackKey(callbackKey);
        String keyId = requireKeyId(properties.getSecretKeyId());
        return REF_PREFIX + keyId + ":" + safeCallbackKey;
    }

    /**
     * 解析版本化引用并重新派生 hub 和回调校验使用的相同密钥。
     */
    public String resolveSecret(String secretRef) {
        ParsedReference reference = parseReference(secretRef);
        String masterKey = masterKey(reference.keyId());
        if (masterKey.isBlank()) {
            return "";
        }
        return derive(masterKey, reference.keyId(), reference.callbackKey());
    }

    /**
     * 构造 hub 可访问的完整回调地址。
     */
    public String callbackUrl(String callbackKey) {
        String safeCallbackKey = requireCallbackKey(callbackKey);
        String baseUrl = clean(properties.getCallbackBaseUrl());
        if (!validCallbackBaseUrl(baseUrl)) {
            return "";
        }
        return baseUrl.replaceAll("/+$", "")
                + "/inspiration/hotspot/websub/callback?callbackKey="
                + safeCallbackKey;
    }

    private String derive(String masterKey, String keyId, String callbackKey) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(masterKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(
                    ("pip-studio:websub:" + keyId + ":" + callbackKey)
                            .getBytes(StandardCharsets.UTF_8)
            );
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("WebSub 签名密钥派生失败", ex);
        }
    }

    private String masterKey(String keyId) {
        if (clean(properties.getSecretKeyId()).equals(keyId)) {
            return clean(properties.getSecretMasterKey());
        }
        if (clean(properties.getPreviousSecretKeyId()).equals(keyId)) {
            return clean(properties.getPreviousSecretMasterKey());
        }
        return "";
    }

    private ParsedReference parseReference(String secretRef) {
        String value = clean(secretRef);
        if (!value.startsWith(REF_PREFIX)) {
            return ParsedReference.empty();
        }
        String remainder = value.substring(REF_PREFIX.length());
        int separator = remainder.indexOf(':');
        if (separator <= 0 || separator == remainder.length() - 1) {
            return ParsedReference.empty();
        }
        String keyId = remainder.substring(0, separator);
        String callbackKey = remainder.substring(separator + 1);
        if (!validKeyId(keyId) || !CALLBACK_KEY_PATTERN.matcher(callbackKey).matches()) {
            return ParsedReference.empty();
        }
        return new ParsedReference(keyId, callbackKey);
    }

    private String requireKeyId(String value) {
        String keyId = clean(value);
        if (!validKeyId(keyId)) {
            throw new IllegalStateException("WebSub secret key id 配置非法");
        }
        return keyId;
    }

    private String requireCallbackKey(String value) {
        String callbackKey = clean(value);
        if (!CALLBACK_KEY_PATTERN.matcher(callbackKey).matches()) {
            throw new IllegalArgumentException("WebSub callback key 非法");
        }
        return callbackKey;
    }

    private boolean validKeyId(String value) {
        return KEY_ID_PATTERN.matcher(clean(value)).matches();
    }

    private boolean validCallbackBaseUrl(String value) {
        try {
            URI uri = URI.create(clean(value));
            String scheme = clean(uri.getScheme()).toLowerCase(Locale.ROOT);
            return ("http".equals(scheme) || "https".equals(scheme))
                    && !clean(uri.getHost()).isBlank()
                    && uri.getQuery() == null
                    && uri.getFragment() == null;
        } catch (Exception ignored) {
            return false;
        }
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).strip();
    }

    private record ParsedReference(String keyId, String callbackKey) {

        private static ParsedReference empty() {
            return new ParsedReference("", "");
        }
    }
}
