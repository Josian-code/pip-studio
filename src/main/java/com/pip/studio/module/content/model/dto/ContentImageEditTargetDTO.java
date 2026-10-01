package com.pip.studio.module.content.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.common.enums.ContentImageEditOperationEnum;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 不可变的精确单图位置，未使用的定位字段必须缺省。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ContentImageEditTargetDTO(
        @NotNull ContentImageEditOperationEnum operation,
        @NotNull ContentMediaRoleEnum role,
        @PositiveOrZero Integer mediaIndex,
        @Size(min = 1, max = 32) List<@NotNull @PositiveOrZero Integer> nodePath,
        @Min(-1) Integer afterBlockIndex,
        @Positive Long sourceAssetId) {

    public ContentImageEditTargetDTO {
        nodePath = nodePath == null ? null : Collections.unmodifiableList(new ArrayList<>(nodePath));
    }

    /** 不把派生校验属性写入冻结JSON，互斥字段含传入零值也视为已传。 */
    @AssertTrue(message = "图片操作与位置字段不匹配")
    @JsonIgnore
    public boolean isShapeValid() {
        if (operation == null) return false;
        return switch (operation) {
            case APPEND_GALLERY -> role == ContentMediaRoleEnum.GALLERY && mediaIndex == null
                    && nodePath == null && afterBlockIndex == null && sourceAssetId == null;
            case REPLACE_GALLERY -> role == ContentMediaRoleEnum.GALLERY && mediaIndex != null
                    && sourceAssetId != null && nodePath == null && afterBlockIndex == null;
            case SET_COVER -> role == ContentMediaRoleEnum.COVER && mediaIndex == null
                    && nodePath == null && afterBlockIndex == null;
            case INSERT_INLINE -> role == ContentMediaRoleEnum.INLINE && afterBlockIndex != null
                    && mediaIndex == null && nodePath == null && sourceAssetId == null;
            case REPLACE_INLINE -> role == ContentMediaRoleEnum.INLINE && nodePath != null
                    && sourceAssetId != null && mediaIndex == null && afterBlockIndex == null;
            case CROP -> (role == ContentMediaRoleEnum.GALLERY && mediaIndex != null
                    || role == ContentMediaRoleEnum.COVER && mediaIndex == null
                    || role == ContentMediaRoleEnum.INLINE && nodePath != null)
                    && sourceAssetId != null
                    && (role == ContentMediaRoleEnum.INLINE ? nodePath != null : nodePath == null)
                    && mediaIndex == (role == ContentMediaRoleEnum.GALLERY ? mediaIndex : null)
                    && afterBlockIndex == null;
        };
    }
}
