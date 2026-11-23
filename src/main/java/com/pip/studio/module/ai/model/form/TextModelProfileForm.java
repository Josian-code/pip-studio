package com.pip.studio.module.ai.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 文本模型配置请求。
 */
@Data
@Schema(name = "TextModelProfileForm", description = "文本模型配置请求")
public class TextModelProfileForm {

    @Schema(description = "配置 ID")
    private String id;

    @Schema(description = "配置名称")
    private String name;

    @Schema(description = "模型协议")
    private String provider;

    @jakarta.validation.constraints.Pattern(regexp = "[a-zA-Z0-9_.-]{0,100}")
    private String presetKey;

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
