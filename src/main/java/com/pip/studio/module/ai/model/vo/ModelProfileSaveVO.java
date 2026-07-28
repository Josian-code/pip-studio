package com.pip.studio.module.ai.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 模型配置保存响应。
 */
@Value
@Builder
@Schema(name = "ModelProfileSaveVO", description = "模型配置保存响应")
public class ModelProfileSaveVO {

    @Schema(description = "是否保存成功")
    Boolean ok;

    @Schema(description = "当前激活文本模型配置 ID")
    String activeLlmProfileId;

    @Schema(description = "策略阶段文本模型配置 ID")
    String strategyLlmProfileId;

    @Schema(description = "执行阶段文本模型配置 ID")
    String executorLlmProfileId;

    @Schema(description = "当前激活图片模型配置 ID")
    String activeImageProfileId;
}
