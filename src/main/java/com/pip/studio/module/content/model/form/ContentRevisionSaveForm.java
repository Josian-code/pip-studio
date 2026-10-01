package com.pip.studio.module.content.model.form;

import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 工作副本完整替换；同时比较作品头与工作行 CAS，不能覆盖冻结行。 */
public record ContentRevisionSaveForm(
        @NotNull @Positive @Schema(description = "明确空间") Long workspaceId,
        @NotNull @Positive @Schema(description = "作品 ID") Long contentItemId,
        @NotNull @PositiveOrZero @Schema(description = "作品头 CAS") Long expectedVersion,
        @NotNull @Positive @Schema(description = "当前工作副本 ID") Long contentBodyId,
        @NotNull @PositiveOrZero @Schema(description = "工作副本 CAS，不是业务版本号") Long expectedBodyVersion,
        @NotNull @Valid @Schema(description = "完整正文，空值不会从上一版本推断") ContentDocumentDTO document) {
}
