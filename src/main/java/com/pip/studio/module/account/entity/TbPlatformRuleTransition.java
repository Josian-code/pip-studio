package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 规则生命周期的一次不可变转移快照；原材料仍绑定转移前的 CAS。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_platform_rule_transition")
public class TbPlatformRuleTransition extends BaseEntity {
    @TableField("f_workspace_id") private Long workspaceId;
    @TableField("f_scene_key") private String sceneKey;
    @TableField("f_rule_bundle_id") private Long ruleBundleId;
    @TableField("f_rule_hash") private String ruleHash;
    @TableField("f_scene_version") private Long sceneVersion;
    @TableField("f_rule_version_before") private Long ruleVersionBefore;
    @TableField("f_rule_version_after") private Long ruleVersionAfter;
    @TableField("f_before_status") private String beforeStatus;
    @TableField("f_after_status") private String afterStatus;
    @TableField("f_review_id") private Long reviewId;
    @TableField("f_production_approval_id") private Long productionApprovalId;
    @TableField("f_editor_user_id") private Long editorUserId;
    @TableField("f_request_id") private String requestId;
    @TableField("f_input_hash") private String inputHash;
    @TableField("f_reason") private String reason;
    @TableField("f_create_user_id") private Long createUserId;
}
