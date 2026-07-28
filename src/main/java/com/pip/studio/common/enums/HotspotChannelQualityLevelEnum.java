package com.pip.studio.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * 热点渠道质量等级。
 */
@Getter
public enum HotspotChannelQualityLevelEnum {

    /**
     * 渠道质量优秀，采集稳定且结果质量较高。
     */
    EXCELLENT("excellent", "优秀"),
    /**
     * 渠道质量稳定，可作为普通启用渠道。
     */
    STABLE("stable", "稳定"),
    /**
     * 渠道需要关注，可继续采集但应观察。
     */
    WARNING("warning", "需要关注"),
    /**
     * 渠道高风险，需要治理或降级。
     */
    RISK("risk", "高风险"),
    /**
     * 候选渠道待校验。
     */
    PENDING("pending", "候选待校验"),
    /**
     * 渠道受限或被阻断，不进入普通采集池。
     */
    BLOCKED("blocked", "受限不可采集"),
    /**
     * 渠道已停用。
     */
    DISABLED("disabled", "已停用");

    /**
     * 质量等级值，写入采集记录质量诊断。
     */
    private final String value;
    /**
     * 中文描述，用于后台展示和接口说明。
     */
    private final String desc;

    HotspotChannelQualityLevelEnum(String value, String desc) {
        this.value = value;
        this.desc = desc;
    }

    /**
     * 返回允许的全部质量等级值。
     *
     * @return 质量等级值列表
     */
    public static List<String> allowedValues() {
        return Arrays.stream(values()).map(HotspotChannelQualityLevelEnum::getValue).toList();
    }

    /**
     * 根据渠道生命周期状态和质量分推导质量等级。
     *
     * @param status 渠道生命周期状态
     * @param score  质量分
     * @return 质量等级值
     */
    public static String fromChannelStatusAndScore(String status, int score) {
        String safeStatus = HotspotChannelLifecycleStatusEnum.normalizeOrDefault(status);
        if (HotspotChannelLifecycleStatusEnum.DISABLED.getValue().equals(safeStatus)) {
            return DISABLED.value;
        }
        if (HotspotChannelLifecycleStatusEnum.RESTRICTED.getValue().equals(safeStatus)) {
            return BLOCKED.value;
        }
        if (HotspotChannelLifecycleStatusEnum.CANDIDATE.getValue().equals(safeStatus)) {
            return score < 55 ? RISK.value : PENDING.value;
        }
        if (score >= 85) {
            return EXCELLENT.value;
        }
        if (score >= 70) {
            return STABLE.value;
        }
        if (score >= 55) {
            return WARNING.value;
        }
        return RISK.value;
    }

    /**
     * 判断是否为稳定质量等级。
     *
     * @param value 质量等级值
     * @return 是否稳定
     */
    public static boolean isStableValue(String value) {
        String level = clean(value);
        return EXCELLENT.value.equals(level) || STABLE.value.equals(level);
    }

    /**
     * 判断是否为需要关注质量等级。
     *
     * @param value 质量等级值
     * @return 是否需要关注
     */
    public static boolean isWarningValue(String value) {
        String level = clean(value);
        return WARNING.value.equals(level) || PENDING.value.equals(level);
    }

    /**
     * 判断是否为风险质量等级。
     *
     * @param value 质量等级值
     * @return 是否风险
     */
    public static boolean isRiskValue(String value) {
        return RISK.value.equals(clean(value));
    }

    /**
     * 判断是否为阻断质量等级。
     *
     * @param value 质量等级值
     * @return 是否阻断
     */
    public static boolean isBlockedValue(String value) {
        String level = clean(value);
        return BLOCKED.value.equals(level) || DISABLED.value.equals(level);
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
