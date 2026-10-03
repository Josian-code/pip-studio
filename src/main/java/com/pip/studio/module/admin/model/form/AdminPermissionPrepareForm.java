package com.pip.studio.module.admin.model.form;

import com.pip.studio.common.enums.AdminPermissionEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

/** 每次仅变更一个人的一项职责；没有任意角色、权限字符串或批量授权入口。 */
public record AdminPermissionPrepareForm(
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
        @Schema(description = "原操作者的永久请求键，小写 UUID") String requestId,
        @NotNull @Positive @Schema(description = "明确目标用户 ID，不得是操作者自己") Long subjectUserId,
        @NotNull @Schema(description = "六项社交平台职责之一，不接受授权管理自身") AdminPermissionEnum permission,
        @NotNull @Schema(description = "目标状态；false 表示撤销") Boolean enabled,
        @PositiveOrZero @Schema(description = "原职责 CAS；明确不存在时为 null") Long expectedVersion,
        @NotBlank @Size(max = 500) @Schema(description = "变更原因，不含秘密或私人原文") String reason
) {}
