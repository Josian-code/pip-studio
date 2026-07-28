package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 管理后台热点保留清理响应。
 */
@Value
@Builder
@Schema(name = "AdminHotspotRetentionCleanupVO", description = "管理后台热点保留清理响应")
public class AdminHotspotRetentionCleanupVO {

    @Schema(description = "操作提示")
    String message;

    @Schema(description = "清理的公共热点主记录数")
    Integer publicItemDeleted;

    @Schema(description = "清理的过期渠道热点事实数")
    Integer channelItemDeleted;

    @Schema(description = "清理的热点行业关系数")
    Integer itemIndustryDeleted;

    @Schema(description = "清理的热点观测记录数")
    Integer observationDeleted;

    @Schema(description = "清理的渠道采集记录数")
    Integer collectRecordDeleted;

    @Schema(description = "本次清理总记录数")
    Integer totalDeleted;

    @Schema(description = "Command ID")
    Long commandId;

    @Schema(description = "Command 状态")
    String commandStatus;

    @Schema(description = "链路追踪 ID")
    String traceId;
}
