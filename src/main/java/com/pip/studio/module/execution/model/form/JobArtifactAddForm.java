package com.pip.studio.module.execution.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 添加 Job 产物请求。
 */
@Data
@Schema(name = "JobArtifactAddForm", description = "添加 Job 产物请求")
public class JobArtifactAddForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @NotNull
    @Schema(description = "Job ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long jobId;

    @Schema(description = "Command ID")
    private Long commandId;

    @NotBlank
    @Size(max = 64)
    @Schema(description = "产物类型", requiredMode = Schema.RequiredMode.REQUIRED)
    private String artifactType;

    @Size(max = 255)
    @Schema(description = "产物名称")
    private String artifactName;

    @Size(max = 32)
    @Schema(description = "存储类型，默认 inline；仅允许 inline、database、minio、material、execution")
    private String storageKind;

    @Size(max = 1024)
    @Schema(description = "受控资源 Key；inline/database 不允许填写，本地文件路径不可用")
    private String storageKey;

    @Size(max = 128)
    @Schema(description = "内容类型")
    private String contentType;

    @Size(max = 128)
    @Schema(description = "校验和")
    private String checksum;

    @Min(value = 0)
    @Schema(description = "字节大小")
    private Long sizeBytes;

    @Schema(description = "产物 Payload JSON 字符串，默认 {}")
    private String payloadJson;

    @Schema(description = "摘要 JSON 字符串，默认 {}")
    private String summaryJson;

    @Size(max = 32)
    @Schema(description = "记录状态，默认 active")
    private String status;
}
