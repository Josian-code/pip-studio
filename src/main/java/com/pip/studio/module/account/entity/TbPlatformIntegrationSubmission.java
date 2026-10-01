package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 联调材料提交索引，待独立核对；不保存平台原文或授予规则资格。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_platform_integration_submission")
public class TbPlatformIntegrationSubmission extends BaseEntity {
    @TableField("f_workspace_id") private Long workspaceId;
    @TableField("f_scene_key") private String sceneKey;
    @TableField("f_rule_bundle_id") private Long ruleBundleId;
    @TableField("f_rule_hash") private String ruleHash;
    @TableField("f_rule_version") private Long ruleVersion;
    @TableField("f_scene_version") private Long sceneVersion;
    @TableField("f_observation_run_id") private Long observationRunId;
    @TableField("f_observation_type") private String observationType;
    @TableField("f_attempt_id") private Long attemptId;
    @TableField("f_platform_account_id") private Long platformAccountId;
    @TableField("f_test_grant_id") private Long testGrantId;
    @TableField("f_adapter_key") private String adapterKey;
    @TableField("f_adapter_version") private Integer adapterVersion;
    @TableField("f_source_kind") private String sourceKind;
    @TableField("f_reported_outcome") private String reportedOutcome;
    @TableField("f_artifact_sha256") private String artifactSha256;
    @TableField("f_artifact_reference") private String artifactReference;
    @TableField("f_application_hash") private String applicationHash;
    @TableField("f_device_scope") private String deviceScope;
    @TableField("f_observed_at_utc") private java.time.LocalDateTime observedAtUtc;
    @TableField("f_scope_note") private String scopeNote;
    @TableField("f_request_id") private String requestId;
    @TableField("f_input_hash") private String inputHash;
    @TableField("f_create_user_id") private Long createUserId;
}
