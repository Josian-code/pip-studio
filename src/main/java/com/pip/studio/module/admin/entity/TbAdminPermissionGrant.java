package com.pip.studio.module.admin.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 显式全局权限授予事实；不提升用户总角色，不提供任意权限字符串兜底。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_admin_permission_grant")
public class TbAdminPermissionGrant extends BaseEntity {
    @TableField("f_subject_user_id") @Schema(description = "被授予管理职责的用户 ID")
    private Long subjectUserId;
    @TableField("f_permission_key") @Schema(description = "受支持的稳定管理权限码")
    private String permissionKey;
    @TableField("f_enabled") @Schema(description = "显式启用标记，停用即不授予权限")
    private Boolean enabled;
    @TableField("f_reason") @Schema(description = "授予/撤销原因，不得包含秘密")
    private String reason;
    @TableField("f_create_user_id") @Schema(description = "初次授权操作者 ID")
    private Long createUserId;
    @TableField("f_update_user_id") @Schema(description = "最近授权维护操作者 ID")
    private Long updateUserId;
}
