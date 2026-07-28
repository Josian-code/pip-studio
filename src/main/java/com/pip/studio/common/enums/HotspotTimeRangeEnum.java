package com.pip.studio.common.enums;

import com.pip.studio.config.redis.RedisConstant;
import lombok.Getter;

import java.time.Duration;
import java.util.List;

/**
 * 热点详情短窗口趋势时间范围。
 */
@Getter
public enum HotspotTimeRangeEnum {

    /**
     * 趋势 24 小时窗口。
     */
    RANGE_24H("24h", "最近 24 小时", RedisConstant.HOTSPOT_TREND_24H, Duration.ofHours(48), 96),
    /**
     * 趋势 7 天窗口。
     */
    RANGE_7D("7d", "最近 7 天", RedisConstant.HOTSPOT_TREND_7D, Duration.ofDays(8), 168),
    /**
     * 趋势 6 小时窗口。
     */
    TREND_6H("6h", "最近 6 小时趋势", RedisConstant.HOTSPOT_TREND_6H, Duration.ofHours(12), 72);

    /**
     * 趋势默认时间范围。
     */
    private static final HotspotTimeRangeEnum DEFAULT_TREND = RANGE_24H;
    /**
     * 趋势折线允许窗口，顺序与详情页切换一致。
     */
    private static final List<HotspotTimeRangeEnum> TREND_RANGES = List.of(TREND_6H, RANGE_24H, RANGE_7D);

    /**
     * 时间范围值。
     */
    private final String value;
    /**
     * 中文描述。
     */
    private final String desc;
    /** 趋势 Redis key 前缀。 */
    private final String trendRedisKeyPrefix;
    /** 趋势 Redis TTL。 */
    private final Duration trendTtl;
    /** 趋势最大点数。 */
    private final int trendMaxPoints;

    HotspotTimeRangeEnum(
            String value,
            String desc,
            String trendRedisKeyPrefix,
            Duration trendTtl,
            int trendMaxPoints
    ) {
        this.value = value;
        this.desc = desc;
        this.trendRedisKeyPrefix = trendRedisKeyPrefix;
        this.trendTtl = trendTtl;
        this.trendMaxPoints = trendMaxPoints;
    }

    /**
     * 返回趋势折线允许的时间范围。
     *
     * @return 趋势时间范围值
     */
    public static List<String> trendValues() {
        return TREND_RANGES.stream().map(HotspotTimeRangeEnum::getValue).toList();
    }

    /**
     * 返回趋势默认时间范围。
     *
     * @return 默认趋势时间范围
     */
    public static String defaultTrendValue() {
        return DEFAULT_TREND.value;
    }

    /**
     * 清理趋势时间范围，只保留 6h/24h/7d。
     *
     * @param value 原始时间范围
     * @return 规范趋势时间范围
     */
    public static String normalizeTrendValue(String value) {
        String range = clean(value);
        return TREND_RANGES.stream()
                .filter(item -> item.value.equals(range))
                .findFirst()
                .map(HotspotTimeRangeEnum::getValue)
                .orElse(DEFAULT_TREND.value);
    }

    /**
     * 返回趋势 Redis key 前缀。
     *
     * @param value 原始趋势时间范围
     * @return Redis key 前缀
     */
    public static String trendRedisKeyPrefix(String value) {
        return trendRange(value).trendRedisKeyPrefix;
    }

    /**
     * 返回趋势 Redis TTL。
     *
     * @param value 原始趋势时间范围
     * @return Redis TTL
     */
    public static Duration trendTtl(String value) {
        return trendRange(value).trendTtl;
    }

    /**
     * 返回趋势窗口最大点数。
     *
     * @param value 原始趋势时间范围
     * @return 最大点数
     */
    public static int trendMaxPoints(String value) {
        return trendRange(value).trendMaxPoints;
    }

    private static HotspotTimeRangeEnum trendRange(String value) {
        String range = normalizeTrendValue(value);
        return TREND_RANGES.stream()
                .filter(item -> item.value.equals(range))
                .findFirst()
                .orElse(DEFAULT_TREND);
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
