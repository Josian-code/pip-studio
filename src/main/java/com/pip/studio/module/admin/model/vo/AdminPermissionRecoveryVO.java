package com.pip.studio.module.admin.model.vo;

import com.pip.studio.module.admin.model.dto.AdminPermissionOperationDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 未查到只说明本次未观察到提交，不证明另一个在途事务已经失败。 */
public record AdminPermissionRecoveryVO(
        @Schema(description = "是否观察到原准备的持久化记录，不等于授权已成功") boolean observed,
        @Schema(description = "原操作，未观察到时为 null") AdminPermissionOperationVO operation
) {
    /** 转换原请求定位结果，不自动重试。 */
    public static AdminPermissionRecoveryVO from(AdminPermissionOperationDTO value) {
        return new AdminPermissionRecoveryVO(value != null, value == null ? null : AdminPermissionOperationVO.from(value));
    }
}
