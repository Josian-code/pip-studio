package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 管理后台热点渠道恢复采集响应。
 */
@Value
@Builder
@Schema(name = "AdminHotspotChannelRecoveryVO", description = "管理后台热点渠道恢复采集响应")
public class AdminHotspotChannelRecoveryVO {

    @Schema(description = "提示信息")
    String message;

    @Schema(description = "渠道 key")
    String channelKey;

    @Schema(description = "Command ID")
    Long commandId;

    @Schema(description = "Command 状态")
    String commandStatus;

    @Schema(description = "Job ID")
    Long jobId;

    @Schema(description = "Job 状态")
    String jobStatus;

    @Schema(description = "链路追踪 ID")
    String traceId;
}
