package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 文章预览响应。
 */
@Value
@Builder
@Schema(name = "ArticlePreviewVO", description = "文章预览响应")
public class ArticlePreviewVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "提示文案")
    String message;

    @Schema(description = "预览 HTML")
    String previewDoc;

    @Schema(description = "摘要")
    String summary;
}
