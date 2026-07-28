package com.pip.studio.module.operation.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 运营上下文快照响应。
 */
@Value
@Builder
@Schema(name = "OperatingBriefVO", description = "运营上下文快照响应")
public class OperatingBriefVO {

    @Schema(description = "运营上下文快照 ID")
    Long operatingBriefSnapshotId;

    @Schema(description = "工作空间 ID")
    Long workspaceId;

    @Schema(description = "平台账号 ID")
    Long platformAccountId;

    @Schema(description = "快照来源类型")
    String sourceType;

    @Schema(description = "来源引用 ID")
    Long sourceRefId;

    @Schema(description = "账号名称")
    String accountName;

    @Schema(description = "运营上下文 JSON")
    String briefJson;

    @Schema(description = "来源内容 Hash")
    String sourceHash;

    @Schema(description = "快照原因")
    String snapshotReason;

    @Schema(description = "状态")
    String status;

    @Schema(description = "Trace ID")
    String traceId;

    @Schema(description = "创建时间")
    LocalDateTime createTime;

    @Schema(description = "更新时间")
    LocalDateTime updateTime;
}
