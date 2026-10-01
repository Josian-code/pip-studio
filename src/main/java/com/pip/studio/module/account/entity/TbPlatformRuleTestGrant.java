package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/** 独立评审者为明确空间、账号及规则快照签发的短期联调资格；不能直接发稿。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_platform_rule_test_grant", autoResultMap = true)
public class TbPlatformRuleTestGrant extends BaseEntity {
    @TableField("f_workspace_id") private Long workspaceId;
    @TableField("f_platform_account_id") private Long platformAccountId;
    @TableField("f_operator_user_id") private Long operatorUserId;
    @TableField("f_platform_key") private String platformKey;
    @TableField("f_scene_key") private String sceneKey;
    @TableField("f_scene_version") private Long sceneVersion;
    @TableField("f_rule_bundle_id") private Long ruleBundleId;
    @TableField("f_rule_version") private Long ruleVersion;
    @TableField("f_rule_hash") private String ruleHash;
    @TableField("f_adapter_key") private String adapterKey;
    @TableField("f_delivery_action") private String deliveryAction;
    @TableField("f_identity_version") private Integer identityVersion;
    @TableField("f_auth_version") private Integer authVersion;
    @TableField("f_credential_version") private Long credentialVersion;
    @TableField("f_connection_strategy_key") private String connectionStrategyKey;
    /** 签发时原协议目标快照，撤销及后续规则变化不得覆盖。 */
    @TableField("f_protocol_binding_snapshot_json") private String protocolBindingSnapshotJson;
    @TableField(value = "f_authorized_scopes_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String authorizedScopesJson;
    @TableField("f_external_identity_hash") private String externalIdentityHash;
    @TableField("f_auth_expires_at") private LocalDateTime authExpiresAt;
    @TableField("f_valid_until") private LocalDateTime validUntil;
    @TableField("f_status") private String status;
    @TableField("f_request_id") private String requestId;
    @TableField("f_input_hash") private String inputHash;
    @TableField("f_create_user_id") private Long createUserId;
    @TableField("f_update_user_id") private Long updateUserId;
}
