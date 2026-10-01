package com.pip.studio.module.content.model.dto;

import com.pip.studio.common.enums.QuotaStepStatusEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 真实模型/资产产生的完整候选值；不表示候选已保存或公共预算已收尾。 */
public record ContentProductionResultDTO(
        @Schema(description = "完整候选文档，不是局部补丁") ContentDocumentDTO document,
        @Schema(description = "实际来源思路") List<CreativeArticleOutputDTO.SourceThinking> sourceThinking,
        @Schema(description = "实际待核实事项") List<String> verificationNotes,
        @Schema(description = "原账本计量状态，部分成功不改为全部结算") QuotaStepStatusEnum meteringStatus,
        @Schema(description = "是否仅产出了连续成功前缀") boolean partial,
        @Schema(description = "原 Job 产物类型") String artifactType,
        @Schema(description = "脱敏产物名称") String artifactName,
        @Schema(description = "沿用的完成显示文案") String completionMessage,
        @Schema(description = "已验证与原冻结文字一致的正文引用；历史输出为空")
        List<CreativeFactReferenceDTO> factReferences) {
    public ContentProductionResultDTO(ContentDocumentDTO document,
            List<CreativeArticleOutputDTO.SourceThinking> sourceThinking, List<String> verificationNotes,
            QuotaStepStatusEnum meteringStatus, boolean partial, String artifactType, String artifactName,
            String completionMessage) {
        this(document, sourceThinking, verificationNotes, meteringStatus, partial, artifactType, artifactName,
                completionMessage, null);
    }
    public ContentProductionResultDTO {
        sourceThinking = List.copyOf(sourceThinking);
        verificationNotes = List.copyOf(verificationNotes);
        factReferences = factReferences == null ? null : List.copyOf(factReferences);
    }
    @Override public String toString() { return "ContentProductionResultDTO[partial=" + partial + "]"; }
}
