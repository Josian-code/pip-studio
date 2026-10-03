package com.pip.studio.module.admin.model.dto;

import com.pip.studio.common.enums.AdminPermissionEnum;
import java.util.List;

/**
 * 当前用户的显式管理权限，不承载租户身份，也不能作为后续写请求的授权缓存。
 *
 * @param userId 当前认证用户 ID
 * @param permissions 当前启用且受支持的有限权限
 */
public record AdminPermissionSnapshotDTO(Long userId, List<AdminPermissionEnum> permissions) {}
