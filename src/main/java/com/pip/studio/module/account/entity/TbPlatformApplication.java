package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 全局平台接入应用；不保存 Secret，只保存受控凭据引用和协议策略。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_platform_application")
@Schema(name = "TbPlatformApplication", description = "平台接入应用")
public class TbPlatformApplication extends BaseEntity {
    @TableField("f_platform_key")
    private String platformKey;
    @TableField("f_application_key")
    private String applicationKey;
    @TableField("f_application_name")
    private String applicationName;
    @TableField("f_credential_ref")
    private String credentialRef;
    @TableField("f_auth_type")
    private String authType;
    @TableField("f_scopes_json")
    private String scopesJson;
    @TableField("f_callback_policy")
    private String callbackPolicy;
    @TableField("f_token_refresh_policy")
    private String tokenRefreshPolicy;
    @TableField("f_revoke_policy")
    private String revokePolicy;
    @TableField("f_external_identity_mapping_json")
    private String externalIdentityMappingJson;
    @TableField("f_app_version")
    private String appVersion;
    @TableField("f_status")
    private String status;
    @TableField("f_disabled_reason")
    private String disabledReason;
    @TableField("f_create_user_id")
    private Long createUserId;
    @TableField("f_update_user_id")
    private Long updateUserId;
}
