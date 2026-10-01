package com.pip.studio.module.content.model.form;

import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 用户确认后升级正文格式；原工作行必须保留历史，不同时添加图片或改写文字。 */
public record ContentRevisionConvertForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "作品 ID") Long contentItemId,
        @NotNull @PositiveOrZero @Schema(description = "原作品头 CAS") Long expectedVersion,
        @NotNull @Positive @Schema(description = "已保存的原工作行 ID，版本 1 或 2") Long contentBodyId,
        @NotNull @PositiveOrZero @Schema(description = "原工作行 CAS") Long expectedBodyVersion,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "用户查看的原正文摘要") String expectedBodyHash,
        @NotNull @Valid @Schema(description = "确认的版本 2/3 正文；1 可转 2/3，2 只可无损升为 3，清单仍为空") ContentDocumentDTO document) {
}
