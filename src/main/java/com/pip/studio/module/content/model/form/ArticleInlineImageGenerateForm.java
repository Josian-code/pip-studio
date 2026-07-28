package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 文章正文配图生成请求。
 */
@Data
@Schema(name = "ArticleInlineImageGenerateForm", description = "文章正文配图生成请求")
public class ArticleInlineImageGenerateForm {

    @Schema(description = "图片生成提示词")
    private String promptHint;
}
