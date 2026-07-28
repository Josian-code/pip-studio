package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * AIGC 质量检测请求。
 */
@Data
@Schema(name = "AigcQualityCheckForm", description = "AIGC 质量检测请求")
public class AigcQualityCheckForm {

    @Schema(description = "AI 味检测模式")
    private String aiTasteMode;

    @Schema(description = "已批准的 Command ID")
    private Long commandId;

    @Schema(description = "检测器")
    private String detector;

    @Schema(description = "是否强制调用大模型检测")
    private Boolean forceLlm;

    @Schema(description = "质量检测提供方")
    private String qualityProvider;

    @Schema(description = "触发来源")
    private String source;
}
