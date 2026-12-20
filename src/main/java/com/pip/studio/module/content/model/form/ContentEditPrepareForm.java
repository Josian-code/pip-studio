package com.pip.studio.module.content.model.form;

import com.pip.studio.module.content.model.dto.ContentEditSelectionDTO;
import com.pip.studio.module.content.model.dto.ContentEditTextRangeDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 只接收用户当前已保存工作稿的精确选区，不接受模型步骤或报价。 */
public record ContentEditPrepareForm(
        @NotNull @Positive Long workspaceId,
        @NotNull @Positive Long contentItemId,
        @NotNull @Positive Long contentBodyId,
        @NotNull @PositiveOrZero Long expectedItemVersion,
        @NotNull @PositiveOrZero Long expectedBodyVersion,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") String expectedBodyHash,
        @Size(min = 1, max = 32) List<@NotNull @PositiveOrZero Integer> path,
        @PositiveOrZero Integer startOffset,
        @PositiveOrZero Integer endOffset,
        @NotNull String selectedText,
        @NotBlank String instruction,
        @NotNull @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}") String requestId,
        @Min(1) @Max(2) Integer selectionVersion,
        @Valid ContentEditTextRangeDTO range,
        @Pattern(regexp = "replace|insertAfter") String operation,
        @Positive Long previousCandidateId) {
    public ContentEditPrepareForm(Long workspaceId, Long contentItemId, Long contentBodyId, Long expectedItemVersion,
            Long expectedBodyVersion, String expectedBodyHash, List<Integer> path, Integer startOffset, Integer endOffset,
            String selectedText, String instruction, String requestId, Integer selectionVersion, ContentEditTextRangeDTO range) {
        this(workspaceId, contentItemId, contentBodyId, expectedItemVersion, expectedBodyVersion, expectedBodyHash,
                path, startOffset, endOffset, selectedText, instruction, requestId, selectionVersion, range, null, null);
    }

    @AssertTrue(message = "替换必须选择原文，光标插入必须明确选择插入操作")
    public boolean isOperationShapeValid() {
        return selectedText != null && ("insertAfter".equals(operation) || !selectedText.isBlank());
    }
    /** 两种选区载荷必须互斥，传入零偏移也不能被视为字段缺省。 */
    @AssertTrue(message = "选区版本与定位字段不匹配")
    public boolean isSelectionShapeValid() {
        if (selectionVersion == null || selectionVersion == 1) {
            return range == null && path != null && startOffset != null && endOffset != null;
        }
        return selectionVersion == 2 && range != null && path == null && startOffset == null && endOffset == null;
    }

    public ContentEditSelectionDTO selection() {
        return new ContentEditSelectionDTO(contentItemId, contentBodyId, expectedItemVersion,
                expectedBodyVersion, expectedBodyHash, path, startOffset, endOffset, selectedText, selectionVersion, range);
    }
}
