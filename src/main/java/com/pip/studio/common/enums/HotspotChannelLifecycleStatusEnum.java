package com.pip.studio.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 热点渠道生命周期状态。
 */
@Getter
public enum HotspotChannelLifecycleStatusEnum {

    /**
     * 候选渠道，已登记但未进入生产采集。
     */
    CANDIDATE("candidate", "候选渠道", false, true, true, false),
    /**
     * 已启用，可进入后端采集池。
     */
    ACTIVE("active", "已启用", true, true, true, false),
    /**
     * 暂停采集，保留配置和历史事实。
     */
    PAUSED("paused", "暂停采集", false, true, false, false),
    /**
     * 受限渠道，需要合规、登录态或专项处理。
     */
    RESTRICTED("restricted", "受限渠道", false, true, false, true),
    /**
     * 管理员停用，不参与采集和前台展示。
     */
    DISABLED("disabled", "已停用", false, false, false, true);

    private final String value;
    private final String desc;
    private final boolean backendCollectable;
    private final boolean validationVisible;
    private final boolean adminValidationFetchable;
    private final boolean blocked;

    HotspotChannelLifecycleStatusEnum(
            String value,
            String desc,
            boolean backendCollectable,
            boolean validationVisible,
            boolean adminValidationFetchable,
            boolean blocked
    ) {
        this.value = value;
        this.desc = desc;
        this.backendCollectable = backendCollectable;
        this.validationVisible = validationVisible;
        this.adminValidationFetchable = adminValidationFetchable;
        this.blocked = blocked;
    }

    public static String defaultValue() {
        return CANDIDATE.value;
    }

    public static List<String> allowedValues() {
        return Arrays.stream(values()).map(HotspotChannelLifecycleStatusEnum::getValue).toList();
    }

    public static List<String> backendCollectableValues() {
        return Arrays.stream(values())
                .filter(HotspotChannelLifecycleStatusEnum::isBackendCollectable)
                .map(HotspotChannelLifecycleStatusEnum::getValue)
                .toList();
    }

    public static List<String> validationValues() {
        return Arrays.stream(values())
                .filter(HotspotChannelLifecycleStatusEnum::isValidationVisible)
                .map(HotspotChannelLifecycleStatusEnum::getValue)
                .toList();
    }

    public static List<String> adminValidationFetchableValues() {
        return Arrays.stream(values())
                .filter(HotspotChannelLifecycleStatusEnum::isAdminValidationFetchable)
                .map(HotspotChannelLifecycleStatusEnum::getValue)
                .toList();
    }

    public static List<String> adminComplianceValues() {
        return List.of(PAUSED.value, RESTRICTED.value, DISABLED.value);
    }

    public static boolean isAllowedValue(String value) {
        String status = normalizeAlias(value);
        return Arrays.stream(values()).anyMatch(item -> item.value.equals(status));
    }

    public static boolean isBackendCollectableValue(String value) {
        String status = normalizeAlias(value);
        return Arrays.stream(values()).anyMatch(item -> item.backendCollectable && item.value.equals(status));
    }

    public static boolean isAdminValidationFetchableValue(String value) {
        String status = normalizeAlias(value);
        return adminValidationFetchableValues().contains(status);
    }

    public static boolean isBlockedValue(String value) {
        String status = normalizeAlias(value);
        return Arrays.stream(values()).anyMatch(item -> item.blocked && item.value.equals(status));
    }

    public static String normalizeOrDefault(String value) {
        String status = normalizeAlias(value);
        return status.isBlank() ? defaultValue() : status;
    }

    private static String normalizeAlias(String value) {
        String status = clean(value);
        return switch (status) {
            case "enabled" -> ACTIVE.value;
            case "degraded" -> PAUSED.value;
            case "requires_auth" -> RESTRICTED.value;
            default -> status;
        };
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
