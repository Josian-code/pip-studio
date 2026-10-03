package com.pip.studio.module.admin.model.dto;

import com.pip.studio.module.execution.model.dto.AdminPermissionCommandDTO;

/**
 * 授权维护响应，历史结果与当前职责查询分开。
 *
 * @param command 原命令状态
 * @param change 原冻结变更
 * @param result 原成功结果，未成功为空
 */
public record AdminPermissionOperationDTO(AdminPermissionCommandDTO command, AdminPermissionChangeDTO change,
        AdminPermissionChangeResultDTO result) {}
