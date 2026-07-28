package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 管理后台热点渠道 Feed 解析策略写操作响应。
 */
@Value
@Builder
@Schema(name = "AdminHotspotParserPolicyVO", description = "管理后台热点渠道 Feed 解析策略写操作响应")
public class AdminHotspotParserPolicyVO {

    @Schema(description = "操作结果说明")
    String message;

    @Schema(description = "渠道 ID")
    Long channelId;

    @Schema(description = "渠道 key")
    String channelKey;

    @Schema(description = "渠道名称")
    String channelName;

    @Schema(description = "采集模式")
    String collectMode;

    @Schema(description = "主解析器")
    String primaryEngine;

    @Schema(description = "失败回退解析器")
    String fallbackEngine;

    @Schema(description = "影子解析器")
    String shadowEngine;

    @Schema(description = "更新后的完整渠道配置 JSON")
    String configJson;

    @Schema(description = "操作者用户 ID")
    Long operatorUserId;

    @Schema(description = "更新时间")
    LocalDateTime updateTime;

    @Schema(description = "审计 Command ID")
    Long commandId;

    @Schema(description = "审计 Command 状态")
    String commandStatus;

    @Schema(description = "追踪 ID")
    String traceId;
}
