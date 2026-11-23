package com.pip.studio.module.ai.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 模型配置项响应。
 */
@Value
@Builder
@Schema(name = "ModelProfileItemVO", description = "模型配置项响应")
public class ModelProfileItemVO {

    @Schema(description = "模型配置 ID")
    String id;

    @Schema(description = "模型配置名称")
    String name;

    @Schema(description = "模型供应商或协议")
    String provider;

    String presetKey;

    @Schema(description = "模型 Base URL")
    String baseUrl;

    @Schema(description = "模型厂商官网链接")
    String websiteUrl;

    @Schema(description = "API 格式：openai 或 anthropic")
    String apiFormat;

    @Schema(description = "模型名称")
    String model;

    @Schema(description = "模型 API Key，列表接口返回脱敏值，编辑详情接口返回完整值")
    String apiKey;

    @Schema(description = "模型 Secret Key，列表接口返回脱敏值，编辑详情接口返回完整值")
    String apiSecret;

    @Schema(description = "是否为当前激活配置")
    Boolean active;

    @Schema(description = "是否为策略阶段模型")
    Boolean strategy;

    @Schema(description = "是否为执行阶段模型")
    Boolean executor;
}
