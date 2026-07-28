package com.pip.studio.module.content.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 平台内容变体表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_platform_content_variant")
@Schema(name = "TbPlatformContentVariant", description = "平台内容变体表")
public class TbPlatformContentVariant extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "内容资产 ID")
    @TableField("f_content_item_id")
    private Long contentItemId;

    @Schema(description = "平台账号 ID")
    @TableField("f_platform_account_id")
    private Long platformAccountId;

    @Schema(description = "平台标识")
    @TableField("f_platform_key")
    private String platformKey;

    @Schema(description = "变体类型")
    @TableField("f_variant_type")
    private String variantType;

    @Schema(description = "变体标题")
    @TableField("f_title")
    private String title;

    @Schema(description = "正文格式")
    @TableField("f_body_format")
    private String bodyFormat;

    @Schema(description = "正文 JSON")
    @TableField("f_body_json")
    private String bodyJson;

    @Schema(description = "变体状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "外部引用 ID")
    @TableField("f_external_ref_id")
    private String externalRefId;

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
