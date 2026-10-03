package com.pip.studio.module.admin.model.dto;

import com.pip.studio.common.enums.AdminPermissionEnum;
import java.util.List;

/**
 * 指定授权对象的有限职责快照。
 *
 * @param userId 明确用户 ID
 * @param name 当前可展示名称
 * @param active 当前身份有效性
 * @param grants 六项职责，缺记录显式返回空 ID/CAS
 */
public record AdminPermissionSubjectDTO(Long userId, String name, boolean active, List<GrantDTO> grants) {
    /** deleted 记录仅展示不可维护，不作为无记录或有效授权。 */
    public record GrantDTO(AdminPermissionEnum permission, Long grantId, Long version, boolean enabled, boolean deleted) {}
}
