package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** HTTP 场景身份和当前版本引用。 */
public record PlatformSceneVO(
        @Schema(description = "场景 ID，十进制字符串") String id,
        @Schema(description = "真实平台标识") String platformKey,
        @Schema(description = "稳定场景键") String sceneKey,
        @Schema(description = "场景名称") String name,
        @Schema(description = "成品形式") String contentType,
        @Schema(description = "表现子型，可为空") String presentationSubtype,
        @Schema(description = "交付通道") String deliveryMode,
        @Schema(description = "交付动作") String deliveryAction,
        @Schema(description = "同步成功能够证明的事实，不直接表示公开发布") String successMeaning,
        @Schema(description = "生效规则 ID，十进制字符串；未生效为空") String currentRuleBundleId,
        @Schema(description = "灰度规则 ID，十进制字符串；仅指定受众可用") String canaryRuleBundleId,
        @Schema(description = "新规则治理链路是否关闭") boolean disabled,
        @Schema(description = "是否显式紧急停用，新旧草稿链路均阻断") boolean emergencyDisabled,
        @Schema(description = "CAS 版本，十进制字符串") String version
) {
    /** 转换场景快照，未生效指针保持 null。 */
    public static PlatformSceneVO from(PlatformSceneRefDTO ref) {
        return new PlatformSceneVO(String.valueOf(ref.id()), ref.platformKey(), ref.sceneKey(), ref.name(),
                ref.contentType(), ref.presentationSubtype(), ref.deliveryMode(), ref.deliveryAction(),
                ref.successMeaning(), ref.currentRuleBundleId() == null ? null : ref.currentRuleBundleId().toString(),
                ref.canaryRuleBundleId() == null ? null : ref.canaryRuleBundleId().toString(),
                ref.disabled(), ref.emergencyDisabled(), String.valueOf(ref.version()));
    }
}
