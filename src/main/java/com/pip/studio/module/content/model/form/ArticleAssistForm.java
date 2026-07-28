package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 文章辅助编辑请求。
 */
@Data
@Schema(name = "ArticleAssistForm", description = "文章辅助编辑请求")
public class ArticleAssistForm {

    @Schema(description = "辅助操作类型")
    private String operation;

    @Schema(description = "用户提示词")
    private String instruction;

    @Schema(description = "选中文本")
    private String selectedText;

    @Schema(description = "当前正文")
    private String markdownContent;

    @Schema(description = "正文格式")
    private String contentFormat;

    @Schema(description = "光标前文")
    private String contextBefore;

    @Schema(description = "光标后文")
    private String contextAfter;
}
