package com.pip.studio.module.publish.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 批次成员只保存意向和后续事实引用；准备时不创建 claim 或冒充发布包。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_publish_plan_target")
public class TbPublishPlanTarget extends BaseEntity {
    @TableField("f_workspace_id") @Schema(description = "所属空间")
    private Long workspaceId;
    @TableField("f_plan_id") @Schema(description = "所属批次")
    private Long planId;
    @TableField("f_platform_key") @Schema(description = "真实平台身份，同批次永久唯一")
    private String platformKey;
    @TableField("f_platform_account_id") @Schema(description = "明确账号，不读取激活偏好")
    private Long platformAccountId;
    @TableField("f_identity_version") @Schema(description = "准备时账号身份版本，不是授权证明")
    private Integer identityVersion;
    @TableField("f_scene_key") @Schema(description = "明确交付场景")
    private String sceneKey;
    @TableField("f_scene_version") @Schema(description = "准备时场景 CAS，后续准备包必须复查")
    private Long sceneVersion;
    @TableField("f_delivery_mode") @Schema(description = "场景交付通道快照")
    private String deliveryMode;
    @TableField("f_delivery_action") @Schema(description = "场景真实动作快照")
    private String deliveryAction;
    @TableField("f_test_grant_id") @Schema(description = "显式选中的受限联调资格；正常发布为空")
    private Long testGrantId;
    @TableField("f_claim_id") @Schema(description = "最终确认取得或复用的占用，准备时为空")
    private Long claimId;
    @TableField("f_publish_package_id") @Schema(description = "后续准备的发布包，建立意向时为空")
    private Long publishPackageId;
    @TableField("f_create_user_id") @Schema(description = "原创建操作者")
    private Long createUserId;
    @TableField("f_update_user_id") @Schema(description = "最近更新操作者")
    private Long updateUserId;
}
