package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 灵感管理资讯选题基础配置影响预览响应。
 */
@Value
@Builder
@Schema(name = "AdminInspirationNewsConfigImpactPreviewVO", description = "灵感管理资讯选题基础配置影响预览响应")
public class AdminInspirationNewsConfigImpactPreviewVO {

    @Schema(description = "配置类型")
    String configType;

    @Schema(description = "风险等级")
    String riskLevel;

    @Schema(description = "影响预览 JSON")
    String impactPreviewJson;

    @Schema(description = "Command ID")
    Long commandId;

    @Schema(description = "Command 状态")
    String commandStatus;

    @Schema(description = "链路追踪 ID")
    String traceId;
}
