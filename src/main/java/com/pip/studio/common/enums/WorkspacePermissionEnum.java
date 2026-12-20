package com.pip.studio.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 工作空间业务权限；全局后台权限不由租户角色授予。
 */
@Getter
@RequiredArgsConstructor
public enum WorkspacePermissionEnum {
    WORKSPACE_MANAGE("workspace.manage", "管理空间成员"),
    ACCOUNT_READ("account.read", "读取账号"),
    ACCOUNT_MANAGE("account.manage", "管理账号"),
    CONTENT_READ("content.read", "读取作品"),
    CONTENT_WRITE("content.write", "创作与编辑作品"),
    MATERIAL_READ("material.read", "读取素材"),
    MATERIAL_WRITE("material.write", "管理素材"),
    PUBLISH_READ("publish.read", "读取发送记录"),
    PUBLISH_WRITE("publish.write", "确认并发送作品"),
    OPERATION_READ("operation.read", "查看运营复盘"),
    OPERATION_WRITE("operation.write", "登记运营数据和保存复盘"),
    EXECUTION_READ("execution.read", "读取任务");

    /** 稳定权限码。 */
    private final String value;
    /** 权限中文说明。 */
    private final String desc;
}
