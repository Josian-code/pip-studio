package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Workspace 凭据表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_workspace_credential")
@Schema(name = "TbWorkspaceCredential", description = "Workspace 凭据表")
public class TbWorkspaceCredential extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "凭据引用标识")
    @TableField("f_credential_ref")
    private String credentialRef;

    @Schema(description = "凭据类型")
    @TableField("f_credential_type")
    private String credentialType;

    @Schema(description = "凭据名称")
    @TableField("f_credential_name")
    private String credentialName;

    @Schema(description = "密文；历史明文只允许显式迁移读取，禁止接口序列化")
    @JsonIgnore
    @ToString.Exclude
    @TableField("f_secret_value")
    private String secretValue;

    @Schema(description = "绑定的平台账号 ID；历史凭据迁移前可空")
    @TableField("f_platform_account_id")
    private Long platformAccountId;

    @Schema(description = "密文协议 legacy_plaintext 或 aes256_gcm_v1")
    @TableField("f_cipher_format")
    private String cipherFormat;

    @Schema(description = "部署密钥版本标识，不是密钥")
    @TableField("f_key_id")
    private String keyId;

    @Schema(description = "最近一次存储迁移或轮换成功的 Command ID")
    @TableField("f_last_maintenance_command_id")
    private Long lastMaintenanceCommandId;

    @Schema(description = "凭据状态")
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
