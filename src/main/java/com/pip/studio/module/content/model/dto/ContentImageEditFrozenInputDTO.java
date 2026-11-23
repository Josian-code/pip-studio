package com.pip.studio.module.content.model.dto;

import com.pip.studio.module.ai.model.dto.ManagedImageStepInputDTO;
import com.pip.studio.module.ai.model.dto.WorkspaceImageStepInputDTO;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;

/** 单图冻结版本1保留原托管恢复，版本2使用原空间图片配置；完整内容不得放入任务载荷。 */
public record ContentImageEditFrozenInputDTO(int schemaVersion, Long workspaceId, Long contentItemId,
        Long baseBodyId, Long baseItemVersion, Long baseBodyVersion, String baseBodyHash,
        ContentDocumentDTO document, ContentImageEditTargetDTO target, String prompt,
        Integer widthPx, Integer heightPx, boolean useSourceAsReference,
        ManagedImageStepInputDTO imageInput, String imageInputHash, BigDecimal maximumQuotaUnits,
        @JsonInclude(JsonInclude.Include.NON_NULL) WorkspaceImageStepInputDTO workspaceImageInput) {

    public ContentImageEditFrozenInputDTO(int schemaVersion, Long workspaceId, Long contentItemId,
            Long baseBodyId, Long baseItemVersion, Long baseBodyVersion, String baseBodyHash,
            ContentDocumentDTO document, ContentImageEditTargetDTO target, String prompt,
            Integer widthPx, Integer heightPx, boolean useSourceAsReference,
            ManagedImageStepInputDTO imageInput, String imageInputHash, BigDecimal maximumQuotaUnits) {
        this(schemaVersion, workspaceId, contentItemId, baseBodyId, baseItemVersion, baseBodyVersion, baseBodyHash,
                document, target, prompt, widthPx, heightPx, useSourceAsReference, imageInput, imageInputHash,
                maximumQuotaUnits, null);
    }

    /** 仅由严格读回校验过的输入判断原执行来源，不跟随当前默认改变。 */
    public boolean usesWorkspaceModel() { return schemaVersion == 2; }

    @Override
    public String toString() {
        return "ContentImageEditFrozenInputDTO[contentItemId=" + contentItemId + ", baseBodyId=" + baseBodyId + "]";
    }
}
