package com.pip.studio.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * 热点采集记录状态。
 */
@Getter
public enum HotspotCollectRecordStatusEnum {

    /**
     * 等待采集实例领取。
     */
    PENDING("pending", "等待中", false, false),
    /**
     * 采集运行中。
     */
    RUNNING("running", "运行中", false, false),
    /**
     * 采集成功。
     */
    SUCCEEDED("succeeded", "成功", false, false),
    /**
     * 采集失败。
     */
    FAILED("failed", "失败", true, false),
    /**
     * 部分失败，主要用于历史兼容和质量统计。
     */
    PARTIAL_FAILED("partial_failed", "部分失败", false, true),
    /**
     * 采集被跳过。
     */
    SKIPPED("skipped", "已跳过", false, false),
    /**
     * 采集超时。
     */
    TIMEOUT("timeout", "已超时", true, false),
    /**
     * 采集任务被取消。
     */
    CANCELED("canceled", "已取消", false, false);

    /**
     * 状态值。
     */
    private final String value;
    /**
     * 中文描述。
     */
    private final String desc;
    /**
     * 是否按失败运行处理。
     */
    private final boolean failed;
    /**
     * 是否按部分失败处理。
     */
    private final boolean partialFailure;

    HotspotCollectRecordStatusEnum(String value, String desc, boolean failed, boolean partialFailure) {
        this.value = value;
        this.desc = desc;
        this.failed = failed;
        this.partialFailure = partialFailure;
    }

    /**
     * 返回采集运行完整状态词表。
     *
     * @return 状态值列表
     */
    public static List<String> allowedValues() {
        return Arrays.stream(values()).map(HotspotCollectRecordStatusEnum::getValue).toList();
    }

    /**
     * 返回失败运行状态。
     *
     * @return 失败状态值
     */
    public static List<String> failedValues() {
        return Arrays.stream(values())
                .filter(HotspotCollectRecordStatusEnum::isFailed)
                .map(HotspotCollectRecordStatusEnum::getValue)
                .toList();
    }

    /**
     * 规范运行状态，非法值回落到调用方默认值，默认值仍非法时回落 failed。
     *
     * @param value    原始状态
     * @param fallback 回落状态
     * @return 规范状态值
     */
    public static String normalizeOrDefault(String value, String fallback) {
        String status = canonicalValue(value);
        if (!status.isBlank()) {
            return status;
        }
        String fallbackStatus = canonicalValue(fallback);
        return fallbackStatus.isBlank() ? FAILED.value : fallbackStatus;
    }

    /**
     * 判断是否为已知运行状态。
     *
     * @param value 状态值
     * @return 是否已知
     */
    public static boolean isKnownValue(String value) {
        return !canonicalValue(value).isBlank();
    }

    /**
     * 判断是否为成功运行状态。
     *
     * @param value 状态值
     * @return 是否成功
     */
    public static boolean isSuccessValue(String value) {
        return SUCCEEDED.value.equals(canonicalValue(value));
    }

    /**
     * 判断是否为失败运行状态。
     *
     * @param value 状态值
     * @return 是否失败
     */
    public static boolean isFailedValue(String value) {
        String status = canonicalValue(value);
        return Arrays.stream(values()).anyMatch(item -> item.failed && item.value.equals(status));
    }

    /**
     * 判断是否为部分失败状态。
     *
     * @param value 状态值
     * @return 是否部分失败
     */
    public static boolean isPartialFailureValue(String value) {
        String status = canonicalValue(value);
        return Arrays.stream(values()).anyMatch(item -> item.partialFailure && item.value.equals(status));
    }

    private static String canonicalValue(String value) {
        String status = clean(value);
        if ("success".equals(status)) {
            return SUCCEEDED.value;
        }
        return Arrays.stream(values())
                .map(HotspotCollectRecordStatusEnum::getValue)
                .filter(item -> item.equals(status))
                .findFirst()
                .orElse("");
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
