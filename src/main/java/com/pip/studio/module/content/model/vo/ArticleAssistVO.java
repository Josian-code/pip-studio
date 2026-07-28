package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 文章辅助编辑响应。
 */
@Value
@Builder
@Schema(name = "ArticleAssistVO", description = "文章辅助编辑响应")
public class ArticleAssistVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "生成文本")
    String generatedText;

    @Schema(description = "提示文案")
    String message;
}
