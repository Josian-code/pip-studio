package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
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

    @Schema(description = "外部平台账号 ID")
    @TableField("f_external_account_id")
    private String externalAccountId;

    @Schema(description = "默认作者署名")
    @TableField("f_author_name")
    private String authorName;

    @Schema(description = "授权状态")
    @TableField("f_auth_status")
    private String authStatus;

    @Schema(description = "凭据引用标识")
    @TableField("f_credential_ref")
    private String credentialRef;

    @Schema(description = "最近授权时间")
    @TableField("f_last_auth_time")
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
