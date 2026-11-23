package com.pip.studio.module.content.model.dto;

import com.pip.studio.module.ai.model.dto.ManagedModelPolicySnapshotDTO;
import com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import io.swagger.v3.oas.annotations.media.Schema;

/** 仅由输入 Owner 构造的内部参数，不是 HTTP 入参或可序列化执行能力。 */
public record ContentProductionInputContextDTO(
        @Schema(description = "已授权空间和操作者") WorkspaceRequestContext context,
        @Schema(description = "原草稿及有效要求") CreativeBriefSnapshotDTO brief,
        @Schema(description = "已采用来源，零来源为空") CreativeSourceSnapshotDTO source,
        @Schema(description = "已核对平台规则，通用为空") CreativeFrozenInputDTO.PlatformSnapshot platform,
        @Schema(description = "已核对的无秘密托管策略；自带模型为空") ManagedModelPolicySnapshotDTO policy,
        @Schema(description = "已核对的自带模型身份；托管为空") ModelSelectionPreviewDTO workspaceModel) {
    public ContentProductionInputContextDTO(WorkspaceRequestContext context, CreativeBriefSnapshotDTO brief,
            CreativeSourceSnapshotDTO source, CreativeFrozenInputDTO.PlatformSnapshot platform, ManagedModelPolicySnapshotDTO policy) {
        this(context, brief, source, platform, policy, null);
    }
    @Override public String toString() { return "ContentProductionInputContextDTO[briefId=" + brief.briefId() + "]"; }
}
