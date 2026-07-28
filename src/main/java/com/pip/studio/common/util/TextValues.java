package com.pip.studio.common.util;

/**
 * 跨模块基础文本清洗工具，只处理纯文本值，不承载业务协议转换。
 */
public final class TextValues {

    private TextValues() {
    }

    /**
     * 返回非 null 字符串，否则返回空字符串。
     *
     * @param value 原始文本
     * @return 字符串
     */
    public static String nullToEmpty(CharSequence value) {
        return value == null ? "" : value.toString();
    }

    /**
     * 统一字符串 trim 规则。
     *
     * @param value 原始文本
     * @return 去掉前后空白后的字符串
     */
    public static String trimToEmpty(CharSequence value) {
        return nullToEmpty(value).trim();
    }

    /**
     * 返回非空字符串，否则返回默认值。
     *
     * @param value        原始文本
     * @param defaultValue 默认值
     * @return 非空字符串
     */
    public static String blankDefault(CharSequence value, String defaultValue) {
        String text = trimToEmpty(value);
        return text.isBlank() ? defaultValue : text;
    }
}
