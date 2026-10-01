package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/** 正式开放的追加式独立批准；不替代账号授权和单账号验证。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_platform_production_approval")
public class TbPlatformProductionApproval extends BaseEntity {
    @TableField("f_workspace_id") private Long workspaceId;
    @TableField("f_scene_key") private String sceneKey;
    @TableField("f_rule_bundle_id") private Long ruleBundleId;
    @TableField("f_rule_hash") private String ruleHash;
    @TableField("f_rule_version") private Long ruleVersion;
    @TableField("f_scene_version") private Long sceneVersion;
    @TableField("f_verification_id") private Long verificationId;
    @TableField("f_adapter_version") private Integer adapterVersion;
    @TableField("f_artifact_id") private Long artifactId;
    @TableField("f_artifact_hash") private String artifactHash;
    @TableField("f_artifact_uploader_id") private Long artifactUploaderId;
    @TableField("f_account_coverage_note") private String accountCoverageNote;
    @TableField("f_worker_deployment_note") private String workerDeploymentNote;
    @TableField("f_valid_until_utc") private LocalDateTime validUntilUtc;
    @TableField("f_request_id") private String requestId;
    @TableField("f_input_hash") private String inputHash;
    @TableField("f_reason") private String reason;
    @TableField("f_create_user_id") private Long createUserId;
}
