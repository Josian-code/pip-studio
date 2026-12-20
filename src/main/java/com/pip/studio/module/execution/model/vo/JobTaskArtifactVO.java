package com.pip.studio.module.execution.model.vo;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * Job 任务产物响应。
 */
@Value
@Builder
@Schema(name = "JobTaskArtifactVO", description = "Job 任务产物响应")
public class JobTaskArtifactVO {

    @Schema(description = "产物 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    Long artifactId;

    @Schema(description = "Job ID")
    @JsonSerialize(using = ToStringSerializer.class)
    Long jobId;

    @Schema(description = "Command ID")
    @JsonSerialize(using = ToStringSerializer.class)
    Long commandId;

    @Schema(description = "产物类型")
    String artifactType;

    @Schema(description = "产物名称")
    String artifactName;

    @Schema(description = "存储类型")
    String storageKind;

    @Schema(description = "存储 Key")
    String storageKey;

    @Schema(description = "内容类型")
    String contentType;

    @Schema(description = "校验和")
    String checksum;

    @Schema(description = "字节大小")
    Long sizeBytes;

    @Schema(description = "Payload JSON")
    String payloadJson;

    @Schema(description = "摘要 JSON")
    String summaryJson;

    @Schema(description = "记录状态")
    String status;
}
