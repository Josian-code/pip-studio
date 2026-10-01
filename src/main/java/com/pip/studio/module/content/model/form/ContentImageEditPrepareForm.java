package com.pip.studio.module.content.model.form;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.pip.studio.common.enums.ContentImageEditOperationEnum;
import com.pip.studio.module.content.model.dto.ContentImageEditSelectionDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditTargetDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 用户已保存的精确原稿和单图意图；不接收策略ID、价格、秘密或冻结模型输入。 */
public record ContentImageEditPrepareForm(
        @NotNull @Positive Long workspaceId,
        @NotNull @Positive Long contentItemId,
        @NotNull @Positive Long contentBodyId,
        @NotNull @PositiveOrZero Long expectedItemVersion,
        @NotNull @PositiveOrZero Long expectedBodyVersion,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String expectedBodyHash,
        @NotNull @Valid ContentImageEditTargetDTO target,
        @NotBlank @Size(max = 200000) String prompt,
        @NotNull @Positive @Max(16000000) Integer widthPx,
        @NotNull @Positive @Max(16000000) Integer heightPx,
        @NotNull Boolean useSourceAsReference,
        @NotNull @Pattern(regexp = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}") String requestId) {

    /** 参考图必须显式开启且来自这次被替换的位置，新增位置不暗启参考价格。 */
    @AssertTrue(message = "参考图只能使用本次替换位置的原图")
    @JsonIgnore
    public boolean isReferenceShapeValid() {
        return !Boolean.TRUE.equals(useSourceAsReference) || target != null && target.sourceAssetId() != null
                && (target.operation() == ContentImageEditOperationEnum.REPLACE_GALLERY
                    || target.operation() == ContentImageEditOperationEnum.REPLACE_INLINE
                    || target.operation() == ContentImageEditOperationEnum.SET_COVER);
    }

    /** 只提取作品Owner所需基线，HTTP空间仍由Controller解析的context复核。 */
    public ContentImageEditSelectionDTO selection() {
        return new ContentImageEditSelectionDTO(contentItemId, contentBodyId,
                expectedItemVersion, expectedBodyVersion, expectedBodyHash, target);
    }
}
