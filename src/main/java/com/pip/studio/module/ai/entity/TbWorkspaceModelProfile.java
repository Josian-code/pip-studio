package com.pip.studio.module.ai.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * Workspace 模型配置表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_workspace_model_profile")
@Schema(name = "TbWorkspaceModelProfile", description = "Workspace 模型配置表")
public class TbWorkspaceModelProfile extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "模型配置业务 ID")
    @TableField("f_profile_id")
    private String profileId;

    @Schema(description = "模型配置类型：llm/image/preference")
    @TableField("f_profile_type")
    private String profileType;

    @Schema(description = "模型配置名称")
    @TableField("f_profile_name")
    private String profileName;

    @Schema(description = "供应商或协议")
    @TableField("f_provider")
    private String provider;

    @Schema(description = "模型 Base URL")
    @TableField("f_base_url")
    private String baseUrl;

    @Schema(description = "模型名称")
    @TableField("f_model")
    private String model;

    @Schema(description = "API Key 或密钥引用")
    @TableField("f_api_key")
    private String apiKey;

    @Schema(description = "API Secret 或密钥引用")
    @TableField("f_api_secret")
    private String apiSecret;

    @Schema(description = "是否当前激活配置")
    @TableField("f_is_active")
    private Boolean active;

    @Schema(description = "是否策略阶段文本模型")
    @TableField("f_is_strategy")
    private Boolean strategy;

    @Schema(description = "是否执行阶段文本模型")
    @TableField("f_is_executor")
    private Boolean executor;

    @Schema(description = "配置状态")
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
