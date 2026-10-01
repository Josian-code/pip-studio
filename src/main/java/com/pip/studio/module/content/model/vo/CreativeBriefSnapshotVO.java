package com.pip.studio.module.content.model.vo;

import com.pip.studio.common.enums.CreativeBriefStatusEnum;
import com.pip.studio.module.content.model.dto.CreativeBriefSnapshotDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 已持久化草稿响应；version 是编辑 CAS，不是可执行冻结版本。 */
public record CreativeBriefSnapshotVO(
        @Schema(description = "草稿 ID，十进制字符串") String briefId,
        @Schema(description = "空间 ID，十进制字符串") String workspaceId,
        @Schema(description = "当前头 CAS 版本，十进制字符串") String version,
        @Schema(description = "输入格式版本") int schemaVersion,
        @Schema(description = "草稿状态；当前保存只产生 incomplete") CreativeBriefStatusEnum status,
        @Schema(description = "已采用来源证据 ID，十进制字符串，可空；来源权限和文件仍需独立复查") String sourceSnapshotId,
        @Schema(description = "已存输入和已采用画像的解释") CreativeBriefPreviewVO preview) {
    /** 转换业务快照，不提供创建幂等摘要。 */
    public static CreativeBriefSnapshotVO from(CreativeBriefSnapshotDTO dto) {
        return new CreativeBriefSnapshotVO(dto.briefId().toString(), dto.workspaceId().toString(), dto.version().toString(),
                dto.schemaVersion(), dto.status(), dto.sourceSnapshotId() == null ? null : dto.sourceSnapshotId().toString(),
                CreativeBriefPreviewVO.from(dto.preview()));
    }
}
