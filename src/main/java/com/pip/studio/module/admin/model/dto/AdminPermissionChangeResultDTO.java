package com.pip.studio.module.admin.model.dto;

import com.pip.studio.common.enums.AdminPermissionEnum;
import jakarta.validation.constraints.*;

/**
 * 原授权命令的不可变成功结果，不是权限当前状态。
 *
 * @param grantId 原写入记录
 * @param subjectUserId 原目标
 * @param permission 原职责
 * @param enabled 原写入启用标记
 * @param version 原写入结果 CAS
 */
public record AdminPermissionChangeResultDTO(
        @NotNull @Positive Long grantId, @NotNull @Positive Long subjectUserId,
        @NotNull AdminPermissionEnum permission, boolean enabled, @NotNull @PositiveOrZero Long version
) {}
