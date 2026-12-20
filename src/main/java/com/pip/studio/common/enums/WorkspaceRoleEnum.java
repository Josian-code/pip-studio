package com.pip.studio.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static com.pip.studio.common.enums.WorkspacePermissionEnum.*;

/**
 * 工作空间角色与最小权限集；未知角色不授予权限。
 */
@Getter
@RequiredArgsConstructor
public enum WorkspaceRoleEnum {
    OWNER("owner", "所有者", List.of(WorkspacePermissionEnum.values())),
    ADMIN("admin", "空间管理员", List.of(WorkspacePermissionEnum.values())),
    EDITOR("editor", "内容编辑", List.of(ACCOUNT_READ, CONTENT_READ, CONTENT_WRITE,
            MATERIAL_READ, MATERIAL_WRITE, PUBLISH_READ, EXECUTION_READ, OPERATION_READ)),
    OPERATOR("operator", "运营成员", List.of(ACCOUNT_READ, CONTENT_READ, MATERIAL_READ,
            PUBLISH_READ, PUBLISH_WRITE, EXECUTION_READ, OPERATION_READ, OPERATION_WRITE)),
    VIEWER("viewer", "只读成员", List.of(ACCOUNT_READ, CONTENT_READ, MATERIAL_READ,
            PUBLISH_READ, EXECUTION_READ, OPERATION_READ));

    /** 持久化角色码。 */
    private final String value;
    /** 角色中文说明。 */
    private final String desc;
    /** 角色允许执行的权限，不含全局管理员能力。 */
    private final List<WorkspacePermissionEnum> permissions;

    /**
     * 严格解析持久化角色，不把缺失或未知值视为所有者。
     *
     * @param value 持久化角色码
     * @return 已知角色或空值
     */
    public static Optional<WorkspaceRoleEnum> fromValue(String value) {
        return Arrays.stream(values()).filter(role -> role.value.equals(value)).findFirst();
    }
}
