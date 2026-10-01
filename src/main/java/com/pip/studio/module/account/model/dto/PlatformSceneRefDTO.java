package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 稳定场景只读引用，不携带账号授权或完整规则。 */
public record PlatformSceneRefDTO(
        @Schema(description = "场景 ID") Long id,
        @Schema(description = "真实平台稳定标识") String platformKey,
        @Schema(description = "场景稳定标识") String sceneKey,
        @Schema(description = "场景名称") String name,
        @Schema(description = "成品形式，不是灵感来源类型") String contentType,
        @Schema(description = "表现子型，可为空") String presentationSubtype,
        @Schema(description = "交付通道") String deliveryMode,
        @Schema(description = "交付动作") String deliveryAction,
        @Schema(description = "动作同步成功能够证明的事实；不推断公开状态") String successMeaning,
        @Schema(description = "生效规则 ID；为空表示没有获准生效的规则") Long currentRuleBundleId,
        @Schema(description = "灰度规则 ID，仅指定受众可用") Long canaryRuleBundleId,
        @Schema(description = "新治理链路是否关闭") boolean disabled,
        @Schema(description = "是否显式紧急停用，包括旧草稿链路") boolean emergencyDisabled,
        @Schema(description = "并发控制版本") Long version
) {}
