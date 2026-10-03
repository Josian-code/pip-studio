package com.pip.studio.module.admin.model.vo;

import com.pip.studio.module.admin.model.dto.AdminPermissionSnapshotDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 管理台功能可见性快照，后端每次动作仍独立复核。 */
public record AdminPermissionSnapshotVO(
        @Schema(description = "当前用户 ID，十进制字符串") String userId,
        @Schema(description = "当前显式授予的权限，不包含 Workspace 权限") List<PermissionVO> permissions
) {
    /** 治理职责名称不意味着对应生产功能已经开放。 */
    public record PermissionVO(
            @Schema(description = "稳定权限码") String key,
            @Schema(description = "中文职责说明") String name
    ) {}

    /** 只转换明确身份快照，不导出授予原因或其他人员。 */
    public static AdminPermissionSnapshotVO from(AdminPermissionSnapshotDTO value) {
        return new AdminPermissionSnapshotVO(value.userId().toString(), value.permissions().stream()
                .map(permission -> new PermissionVO(permission.getValue(), permission.getDesc())).toList());
    }
}
