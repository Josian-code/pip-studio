package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 文章关联任务。
 */
@Value
@Builder
@Schema(name = "AigcArticleTaskVO", description = "AIGC 文章关联任务")
public class AigcArticleTaskVO {

    @Schema(description = "任务 ID")
    Long id;

    @Schema(description = "任务类型")
    String type;

    @Schema(description = "展示类型")
    String displayType;

    @Schema(description = "任务状态")
    String status;

    @Schema(description = "任务状态展示名")
    String statusLabel;

    @Schema(description = "任务输出")
    AigcArticleTaskOutputVO output;
}
