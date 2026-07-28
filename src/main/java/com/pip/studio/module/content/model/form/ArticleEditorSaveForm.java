package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 文章编辑保存请求。
 */
@Data
@Schema(name = "ArticleEditorSaveForm", description = "文章编辑保存请求")
public class ArticleEditorSaveForm {

    @Schema(description = "文章标题")
    private String title;

    @Schema(description = "文章摘要")
    private String summary;

    @Schema(description = "正文格式")
    private String contentFormat;

    @Schema(description = "Markdown 正文")
    private String markdownContent;

    @Schema(description = "HTML 正文")
    private String htmlContent;

    @Schema(description = "排版主题")
    private String themeName;

    @Schema(description = "模板作用域")
    private String templateScope;

    @Schema(description = "模板类型")
    private String templateKind;

    @Schema(description = "模板 Key")
    private String templateKey;

    @Schema(description = "模板名称")
    private String templateLabel;

    @Schema(description = "来源类型")
    private String sourceType;

    @Schema(description = "关联任务 ID")
    private Long taskId;
}
