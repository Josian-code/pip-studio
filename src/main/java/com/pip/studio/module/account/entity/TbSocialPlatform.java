package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 全局发布平台目录，与灵感来源平台目录分离。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_social_platform")
public class TbSocialPlatform extends BaseEntity {
    @TableField("f_platform_key") @Schema(description = "真实平台稳定标识")
    private String platformKey;
    @TableField("f_name") @Schema(description = "平台显示名称")
    private String name;
    @TableField("f_official_site") @Schema(description = "平台官网")
    private String officialSite;
    @TableField("f_documentation_url") @Schema(description = "官方开发文档地址")
    private String documentationUrl;
    @TableField("f_service_region") @Schema(description = "服务区域")
    private String serviceRegion;
    @TableField("f_description") @Schema(description = "平台说明")
    private String description;
    @TableField("f_logo_url") @Schema(description = "平台 Logo 地址或对象存储引用")
    private String logoUrl;
    @TableField("f_connection_config_json") @Schema(description = "有类型的账号对接参数定义，不包含秘密或已授权结论")
    private String connectionConfigJson;
    @TableField("f_connection_config_version") @Schema(description = "对接定义独立业务修订")
    private Long connectionConfigVersion;
    @com.fasterxml.jackson.annotation.JsonIgnore
    @lombok.ToString.Exclude
    @TableField(value = "f_publish_config_json", select = false, updateStrategy = FieldStrategy.NEVER)
    private String publishConfigJson;
    @TableField("f_content_types_json") @Schema(description = "登记投放类型，不代表实时发送能力")
    private String contentTypesJson;
    @TableField("f_content_defaults_json") @Schema(description = "有类型的平台创作建议默认")
    private String contentDefaultsJson;
    @TableField("f_sort_order") @Schema(description = "目录排序，默认0")
    private Integer sortOrder;
    @TableField("f_disabled_reason") @Schema(description = "停用原因")
    private String disabledReason;
    @TableField("f_disabled_impact_json") @Schema(description = "停用影响摘要 JSON")
    private String disabledImpactJson;
    @TableField("f_catalog_stage") @Schema(description = "筹备/可记录/可连接/可交付")
    private String catalogStage;
    @TableField("f_status") @Schema(description = "目录状态 active/disabled")
    private String status;
    @TableField("f_allow_add_account") @Schema(description = "是否允许新增账号记录")
    private Boolean allowAddAccount;
    @TableField("f_allow_prepare") @Schema(description = "是否允许准备发布包，不代表具备适配器")
    private Boolean allowPrepare;
    @TableField("f_allow_submit") @Schema(description = "是否允许对外提交，提交前必须再次复核")
    private Boolean allowSubmit;
    @TableField("f_create_user_id") @Schema(description = "创建管理员")
    private Long createUserId;
    @TableField("f_update_user_id") @Schema(description = "更新管理员")
    private Long updateUserId;
}
