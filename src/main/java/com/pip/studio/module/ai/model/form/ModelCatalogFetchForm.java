package com.pip.studio.module.ai.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 模型列表获取请求。
 */
@Data
@Schema(name = "ModelCatalogFetchForm", description = "模型列表获取请求")
public class ModelCatalogFetchForm {
    private Long workspaceId;

    @Schema(description = "模型 Base URL 或完整模型列表 URL")
    private String baseUrl;

    @Schema(description = "模型 API Key")
    private String apiKey;

    @Schema(description = "API 格式：openai 或 anthropic")
    private String apiFormat;

    @Schema(description = "是否按完整接口 URL 归一化模型列表端点，兼容旧前端字段")
    private Boolean fullUrl;

    @Schema(description = "模型列表 URL 覆写")
    private String modelsUrl;

    @Schema(description = "请求上游模型列表使用的 User-Agent，留空时使用系统默认值")
    private String userAgent;
}
