package com.pip.studio.module.execution.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 创建 Job 请求。
 */
@Data
@Schema(name = "JobCreateForm", description = "创建 Job 请求")
public class JobCreateForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @Schema(description = "Command ID")
    private Long commandId;

    @Schema(description = "父 Job ID")
    private Long parentJobId;

    @Size(max = 128)
    @Schema(description = "Job 幂等键")
    private String jobKey;

    @NotBlank
    @Size(max = 64)
    @Schema(description = "Job 类型", requiredMode = Schema.RequiredMode.REQUIRED)
    private String jobType;

    @Schema(description = "关联公众号账号 ID")
    private Long accountId;

    @Schema(description = "关联文章 ID")
    private Long articleId;

    @Schema(description = "输入 JSON 字符串，默认 {}")
    private String inputJson;

    @Size(max = 512)
    @Schema(description = "任务消息")
    private String message;

    @Min(value = 1)
    @Max(value = 86400)
    @Schema(description = "超时时间秒数，默认 300")
    private Integer timeoutSeconds;

    @Min(value = 1)
    @Max(value = 10)
    @Schema(description = "最大尝试次数，默认 3")
    private Integer maxAttempts;
}
