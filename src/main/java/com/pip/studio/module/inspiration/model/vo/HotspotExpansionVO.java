package com.pip.studio.module.inspiration.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 热点个性化拓展响应。
 */
@Value
@Builder
@Schema(name = "HotspotExpansionVO", description = "热点个性化拓展响应")
public class HotspotExpansionVO {

    @Schema(description = "临时发散 session ID，未选择结果默认只在 Redis 中存在")
    String sessionId;

    @Schema(description = "生成状态，queued/running/completed/failed/rate_limited")
    String generationStatus;

    @Schema(description = "生成状态别名，满足前端和开放契约对 status 字段的读取，queued/running/completed/failed/rate_limited")
    String status;

    @Schema(description = "Command ID")
    Long commandId;

    @Schema(description = "Job ID")
    Long jobId;

    @Schema(description = "临时 session 过期时间，ISO 字符串")
    String expiresAt;

    @Schema(description = "缓存状态，session/persisted/rate_limited")
    String cacheStatus;

    @Schema(description = "热点摘要")
    HotspotItemVO hotspot;

    @Schema(description = "生成上下文摘要")
    JsonNode context;

    @Schema(description = "选题包列表")
    List<HotspotExpansionItemVO> items;

    @Schema(description = "错误码")
    String errorCode;

    @Schema(description = "错误信息")
    String errorMessage;

    @Schema(description = "是否命中限流")
    Boolean rateLimited;

    @Schema(description = "限流冷却剩余秒数")
    Integer cooldownSeconds;

    @Schema(description = "建议重试时间，ISO 字符串")
    String retryAfterAt;

    @Schema(description = "额度状态")
    String quotaStatus;
}
