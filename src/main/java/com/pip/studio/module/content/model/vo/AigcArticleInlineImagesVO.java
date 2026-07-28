package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 文章正文配图任务输出。
 */
@Value
@Builder
@Schema(name = "AigcArticleInlineImagesVO", description = "AIGC 文章正文配图任务输出")
public class AigcArticleInlineImagesVO {

    @Schema(description = "任务 ID")
    Long taskId;
}
