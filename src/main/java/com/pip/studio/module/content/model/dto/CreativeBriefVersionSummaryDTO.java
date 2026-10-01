package com.pip.studio.module.content.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 版本目录的轻量字段，不包含原文、Prompt 或账号画像。 */
public record CreativeBriefVersionSummaryDTO(
        @Schema(description = "不可变版本 ID") Long versionId,
        @Schema(description = "原草稿 ID") Long briefId,
        @Schema(description = "草稿内业务版本号，与头 CAS 独立") Long versionNo,
        @Schema(description = "首次冻结前的头 CAS，不是当前头") Long briefHeadVersion,
        @Schema(description = "目标内容形式") String contentType,
        @Schema(description = "完整原输入摘要") String inputHash) {
}
