package com.pip.studio.module.material.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 模板资产表实体，保存导入模板源码和组件包快照。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_template_asset")
@Schema(name = "TbTemplateAsset", description = "模板资产表")
public class TbTemplateAsset extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "操作者用户 ID")
    @TableField("f_owner_user_id")
    private Long ownerUserId;

    @Schema(description = "平台账号 ID")
    @TableField("f_account_id")
    private Long accountId;

    @Schema(description = "模板 ID")
    @TableField("f_template_id")
    private String templateId;

    @Schema(description = "模板名称")
    @TableField("f_template_name")
    private String templateName;

    @Schema(description = "模板分类")
    @TableField("f_category")
    private String category;

    @Schema(description = "来源类型")
    @TableField("f_source_type")
    private String sourceType;

    @Schema(description = "来源值")
    @TableField("f_source_value")
    private String sourceValue;

    @Schema(description = "来源格式")
    @TableField("f_source_format")
    private String sourceFormat;

    @Schema(description = "来源摘要")
    @TableField("f_source_hash")
    private String sourceHash;

    @Schema(description = "模板源码")
    @TableField("f_source_content")
    private String sourceContent;

    @Schema(description = "组件包 JSON")
    @TableField("f_style_pack_json")
    private String stylePackJson;

    @Schema(description = "组件包摘要 JSON")
    @TableField("f_summary_json")
    private String summaryJson;

    @Schema(description = "预览 HTML")
    @TableField("f_preview_html")
    private String previewHtml;

    @Schema(description = "提取模式")
    @TableField("f_extraction_mode")
    private String extractionMode;

    @Schema(description = "引擎版本")
    @TableField("f_engine_version")
    private String engineVersion;

    @Schema(description = "状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "扩展元数据 JSON")
    @TableField("f_meta_json")
    private String metaJson;
}
