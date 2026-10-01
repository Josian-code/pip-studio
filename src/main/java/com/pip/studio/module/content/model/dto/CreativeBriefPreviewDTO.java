package com.pip.studio.module.content.model.dto;

import com.pip.studio.common.enums.CreativeBriefIssueEnum;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 草稿阶段的解释结果，既不代表完整输入冻结，也不是生成/发布授权。 */
public record CreativeBriefPreviewDTO(
        @Schema(description = "规范化后的输入") CreativeBriefInputDTO input,
        @Schema(description = "服务器采用的画像，通用模式为空") AccountProfileSnapshotDTO accountProfile,
        @Schema(description = "本次有效条件及来源") CreativeRequirementMergeDTO requirements,
        @Schema(description = "待解决问题，含模型策略、来源读取和冻结缺口") List<CreativeBriefIssueEnum> issues,
        @Schema(description = "草稿本地必填与字面检查是否通过，不包含平台/模型/来源预检") boolean inputComplete,
        @Schema(description = "可变草稿不是生成许可，此处始终 false；冻结与生成启动由独立流程处理") boolean generationReady) {
}
