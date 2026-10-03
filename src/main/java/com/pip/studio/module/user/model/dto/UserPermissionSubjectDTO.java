package com.pip.studio.module.user.model.dto;

/**
 * 授权维护所需最小对象身份，不包含登录凭据、联系方式或 Workspace。
 *
 * @param userId 用户 ID
 * @param name 当前显示名；删除后为空
 * @param active 实际有效状态，停用/删除对象只能撤销职责
 */
public record UserPermissionSubjectDTO(Long userId, String name, boolean active) {}
