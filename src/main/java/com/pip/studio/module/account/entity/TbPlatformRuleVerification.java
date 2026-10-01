package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/** 原 CAS 证据的独立人工验证决议；本记录不赋予发布或灰度资格。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_platform_rule_verification", autoResultMap = true)
public class TbPlatformRuleVerification extends BaseEntity {
    @TableField("f_workspace_id") private Long workspaceId;
    @TableField("f_scene_key") private String sceneKey;
    @TableField("f_rule_bundle_id") private Long ruleBundleId;
    @TableField("f_rule_hash") private String ruleHash;
    @TableField("f_source_rule_version") private Long sourceRuleVersion;
    @TableField("f_scene_version") private Long sceneVersion;
    @TableField("f_transition_id") private Long transitionId;
    @TableField("f_review_id") private Long reviewId;
    @TableField("f_official_evidence_id") private Long officialEvidenceId;
    @TableField(value = "f_assessment_ids_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String assessmentIdsJson;
    @TableField("f_platform_account_id") private Long platformAccountId;
    @TableField("f_application_hash") private String applicationHash;
    @TableField("f_adapter_key") private String adapterKey;
    @TableField("f_adapter_version") private Integer adapterVersion;
    @TableField("f_provider_status_receipt_id") private Long providerStatusReceiptId;
    @TableField("f_verified_at_utc") private LocalDateTime verifiedAtUtc;
    @TableField("f_valid_until_utc") private LocalDateTime validUntilUtc;
    @TableField("f_scope_note") private String scopeNote;
    @TableField("f_reason") private String reason;
    @TableField("f_request_id") private String requestId;
    @TableField("f_input_hash") private String inputHash;
    @TableField("f_create_user_id") private Long createUserId;
}
