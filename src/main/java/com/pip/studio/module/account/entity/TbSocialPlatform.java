package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 全局发布平台目录，与灵感来源平台目录分离。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_social_platform")
public class TbSocialPlatform extends BaseEntity {
    @TableField("f_platform_key") @Schema(description = "真实平台稳定标识")
    private String platformKey;
    @TableField("f_name") @Schema(description = "平台显示名称")
    private String name;
    @TableField("f_status") @Schema(description = "目录状态 active/disabled")
    private String status;
    @TableField("f_allow_add_account") @Schema(description = "是否允许新增账号记录")
    private Boolean allowAddAccount;
    @TableField("f_allow_prepare") @Schema(description = "是否允许准备发布包，不代表具备适配器")
    private Boolean allowPrepare;
    @TableField("f_allow_submit") @Schema(description = "是否允许对外提交，提交前必须再次复核")
    private Boolean allowSubmit;
    @TableField("f_create_user_id") @Schema(description = "创建管理员")
    private Long createUserId;
    @TableField("f_update_user_id") @Schema(description = "更新管理员")
    private Long updateUserId;
}
