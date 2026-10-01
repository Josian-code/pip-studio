package com.pip.studio.module.content.model.form;

import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/** 将用户明确选择的本地稿另存为作品，不覆盖原作品或冒充某个不可变正文的精确复制。 */
public record ContentRevisionCopyDraftForm(
        @NotNull @Positive @Schema(description = "明确 Workspace ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "原作品 ID；服务端继承分发身份、目标形式和 Brief 归属") Long sourceContentItemId,
        @NotNull @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}")
        @Schema(description = "永久创建键，复用作品创建/复制键范围；重试保留原键和正文") String requestId,
        @NotNull @Valid @Schema(description = "用户明确选择的完整本地正文，不读取原作品的最新正文替换") ContentDocumentDTO document) {
}
