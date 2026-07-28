package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 改写审阅摘要。
 */
@Value
@Builder
@Schema(name = "AigcRewriteReviewVO", description = "AIGC 改写审阅摘要")
public class AigcRewriteReviewVO {

    @Schema(description = "改动比例")
    Double changeRatio;

    @Schema(description = "快速改写统计")
    AigcRewriteDetailVO fastRewrite;

    @Schema(description = "提示文案")
    String message;

    @Schema(description = "是否无需改写")
    Boolean noRewriteNeeded;

    @Schema(description = "是否部分改写")
    Boolean partialRewrite;

    @Schema(description = "部分改写统计")
    AigcRewriteDetailVO partialRewriteDetail;

    @Schema(description = "降 AI 档位展示")
    String reduceAiTierLabel;

    @Schema(description = "标准改写统计")
    AigcRewriteDetailVO standardRewrite;

    @Schema(description = "是否弱改写")
    Boolean weakRewrite;

    @Schema(description = "审阅摘要")
    String summary;
}
