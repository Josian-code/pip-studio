package com.pip.studio.module.execution.model.vo;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * Job 任务详情主体响应。
 */
@Value
@Builder
@Schema(name = "JobTaskVO", description = "Job 任务详情主体响应")
public class JobTaskVO {

    @Schema(description = "任务 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    Long id;

    @Schema(description = "Job ID")
    @JsonSerialize(using = ToStringSerializer.class)
    Long jobId;

    @Schema(description = "工作空间 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    Long workspaceId;

    @Schema(description = "Command ID")
    @JsonSerialize(using = ToStringSerializer.class)
    Long commandId;

    @Schema(description = "用户 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    Long userId;

    @Schema(description = "账号 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    Long accountId;

    @Schema(description = "文章 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    Long articleId;

    @Schema(description = "任务类型")
    String type;

    @Schema(description = "任务类型显示文案")
    String displayType;

    @Schema(description = "状态")
    String status;

    @Schema(description = "状态显示文案")
    String statusLabel;

    @Schema(description = "输入 JSON")
    String inputJson;

    @Schema(description = "输出 JSON")
    String outputJson;

    @Schema(description = "消息")
    String message;

    @Schema(description = "已尝试次数")
    Integer attempts;

    @Schema(description = "最大尝试次数")
    Integer maxAttempts;

    @Schema(description = "超时时间秒数")
    Integer timeoutSeconds;

    @Schema(description = "是否已请求取消")
    Boolean cancelRequested;

    @Schema(description = "请求取消时间")
    String cancelRequestedAt;

    @Schema(description = "开始时间")
    String startedAt;

    @Schema(description = "结束时间")
    String finishedAt;

    @Schema(description = "Worker ID")
    String workerId;

    @Schema(description = "租约过期时间")
    String leaseExpiresAt;

    @Schema(description = "租约持有者")
    String leaseOwner;

    @Schema(description = "租约过期时间")
    String leaseExpireTime;

    @Schema(description = "最后心跳时间")
    String lastHeartbeatTime;

    @Schema(description = "创建时间")
    String createdAt;

    @Schema(description = "更新时间")
    String updatedAt;

    @Schema(description = "账号名称")
    String accountName;
}
