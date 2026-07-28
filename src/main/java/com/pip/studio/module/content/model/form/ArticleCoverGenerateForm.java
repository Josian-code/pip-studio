package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 文章封面生成请求。
 */
@Data
@Schema(name = "ArticleCoverGenerateForm", description = "文章封面生成请求")
public class ArticleCoverGenerateForm {

    @Schema(description = "标题覆盖值")
    private String title;

    @Schema(description = "封面提示词")
    private String promptHint;
}
