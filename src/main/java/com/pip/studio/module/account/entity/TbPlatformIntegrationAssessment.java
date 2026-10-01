package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 一份原件在明确规则下的追加式独立核对意见；不改变平台规则状态。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_platform_integration_assessment")
public class TbPlatformIntegrationAssessment extends BaseEntity {
    @TableField("f_workspace_id") private Long workspaceId;
    @TableField("f_scene_key") private String sceneKey;
    @TableField("f_rule_bundle_id") private Long ruleBundleId;
    @TableField("f_rule_hash") private String ruleHash;
    @TableField("f_rule_version") private Long ruleVersion;
    @TableField("f_scene_version") private Long sceneVersion;
    @TableField("f_submission_id") private Long submissionId;
    @TableField("f_observation_run_id") private Long observationRunId;
    @TableField("f_attempt_id") private Long attemptId;
    @TableField("f_artifact_id") private Long artifactId;
    @TableField("f_artifact_sha256") private String artifactSha256;
    @TableField("f_scope") private String scope;
    @TableField("f_decision") private String decision;
    @TableField("f_reason") private String reason;
    @TableField("f_request_id") private String requestId;
    @TableField("f_input_hash") private String inputHash;
    @TableField("f_create_user_id") private Long createUserId;
}
