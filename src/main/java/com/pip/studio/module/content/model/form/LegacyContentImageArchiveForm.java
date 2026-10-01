package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** 归档精确旧正文的指定原图，不接受客户端提供文件路径或下载 URL。 */
public record LegacyContentImageArchiveForm(
        @NotNull @Positive @Schema(description = "当前明确空间") Long workspaceId,
        @NotNull @Positive @Schema(description = "原历史作品 ID") Long sourceContentItemId,
        @NotNull @Positive @Schema(description = "原历史正文 ID") Long sourceBodyId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "已查看的正文摘要") String expectedSourceHash,
        @Min(0) @Max(19) @Schema(description = "原插图或图片组零起始位置，保留原顺序") int position,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "已查看的旧图片记录摘要") String expectedImageHash,
        @NotNull @Pattern(regexp = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        @Schema(description = "永久归档 UUID，响应不明时使用原键恢复") String requestId,
        @Pattern(regexp = "cover")
        @Schema(description = "cover 表示独立原封面；省略时保持原插图/图片组协议") String mediaRole) {
}
