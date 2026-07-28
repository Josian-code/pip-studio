package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 灵感管理资讯选题基础配置写操作响应。
 */
@Value
@Builder
@Schema(name = "AdminInspirationNewsConfigActionVO", description = "灵感管理资讯选题基础配置写操作响应")
public class AdminInspirationNewsConfigActionVO {

    @Schema(description = "操作提示")
    String message;

    @Schema(description = "配置版本")
    AdminInspirationNewsConfigProfileVO profile;

    @Schema(description = "Command ID")
    Long commandId;

    @Schema(description = "Command 状态")
    String commandStatus;

    @Schema(description = "链路追踪 ID")
    String traceId;
}
