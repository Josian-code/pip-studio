package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/** 单场景单账号的灰度批准事实；撤销只变更状态，不删除历史。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_platform_rule_canary")
public class TbPlatformRuleCanary extends BaseEntity {
    @TableField("f_scene_key") private String sceneKey;
    @TableField("f_workspace_id") private Long workspaceId;
    @TableField("f_platform_account_id") private Long platformAccountId;
    @TableField("f_rule_bundle_id") private Long ruleBundleId;
    @TableField("f_rule_hash") private String ruleHash;
    @TableField("f_verification_id") private Long verificationId;
    @TableField("f_test_grant_id") private Long testGrantId;
    @TableField("f_application_hash") private String applicationHash;
    @TableField("f_identity_version") private Integer identityVersion;
    @TableField("f_auth_version") private Integer authVersion;
    @TableField("f_credential_version") private Long credentialVersion;
    @TableField("f_adapter_version") private Integer adapterVersion;
    @TableField("f_valid_until_utc") private LocalDateTime validUntilUtc;
    @TableField("f_scene_version") private Long sceneVersion;
    @TableField("f_status") private String status;
    @TableField("f_request_id") private String requestId;
    @TableField("f_input_hash") private String inputHash;
    @TableField("f_reason") private String reason;
    @TableField("f_create_user_id") private Long createUserId;
    @TableField("f_update_user_id") private Long updateUserId;
}
