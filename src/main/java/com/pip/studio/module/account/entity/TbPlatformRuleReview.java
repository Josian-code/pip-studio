package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 追加式人工评审意见；推荐不代表验证完成或规则生效。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_platform_rule_review", autoResultMap = true)
public class TbPlatformRuleReview extends BaseEntity {
    @TableField("f_workspace_id") private Long workspaceId;
    @TableField("f_scene_key") private String sceneKey;
    @TableField("f_rule_bundle_id") private Long ruleBundleId;
    @TableField("f_rule_hash") private String ruleHash;
    @TableField("f_rule_version") private Long ruleVersion;
    @TableField("f_scene_version") private Long sceneVersion;
    @TableField("f_decision") private String decision;
    @TableField("f_offline_run_id") private Long offlineRunId;
    @TableField("f_controlled_receipt_run_id") private Long controlledReceiptRunId;
    @TableField(value = "f_evidence_ids_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String evidenceIdsJson;
    @TableField(value = "f_assessment_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String assessmentJson;
    @TableField("f_reason") private String reason;
    @TableField("f_request_id") private String requestId;
    @TableField("f_input_hash") private String inputHash;
    @TableField("f_create_user_id") private Long createUserId;
}
