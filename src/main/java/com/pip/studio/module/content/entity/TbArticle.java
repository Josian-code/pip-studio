package com.pip.studio.module.content.entity;

import com.pip.studio.common.entity.BaseEntity;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 文章内容表实体，承载草稿、发布记录和正文内容。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_article")
@Schema(name = "TbArticle", description = "文章内容表")
public class TbArticle extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "所属用户 ID")
    @TableField("f_user_id")
    private Long userId;

    @Schema(description = "所属公众号账号 ID")
    @TableField("f_account_id")
    private Long accountId;

    @Schema(description = "文章标题")
    @TableField("f_title")
    private String title;

    @Schema(description = "文章状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "创作来源类型")
    @TableField("f_source_type")
    private String sourceType;

    @Schema(description = "创作来源负载 JSON")
    @TableField("f_source_payload_json")
    private String sourcePayloadJson;

    @Schema(description = "排版主题名称")
    @TableField("f_theme_name")
    private String themeName;

    @Schema(description = "写作风格名称")
    @TableField("f_style_name")
    private String styleName;

    @Schema(description = "Markdown 正文内容")
    @TableField("f_markdown_content")
    private String markdownContent;

    @Schema(description = "HTML 正文内容")
    @TableField("f_html_content")
    private String htmlContent;

    @Schema(description = "文章摘要")
    @TableField("f_summary")
    private String summary;

    @Schema(description = "质量检测结果 JSON")
    @TableField("f_quality_json")
    private String qualityJson;

    @Schema(description = "封面图片稳定对象 Key")
    @TableField("f_cover_image_path")
    private String coverImagePath;

    @Schema(description = "发布后的媒体 ID")
    @TableField("f_published_media_id")
    private String publishedMediaId;

    @Schema(description = "最近关联任务 ID")
    @TableField("f_last_task_id")
    private Long lastTaskId;
}
