package com.pip.studio.module.ai.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 文本模型测试配置。
 */
@Data
@Schema(name = "ModelProfileTestForm", description = "文本模型测试配置")
public class ModelProfileTestForm {

    @Schema(description = "模型配置 ID")
    private String id;

    @Schema(description = "模型配置名称")
    private String name;

    @Schema(description = "模型协议")
    private String provider;

    @Schema(description = "模型 Base URL")
    private String baseUrl;

    @Schema(description = "模型厂商官网链接")
    private String websiteUrl;

    @Schema(description = "API 格式：openai 或 anthropic")
    private String apiFormat;

    @Schema(description = "模型名称")
    private String model;

    @Schema(description = "模型 API Key")
    private String apiKey;
}
