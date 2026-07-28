package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * AIGC 改写请求。
 */
@Data
@Schema(name = "AigcRewriteForm", description = "AIGC 改写请求")
public class AigcRewriteForm {

    @Schema(description = "AI 味检测模式")
    private String aiTasteMode;

    @Schema(description = "已批准的 Command ID")
    private Long commandId;

    @Schema(description = "降 AI 档位")
    private String reduceAiTier;

    @Schema(description = "外部检测反馈")
    private String report;

    @Schema(description = "触发来源")
    private String source;

    @Schema(description = "改写强度")
    private String strength;

    @Schema(description = "改写目标平台")
    private String target;

    @Schema(description = "第三方检测反馈")
    private String thirdPartyReport;
}
