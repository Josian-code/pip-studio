package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 文章任务输出。
 */
@Value
@Builder
@Schema(name = "AigcArticleTaskOutputVO", description = "AIGC 文章任务输出")
public class AigcArticleTaskOutputVO {

    @Schema(description = "正文配图任务输出")
    AigcArticleInlineImagesVO inlineImages;
}
