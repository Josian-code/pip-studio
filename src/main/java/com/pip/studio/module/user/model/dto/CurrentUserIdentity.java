package com.pip.studio.module.user.model.dto;

/**
 * 当前请求用户身份快照。
 *
 * @param userId              当前用户 ID
 * @param name                当前用户名称
 * @param role                当前用户角色
 */
public record CurrentUserIdentity(Long userId, String name, String role) {

    public CurrentUserIdentity(Long userId, String name, String role, Boolean ignoredLegacyFlag) {
        this(userId, name, role);
    }
}
