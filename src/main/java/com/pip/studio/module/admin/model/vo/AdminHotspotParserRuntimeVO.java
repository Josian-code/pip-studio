package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 管理后台 Feedparser Worker 运行配置响应。
 */
@Value
@Builder
@Schema(name = "AdminHotspotParserRuntimeVO", description = "管理后台 Feedparser Worker 运行配置响应")
public class AdminHotspotParserRuntimeVO {

    @Schema(description = "是否启用 Worker")
    Boolean enabled;

    @Schema(description = "当前配置是否允许调用 Worker")
    Boolean available;

    @Schema(description = "配置状态：disabled、available、misconfigured")
    String configurationStatus;

    @Schema(description = "是否已配置 Worker 服务地址")
    Boolean baseUrlConfigured;

    @Schema(description = "单实例最大并发")
    Integer maxConcurrentRequests;

    @Schema(description = "等待并发许可超时毫秒")
    Integer acquireTimeoutMillis;

    @Schema(description = "单次解析超时毫秒")
    Integer responseTimeoutMillis;

    @Schema(description = "单实例每日调用预算")
    Integer dailyRequestBudget;

    @Schema(description = "是否允许旧 DOM 最后应急")
    Boolean legacyEmergencyFallbackEnabled;
}
