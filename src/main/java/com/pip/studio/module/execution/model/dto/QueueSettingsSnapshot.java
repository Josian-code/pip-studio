package com.pip.studio.module.execution.model.dto;

import lombok.Builder;
import lombok.Value;

/**
 * 队列运行配置快照，用于 worker 和内部聚合读取。
 */
@Value
@Builder
public class QueueSettingsSnapshot {

    /**
     * 队列集群默认总并发。多实例部署时该值表示整个集群，不是单实例。
     */
    public static final int DEFAULT_MAX_CONCURRENCY = 16;
    /**
     * 队列集群并发配置上限。热点分层并发还会在业务执行前继续收紧。
     */
    public static final int MAX_CONCURRENCY = 64;
    /**
     * 默认给热点刷新任务保留的集群并发百分比。
     */
    public static final int DEFAULT_HOTSPOT_RESERVED_PERCENT = 25;
    /**
     * 默认给非热点刷新任务保留的集群并发百分比。
     */
    public static final int DEFAULT_GENERAL_RESERVED_PERCENT = 25;
    /**
     * 单个任务组允许配置的最大保留百分比，避免任一组把另一组完全排除。
     */
    public static final int MAX_RESERVED_PERCENT = 50;

    Boolean dispatchEnabled;

    Integer maxConcurrency;

    Integer hotspotReservedPercent;

    Integer generalReservedPercent;

    /**
     * Redis 队列阻塞等待秒数，不用于数据库轮询。
     */
    Integer pollIntervalSeconds;

    Integer defaultTimeoutSeconds;

    Integer graceTimeoutSeconds;

    public boolean dispatchEnabledValue() {
        return dispatchEnabled == null || Boolean.TRUE.equals(dispatchEnabled);
    }

    public int maxConcurrencyValue() {
        return clamp(maxConcurrency == null ? DEFAULT_MAX_CONCURRENCY : maxConcurrency, 1, MAX_CONCURRENCY);
    }

    public int hotspotReservedPercentValue() {
        return clamp(
                hotspotReservedPercent == null ? DEFAULT_HOTSPOT_RESERVED_PERCENT : hotspotReservedPercent,
                0,
                MAX_RESERVED_PERCENT
        );
    }

    public int generalReservedPercentValue() {
        return clamp(
                generalReservedPercent == null ? DEFAULT_GENERAL_RESERVED_PERCENT : generalReservedPercent,
                0,
                MAX_RESERVED_PERCENT
        );
    }

    /**
     * 热点刷新任务可使用的最大总槽位。为普通任务保留配置比例的容量。
     */
    public int hotspotMaxConcurrencyValue() {
        return groupMaxConcurrency(generalReservedPercentValue());
    }

    /**
     * 非热点刷新任务可使用的最大总槽位。为热点刷新保留配置比例的容量。
     */
    public int generalMaxConcurrencyValue() {
        return groupMaxConcurrency(hotspotReservedPercentValue());
    }

    public int pollIntervalSecondsValue() {
        return pollIntervalSeconds == null ? 1 : pollIntervalSeconds;
    }

    public int defaultTimeoutSecondsValue() {
        return defaultTimeoutSeconds == null ? 300 : defaultTimeoutSeconds;
    }

    public int graceTimeoutSecondsValue() {
        return graceTimeoutSeconds == null ? 10 : graceTimeoutSeconds;
    }

    private int groupMaxConcurrency(int otherGroupReservedPercent) {
        int total = maxConcurrencyValue();
        if (total <= 1 || otherGroupReservedPercent <= 0) {
            return total;
        }
        int reserved = Math.max(1, (int) Math.ceil(total * otherGroupReservedPercent / 100.0d));
        return Math.max(1, total - reserved);
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
