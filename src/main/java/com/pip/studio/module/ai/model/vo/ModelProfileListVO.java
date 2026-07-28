package com.pip.studio.module.ai.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 模型配置列表响应。
 */
@Value
@Builder
@Schema(name = "ModelProfileListVO", description = "模型配置列表响应")
public class ModelProfileListVO {

    @Schema(description = "是否请求成功")
    Boolean ok;

    @Schema(description = "文本模型配置列表")
    List<ModelProfileItemVO> llmProfiles;

    @Schema(description = "图片模型配置列表")
    List<ModelProfileItemVO> imageProfiles;

    @Schema(description = "当前激活文本模型配置 ID")
    String activeLlmProfileId;

    @Schema(description = "策略阶段文本模型配置 ID")
    String strategyLlmProfileId;

    @Schema(description = "执行阶段文本模型配置 ID")
    String executorLlmProfileId;

    @Schema(description = "当前激活图片模型配置 ID")
    String activeImageProfileId;
}
