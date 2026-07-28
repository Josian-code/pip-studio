package com.pip.studio.module.workspace.model.dto;

import java.time.LocalDateTime;

/**
 * 跨模块使用的工作空间成员引用快照。
 *
 * @param workspaceMemberId 成员关系 ID
 * @param workspaceId       工作空间 ID
 * @param userId            用户 ID
 * @param role              成员角色
 * @param status            成员状态
 * @param joinedTime        加入时间
 */
public record WorkspaceMemberRefDTO(
        Long workspaceMemberId,
        Long workspaceId,
        Long userId,
        String role,
        String status,
        LocalDateTime joinedTime
) {
}
