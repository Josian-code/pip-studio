package com.pip.studio.module.tool.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 工具目录卡片表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_ai_tool_item")
@Schema(name = "TbAiToolItem", description = "AI 工具目录卡片表")
public class TbAiToolItem extends BaseEntity {

    @Schema(description = "工具业务 ID")
    @TableField("f_tool_id")
    private String toolId;

    @Schema(description = "工具来源：external/internal")
    @TableField("f_source")
    private String source;

    @Schema(description = "主展示菜单 Key")
    @TableField("f_primary_menu_key")
    private String primaryMenuKey;

    @Schema(description = "主展示场景 Key")
    @TableField("f_primary_scene_key")
    private String primarySceneKey;

    @Schema(description = "工具名称")
    @TableField("f_name")
    private String name;

    @Schema(description = "工具描述")
    @TableField("f_description")
    private String description;

    @Schema(description = "按钮文案")
    @TableField("f_action_label")
    private String actionLabel;

    @Schema(description = "工具域名")
    @TableField("f_domain")
    private String domain;

    @Schema(description = "是否默认收藏")
    @TableField("f_favorite")
    private Boolean favorite;

    @Schema(description = "前端图标 Key")
    @TableField("f_icon_key")
    private String iconKey;

    @Schema(description = "本地或远端 Logo 访问地址")
    @TableField("f_logo_url")
    private String logoUrl;

    @Schema(description = "隐藏媒体类型 JSON")
    @TableField("f_media_types_json")
    private String mediaTypesJson;

    @Schema(description = "工具摘要信息")
    @TableField("f_meta")
    private String meta;

    @Schema(description = "审核状态")
    @TableField("f_review_status")
    private String reviewStatus;

    @Schema(description = "工具标签 JSON")
    @TableField("f_tags_json")
    private String tagsJson;

    @Schema(description = "工具访问地址")
    @TableField("f_url")
    private String url;

    @Schema(description = "目标站点去重 Key")
    @TableField("f_site_key")
    private String siteKey;

    @Schema(description = "采集来源平台")
    @TableField("f_source_platforms")
    private String sourcePlatforms;

    @Schema(description = "适用场景说明")
    @TableField("f_applicable_scenarios")
    private String applicableScenarios;

    @Schema(description = "排序值")
    @TableField("f_sort_order")
    private Integer sortOrder;

    @Schema(description = "工具状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "扩展元数据 JSON")
    @TableField("f_meta_json")
    private String metaJson;
}
