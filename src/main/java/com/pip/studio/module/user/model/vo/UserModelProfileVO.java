package com.pip.studio.module.user.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 用户模型配置摘要。
 */
@Value
@Builder
@Schema(name = "UserModelProfileVO", description = "用户模型配置摘要")
public class UserModelProfileVO {

    @Schema(description = "配置 ID")
    String id;

    @Schema(description = "配置名称")
    String name;

    @Schema(description = "模型协议")
    String provider;

    @Schema(description = "模型 Base URL")
    String baseUrl;

    @Schema(description = "模型名称")
    String model;

    @Schema(description = "已脱敏 API Key")
    String apiKey;

    @Schema(description = "已脱敏 Secret Key")
    String apiSecret;

    @Schema(description = "是否为当前激活配置")
    Boolean active;

    @Schema(description = "是否为策略模型配置")
    Boolean strategy;

    @Schema(description = "是否为执行模型配置")
    Boolean executor;
}
