package com.pip.studio.module.admin.model.dto;

import com.pip.studio.common.enums.AdminPermissionEnum;
import jakarta.validation.constraints.*;

/**
 * 冻结的授权变更，名字只作当时展示，目标以不可替换的用户 ID 标识。
 *
 * @param schemaVersion 固定为 1
 * @param subjectUserId 被授予/撤销人
 * @param subjectName 准备时显示名
 * @param permission 明确社交平台职责
 * @param grantId 原记录 ID，不存在为 null
 * @param expectedVersion 原 CAS，不存在为 null
 * @param previousEnabled 原显式启用标记
 * @param enabled 目标标记
 * @param reason 原变更原因
 */
public record AdminPermissionChangeDTO(
        @Min(1) @Max(1) int schemaVersion,
        @NotNull @Positive Long subjectUserId,
        @NotNull @Size(max = 256) String subjectName,
        @NotNull AdminPermissionEnum permission,
        @Positive Long grantId,
        @PositiveOrZero Long expectedVersion,
        boolean previousEnabled,
        boolean enabled,
        @NotBlank @Size(max = 500) String reason
) {}
