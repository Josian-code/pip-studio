package com.pip.studio.module.execution.model.form;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 追加 Job 事件请求。
 */
@Data
@Schema(name = "JobEventAppendForm", description = "追加 Job 事件请求")
public class JobEventAppendForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @NotNull
    @Schema(description = "Job ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long jobId;

    @Schema(description = "Command ID")
    private Long commandId;

    @Schema(description = "事件序号，不传时自动递增")
    private Long eventSeq;

    @NotBlank
    @Size(max = 96)
    @Schema(description = "事件类型", requiredMode = Schema.RequiredMode.REQUIRED)
    private String type;

    @Size(max = 96)
    @Schema(description = "执行阶段")
    private String stage;

    @Size(max = 1024)
    @Schema(description = "事件消息")
    private String message;

    @Schema(description = "事件 Payload，默认 {}")
    private JsonNode payload;

    @Size(max = 32)
    @Schema(description = "可见性，默认 user")
    private String visibility;

    @Size(max = 32)
    @Schema(description = "记录状态，默认 recorded")
    private String status;
}
