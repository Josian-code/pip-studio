package com.pip.studio.module.operation.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 创建归因链路请求。
 */
@Data
@Schema(name = "AttributionLinkCreateForm", description = "创建归因链路请求")
public class AttributionLinkCreateForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @Schema(description = "内容资产 ID")
    private Long contentItemId;

    @Schema(description = "选题 ID")
    private Long topicIdeaId;

    @Schema(description = "发布包 ID")
    private Long publishPackageId;

    @Schema(description = "指标来源 ID")
    private Long metricSourceId;

    @Size(max = 64)
    @Schema(description = "链路类型")
    private String linkType;

    @Size(max = 64)
    @Schema(description = "触点类型")
    private String touchpointType;

    @NotBlank
    @Size(max = 128)
    @Schema(description = "转化目标", requiredMode = Schema.RequiredMode.REQUIRED)
    private String conversionGoal;

    @Size(max = 128)
    @Schema(description = "追踪码")
    private String trackingCode;

    @Schema(description = "目标 URL")
    private String targetUrl;

    @Schema(description = "证据 JSON 字符串，默认 {}")
    private String evidenceJson;

    @Schema(description = "扩展元数据 JSON 字符串，默认 {}")
    private String metaJson;
}
