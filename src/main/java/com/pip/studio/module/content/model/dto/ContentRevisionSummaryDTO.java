package com.pip.studio.module.content.model.dto;

import com.pip.studio.common.enums.ContentRevisionStatusEnum;
import io.swagger.v3.oas.annotations.media.Schema;

/** 不加载正文载荷的版本目录。 */
public record ContentRevisionSummaryDTO(
        @Schema(description = "正文 ID") Long contentBodyId,
        @Schema(description = "所属作品") Long contentItemId,
        @Schema(description = "业务版本号") int versionNo,
        @Schema(description = "正文 CAS") Long bodyVersion,
        @Schema(description = "生命周期") ContentRevisionStatusEnum status,
        @Schema(description = "标题") String title,
        @Schema(description = "完整正文摘要") String bodyHash,
        @Schema(description = "原生成输入版本，可空") Long briefVersionId,
        @Schema(description = "原正文，可空") Long baseBodyId,
        java.time.LocalDateTime updatedAt) {
}
