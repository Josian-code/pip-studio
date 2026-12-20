package com.pip.studio.module.ai.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 模型配置保存请求。
 */
@Data
@Schema(name = "ModelProfileSaveForm", description = "模型配置保存请求")
public class ModelProfileSaveForm {
    private Long workspaceId;

    @Schema(description = "文本模型配置列表")
    private List<TextModelProfileForm> llmProfiles;

    @Schema(description = "当前激活文本模型配置 ID")
    private String activeLlmProfileId;

    @Schema(description = "策略阶段文本模型配置 ID")
    private String strategyLlmProfileId;

    @Schema(description = "执行阶段文本模型配置 ID")
    private String executorLlmProfileId;

    @Schema(description = "图片模型配置列表")
    private List<ImageModelProfileForm> imageProfiles;

    @Schema(description = "当前激活图片模型配置 ID")
    private String activeImageProfileId;
}
