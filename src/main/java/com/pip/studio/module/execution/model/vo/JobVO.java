package com.pip.studio.module.execution.model.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * Job 响应。
 */
@Value
@Builder
@Schema(name = "JobVO", description = "Job 响应")
public class JobVO {

    @Schema(description = "Job ID")
    Long jobId;

    @Schema(description = "工作空间 ID")
    Long workspaceId;

    @Schema(description = "Command ID")
    Long commandId;

    @Schema(description = "父 Job ID")
    Long parentJobId;

    @Schema(description = "Job 幂等键")
    String jobKey;

    @Schema(description = "追踪 ID")
    String traceId;

    @Schema(description = "用户 ID")
    Long userId;

    @Schema(description = "账号 ID")
    Long accountId;

    @Schema(description = "文章 ID")
    Long articleId;

    @Schema(description = "Job 类型")
    String jobType;

    @Schema(description = "状态")
    String status;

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

    @Schema(description = "创建时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime createTime;

    @Schema(description = "更新时间")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime updateTime;
}
