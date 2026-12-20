package com.pip.studio.module.content.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.module.ai.model.dto.ManagedTextStepInputDTO;
import com.pip.studio.module.ai.model.dto.WorkspaceTextStepInputDTO;

import java.math.BigDecimal;
import java.util.List;

/** 编辑任务的原样冻结输入；工作稿后续修改不改变选区或原稿。 */
public record ContentEditFrozenInputDTO(
        int schemaVersion,
        Long workspaceId,
        Long contentItemId,
        Long baseBodyId,
        Long baseItemVersion,
        Long baseBodyVersion,
        String baseBodyHash,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<Integer> path,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer startOffset,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer endOffset,
        String selectedText,
        String instruction,
        ContentDocumentDTO document,
        ManagedTextStepInputDTO textInput,
        String textInputHash,
        BigDecimal maximumQuotaUnits,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer selectionVersion,
        @JsonInclude(JsonInclude.Include.NON_NULL) ContentEditTextRangeDTO range,
        @JsonInclude(JsonInclude.Include.NON_NULL) WorkspaceTextStepInputDTO workspaceInput,
        @JsonInclude(JsonInclude.Include.NON_NULL) String operation) {

    public ContentEditFrozenInputDTO(int schemaVersion, Long workspaceId, Long contentItemId, Long baseBodyId,
            Long baseItemVersion, Long baseBodyVersion, String baseBodyHash, List<Integer> path, Integer startOffset,
            Integer endOffset, String selectedText, String instruction, ContentDocumentDTO document,
            ManagedTextStepInputDTO textInput, String textInputHash, BigDecimal maximumQuotaUnits,
            Integer selectionVersion, ContentEditTextRangeDTO range) {
        this(schemaVersion, workspaceId, contentItemId, baseBodyId, baseItemVersion, baseBodyVersion, baseBodyHash,
                path, startOffset, endOffset, selectedText, instruction, document, textInput, textInputHash,
                maximumQuotaUnits, selectionVersion, range, null, null);
    }

    /** 原 schema 1/2 编码不增加新空字段，保留原单节点输入的摘要。 */
    public ContentEditFrozenInputDTO(int schemaVersion, Long workspaceId, Long contentItemId, Long baseBodyId,
            Long baseItemVersion, Long baseBodyVersion, String baseBodyHash, List<Integer> path, int startOffset,
            int endOffset, String selectedText, String instruction, ContentDocumentDTO document,
            ManagedTextStepInputDTO textInput, String textInputHash, BigDecimal maximumQuotaUnits) {
        this(schemaVersion, workspaceId, contentItemId, baseBodyId, baseItemVersion, baseBodyVersion, baseBodyHash,
                path, startOffset, endOffset, selectedText, instruction, document, textInput, textInputHash,
                maximumQuotaUnits, null, null);
    }

    /** 只有冻结了模型步骤与费用的两个已知版本可进入收费执行。 */
    @JsonIgnore
    public boolean executable() {
        return schemaVersion == 2 || schemaVersion == 3 || schemaVersion == 4;
    }

    /** 指定设备文本候选只包含原稿与选区，不能送入平台模型或作为平台报价。 */
    @JsonIgnore
    public boolean deviceEdit() {
        return schemaVersion == 5 && textInput == null && workspaceInput == null && operation == null
                && textInputHash == null && maximumQuotaUnits == null;
    }

    /** 从原冻结输入还原精确选区，不能在当前稿上重新推断路径。 */
    @JsonIgnore
    public ContentEditSelectionDTO selection() {
        return new ContentEditSelectionDTO(contentItemId, baseBodyId, baseItemVersion, baseBodyVersion,
                baseBodyHash, path, startOffset, endOffset, selectedText, selectionVersion, range);
    }
    public ContentEditFrozenInputDTO {
        path = path == null ? null : List.copyOf(path);
    }

    @Override
    public String toString() {
        return "ContentEditFrozenInputDTO[contentItemId=" + contentItemId + ", baseBodyId=" + baseBodyId + "]";
    }
}
