package com.pip.studio.module.content.model.dto;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;

/** 一个作品的当前编辑定位；正文历史由独立分页接口查询。 */
public record ContentRevisionWorkspaceDTO(
        @Schema(description = "作品 ID") Long contentItemId,
        @Schema(description = "所属空间") Long workspaceId,
        @Schema(description = "当前作品头 CAS") Long version,
        @Schema(description = "原创作草稿 ID") Long briefId,
        @Schema(description = "目标形式") CreationContentTypeEnum contentType,
        @Schema(description = "表现子型，可空") String presentationSubtype,
        @Schema(description = "继承的分发身份；不表示精确重复检测已完成") Long distributionIdentity,
        @Schema(description = "当前工作稿，无工作稿时为空") ContentRevisionDTO working,
        @Schema(description = "最近冻结的正文定位，可空") Long frozenBodyId) {
}
