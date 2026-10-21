package com.pip.studio.module.account.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 当前有消费者的场景默认值；平台发送资格由 publish 单独计算。 */
public record AccountScenePreferenceVO(
        @Schema(description = "空间 ID，十进制字符串") String workspaceId,
        @Schema(description = "账号 ID，十进制字符串") String accountId,
        @Schema(description = "身份业务版本") int identityVersion,
        @Schema(description = "偏好行版本，无记录为空") String version,
        @Schema(description = "是否已实现独立偏好消费者") boolean supported,
        @Schema(description = "文章排版主题") String defaultTheme,
        @Schema(description = "贴图默认张数") int stickerDefaultImageCount,
        @Schema(description = "贴图默认画布宽高") String stickerDefaultRatio,
        @Schema(description = "贴图默认文案字数") int stickerDefaultCaptionWords,
        @Schema(description = "贴图长期说明") String stickerNotes
) {
}
