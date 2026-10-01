package com.pip.studio.module.content.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 不可变创作输入版本；当前草稿继续修改不会改写本版本。 */
public record CreativeBriefVersionDTO(
        @Schema(description = "不可变版本 ID，后续 Command/Job 使用此引用") Long versionId,
        @Schema(description = "原草稿内连续分配的业务版本号") Long versionNo,
        @Schema(description = "首次冻结完成后的头 CAS；历史回读不表示仍为当前头") Long headVersionAfterFreeze,
        @Schema(description = "原完整输入及摘要") CreativeBriefPreparationDTO preparation) {
}
