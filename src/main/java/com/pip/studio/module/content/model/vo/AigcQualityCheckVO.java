package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 质量检测响应。
 */
@Value
@Builder
@Schema(name = "AigcQualityCheckVO", description = "AIGC 质量检测响应")
public class AigcQualityCheckVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "提示文案")
    String message;

    @Schema(description = "文章信息")
    AigcArticleVO article;

    @Schema(description = "质量检测结果")
    AigcQualityVO quality;

    @Schema(description = "Command ID")
    Long commandId;
}
