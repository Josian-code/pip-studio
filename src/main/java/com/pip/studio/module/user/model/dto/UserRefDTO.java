package com.pip.studio.module.user.model.dto;

import java.time.LocalDateTime;

/**
 * 跨模块使用的用户引用快照。
 *
 * @param userId              用户 ID
 * @param name                用户名称
 * @param role                用户角色
 * @param createTime          创建时间
 */
public record UserRefDTO(Long userId, String name, String role, LocalDateTime createTime) {

    public UserRefDTO(Long userId, String name, String role) {
        this(userId, name, role, (LocalDateTime) null);
    }

    public UserRefDTO(Long userId, String name, String role, Boolean ignoredLegacyFlag) {
        this(userId, name, role, (LocalDateTime) null);
    }
}
