package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.ContentRevisionWorkspaceDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 作品当前编辑状态；冻结返回值不能替代这里的当前头 CAS。 */
public record ContentRevisionWorkspaceVO(
        @Schema(description = "作品 ID，十进制字符串") String contentItemId,
        @Schema(description = "空间 ID，十进制字符串") String workspaceId,
        @Schema(description = "当前作品头 CAS，十进制字符串") String version,
        @Schema(description = "原创作草稿 ID，十进制字符串") String briefId,
        @Schema(description = "目标形式：article 或 image") String contentType,
        @Schema(description = "表现子型，可空") String presentationSubtype,
        @Schema(description = "继承分发身份，十进制字符串；不代表重复检测或发送占用已完成") String distributionIdentity,
        @Schema(description = "当前工作稿，冻结后为空") ContentRevisionVO working,
        @Schema(description = "最近冻结的正文 ID，可空；十进制字符串") String frozenBodyId) {
    /** 只转换当前指针，不自动重新打开冻结稿。 */
    public static ContentRevisionWorkspaceVO from(ContentRevisionWorkspaceDTO dto) {
        return new ContentRevisionWorkspaceVO(dto.contentItemId().toString(), dto.workspaceId().toString(),
                dto.version().toString(), dto.briefId().toString(), dto.contentType().getValue(), dto.presentationSubtype(),
                dto.distributionIdentity().toString(), dto.working() == null ? null : ContentRevisionVO.from(dto.working()),
                dto.frozenBodyId() == null ? null : dto.frozenBodyId().toString());
    }
}
