package com.pip.studio.module.inspiration.service.time;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * 热点模块 UTC 时间契约编码器，确保接口时间始终携带明确时区。
 */
public final class HotspotUtcTimeCodec {

    private HotspotUtcTimeCodec() {
    }

    /**
     * 将数据库中的 UTC 本地时间编码为带 Z 的 ISO-8601 时间。
     *
     * @param value UTC 本地时间
     * @return 带 UTC 时区标识的时间文本，空值返回空字符串
     */
    public static String format(LocalDateTime value) {
        return value == null ? "" : value.toInstant(ZoneOffset.UTC).toString();
    }

    /**
     * 将热点链路中的时间文本归一成带 Z 的 UTC 时间，无法识别时保留原值。
     *
     * @param value 时间文本
     * @return 明确时区的 UTC 时间文本
     */
    public static String normalize(String value) {
        String text = value == null ? "" : value.trim();
        if (text.isEmpty()) {
            return "";
        }
        try {
            return Instant.parse(text).toString();
        } catch (Exception ignored) {
            // 继续兼容带非 UTC offset 或旧版无 offset 时间。
        }
        try {
            return OffsetDateTime.parse(text).toInstant().toString();
        } catch (Exception ignored) {
            // 继续兼容旧版无 offset 时间。
        }
        try {
            return format(LocalDateTime.parse(text));
        } catch (Exception ignored) {
            return text;
        }
    }
}
