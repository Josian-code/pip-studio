package com.pip.studio.module.content.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 内容正文表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_content_body")
@Schema(name = "TbContentBody", description = "内容正文表")
public class TbContentBody extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "内容资产 ID")
    @TableField("f_content_item_id")
    private Long contentItemId;

    @Schema(description = "正文类型")
    @TableField("f_body_type")
    private String bodyType;

    @Schema(description = "内容格式")
    @TableField("f_content_format")
    private String contentFormat;

    @Schema(description = "正文标题")
    @TableField("f_title")
    private String title;

    @Schema(description = "正文摘要")
    @TableField("f_summary")
    private String summary;

    @Schema(description = "Markdown 正文")
    @TableField("f_markdown_content")
    private String markdownContent;

    @Schema(description = "HTML 正文")
    @TableField("f_html_content")
    private String htmlContent;

    @Schema(description = "贴图配文")
    @TableField("f_caption")
    private String caption;

    @Schema(description = "标签 JSON")
    @TableField("f_tags_json")
    private String tagsJson;

    @Schema(description = "规划 JSON")
    @TableField("f_plan_json")
    private String planJson;

    @Schema(description = "Payload JSON")
    @TableField("f_payload_json")
    private String payloadJson;

    @Schema(description = "正文版本号")
    @TableField("f_version_no")
    private Integer versionNo;

    @Schema(description = "记录状态")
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
