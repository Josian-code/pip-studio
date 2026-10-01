package com.pip.studio.module.content.model.dto;

import com.pip.studio.module.ai.model.dto.ManagedImageStepInputDTO;
import java.math.BigDecimal;

/** 单图冻结版本1，与文档及模型步骤版本各自独立；完整内容不得放入任务载荷。 */
public record ContentImageEditFrozenInputDTO(int schemaVersion, Long workspaceId, Long contentItemId,
        Long baseBodyId, Long baseItemVersion, Long baseBodyVersion, String baseBodyHash,
        ContentDocumentDTO document, ContentImageEditTargetDTO target, String prompt,
        Integer widthPx, Integer heightPx, boolean useSourceAsReference,
        ManagedImageStepInputDTO imageInput, String imageInputHash, BigDecimal maximumQuotaUnits) {

    @Override
    public String toString() {
        return "ContentImageEditFrozenInputDTO[contentItemId=" + contentItemId + ", baseBodyId=" + baseBodyId + "]";
    }
}
