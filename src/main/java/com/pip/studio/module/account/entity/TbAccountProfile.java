package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 平台账号画像表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_platform_account")
@Schema(name = "TbAccountProfile", description = "平台账号画像表")
public class TbAccountProfile extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "平台账号 ID")
    @TableField("f_platform_account_id")
    private Long platformAccountId;

    @Schema(description = "画像业务版本，实际画像内容或确认来源变化时递增")
    @TableField("f_profile_version")
    private Integer profileVersion;

    @Schema(description = "画像格式版本，独立于数据库 CAS 版本")
    @TableField("f_profile_schema_version")
    private Integer profileSchemaVersion;

    @Schema(description = "画像来源 legacy/userConfirmed")
    @TableField("f_profile_source")
    private String profileSource;

    @Schema(description = "语言标签，可空，不从平台推断受众语言")
    @TableField("f_language_tag")
    private String languageTag;

    @Schema(description = "IP 定位")
    @TableField("f_ip_positioning")
    private String ipPositioning;

    @Schema(description = "领域")
    @TableField("f_domain")
    private String domain;

    @Schema(description = "主题方向 JSON")
    @TableField("f_content_columns_json")
    private String topicsJson;

    @Schema(description = "目标读者")
    @TableField("f_target_audience")
    private String audience;

    @Schema(description = "写作人格")
    @TableField("f_persona")
    private String writingPersona;

    @Schema(description = "写作风格说明")
    @TableField("f_writing_style")
    private String styleProfile;

    @Schema(description = "视觉风格")
    @TableField("f_visual_style")
    private String visualStyle;

    @Schema(description = "表达约束 JSON")
    @TableField("f_constraint_json")
    private String constraintJson;
    @TableField(exist = false)
    private String contentTypesJson;

    @Schema(description = "记录状态")
    @TableField(exist = false)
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
