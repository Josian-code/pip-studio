package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.ContentRevisionSummaryDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 物理分页返回的轻量正文目录，不包含大正文。 */
public record ContentRevisionSummaryVO(
        @Schema(description = "正文 ID，十进制字符串") String contentBodyId,
        @Schema(description = "作品 ID，十进制字符串") String contentItemId,
        @Schema(description = "正文业务版本号，integer") int versionNo,
        @Schema(description = "正文 CAS，十进制字符串") String bodyVersion,
        @Schema(description = "working/frozen/candidate/superseded；不是平台发布状态") String status,
        @Schema(description = "原正文标题") String title,
        @Schema(description = "原样完整正文 SHA-256") String bodyHash,
        @Schema(description = "原生成输入版本 ID，可空；十进制字符串") String briefVersionId,
        @Schema(description = "原正文 ID，可空；十进制字符串") String baseBodyId,
        java.time.LocalDateTime updatedAt) {
    /** 只投影目录列，不重建或读取大正文。 */
    public static ContentRevisionSummaryVO from(ContentRevisionSummaryDTO dto) {
        return new ContentRevisionSummaryVO(dto.contentBodyId().toString(), dto.contentItemId().toString(),
                dto.versionNo(), dto.bodyVersion().toString(), dto.status().getValue(), dto.title(), dto.bodyHash(),
                dto.briefVersionId() == null ? null : dto.briefVersionId().toString(),
                dto.baseBodyId() == null ? null : dto.baseBodyId().toString(), dto.updatedAt());
    }
}
