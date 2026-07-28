package com.pip.studio.common.util;

/**
 * 密钥脱敏工具。
 */
public final class SecretMaskUtils {

    private static final String SHORT_SECRET_MASK = "***";

    private SecretMaskUtils() {
    }

    /**
     * 将密钥转换成可回显的脱敏值。
     *
     * @param secret 原始密钥
     * @return 脱敏值
     */
    public static String mask(String secret) {
        String text = normalize(secret);
        if (text.isBlank()) {
            return "";
        }
        if (text.length() <= 6) {
            return SHORT_SECRET_MASK;
        }
        return text.substring(0, 3) + SHORT_SECRET_MASK + text.substring(text.length() - 3);
    }

    /**
     * 判断提交值是否等于旧密钥的脱敏回显值。
     *
     * @param submittedValue 提交值
     * @param existingSecret 旧密钥
     * @return 提交的是旧密钥脱敏值时返回 true
     */
    public static boolean matchesMaskedSecret(String submittedValue, String existingSecret) {
        String submitted = normalize(submittedValue);
        String existing = normalize(existingSecret);
        return !existing.isBlank() && submitted.equals(mask(existing));
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }
}
