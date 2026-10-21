package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 平台账号表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_platform_account")
@Schema(name = "TbPlatformAccount", description = "平台账号表")
public class TbPlatformAccount extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "平台标识")
    @TableField("f_platform_key")
    private String platformKey;

    @Schema(description = "平台账号名称")
    @TableField("f_account_name")
    private String name;

    @Schema(description = "展示名称")
    @TableField("f_display_name")
    private String displayName;
    @TableField(value = "f_account_url", updateStrategy = FieldStrategy.ALWAYS)
    private String accountUrl;
    @TableField(value = "f_account_type", updateStrategy = FieldStrategy.ALWAYS)
    private String accountType;
    @TableField(value = "f_content_types_json", updateStrategy = FieldStrategy.NEVER)
    private String contentTypesJson;
    @TableField("f_connection_parameters_json")
    private String connectionParametersJson;
    /** 凭据仅由专用 Mapper 投影，普通账号读写不能选取或覆盖整个加密封套。 */
    @com.fasterxml.jackson.annotation.JsonIgnore
    @lombok.ToString.Exclude
    @TableField(value = "f_credential_cipher_json", select = false,
            insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private String credentialCipherJson;

    @Schema(description = "外部平台账号 ID")
    @TableField(value = "f_external_account_id", updateStrategy = FieldStrategy.ALWAYS)
    private String externalAccountId;

    @Schema(description = "身份依据 unknown/userReported/providerVerified")
    @TableField("f_identity_binding")
    private String identityBinding;

    @Schema(description = "身份业务版本，身份或信任依据变化时递增")
    @TableField("f_identity_version")
    private Integer identityVersion;

    @Schema(description = "平台核实的实际账号身份，用户表单不可写入")
    @TableField(value = "f_verified_external_identity", updateStrategy = FieldStrategy.ALWAYS)
    private String verifiedExternalIdentity;

    @Schema(description = "授权业务版本，凭据或授权事实变化时递增")
    @TableField("f_auth_version")
    private Integer authVersion;

    @Schema(description = "已验证授权范围 JSON 数组，不从规则需要的 scope 推导")
    @TableField("f_scopes_json")
    private String scopesJson;

    @Schema(description = "已验证授权有效期，UTC；未知时为空")
    @TableField(value = "f_auth_expires_at", updateStrategy = FieldStrategy.ALWAYS)
    private java.time.LocalDateTime authExpiresAt;

    @Schema(description = "最近一次实际凭据验证时间，UTC，不是授权授予时间")
    @TableField(value = "f_connection_verified_at", updateStrategy = FieldStrategy.ALWAYS)
    private java.time.LocalDateTime connectionVerifiedAt;

    @Schema(description = "本次取得的接口凭据有效截止时间，UTC，不是外部授权有效期")
    @TableField(value = "f_connection_valid_until", updateStrategy = FieldStrategy.ALWAYS)
    private java.time.LocalDateTime connectionValidUntil;

    @Schema(description = "服务端连接策略标识，不是 URL 或秘密")
    @TableField(value = "f_connection_strategy_key", updateStrategy = FieldStrategy.ALWAYS)
    private String connectionStrategyKey;

    @Schema(description = "服务端冻结的无秘密协议绑定，固定平台历史可空")
    @TableField(value = "f_connection_binding_json", updateStrategy = FieldStrategy.ALWAYS)
    private String connectionBindingJson;

    @Schema(description = "默认作者署名")
    @TableField("f_author_name")
    private String authorName;

    @Schema(description = "授权状态")
    @TableField("f_auth_status")
    private String authStatus;

    @Schema(description = "凭据引用标识")
    @TableField(value = "f_credential_ref", updateStrategy = FieldStrategy.ALWAYS)
    private String credentialRef;

    @Schema(description = "最近授权时间")
    @TableField(value = "f_last_auth_time", updateStrategy = FieldStrategy.ALWAYS)
    private java.time.LocalDateTime lastAuthTime;

    @Schema(description = "是否当前激活账号")
    @TableField("f_active")
    private Boolean active;

    @Schema(description = "账号状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "扩展元数据 JSON")
    @TableField("f_meta_json")
    private String metaJson;

    @Schema(description = "创建用户 ID")
    @TableField("f_create_user_id")
    private Long createUserId;

    @Schema(description = "更新用户 ID")
    @TableField("f_update_user_id")
    private Long updateUserId;
}
