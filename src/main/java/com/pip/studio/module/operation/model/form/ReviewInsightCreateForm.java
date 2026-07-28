package com.pip.studio.module.operation.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 创建复盘洞察请求。
 */
@Data
@Schema(name = "ReviewInsightCreateForm", description = "创建复盘洞察请求")
public class ReviewInsightCreateForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @Schema(description = "内容资产 ID")
    private Long contentItemId;

    @Schema(description = "选题 ID")
    private Long topicIdeaId;

    @Schema(description = "发布包 ID")
    private Long publishPackageId;

    @Schema(description = "发布尝试 ID")
    private Long publishAttemptId;

    @Schema(description = "指标来源 ID")
    private Long metricSourceId;

    @Schema(description = "归因链路 ID")
    private Long attributionLinkId;

    @NotBlank
    @Size(max = 64)
    @Schema(description = "复盘类型", requiredMode = Schema.RequiredMode.REQUIRED)
    private String reviewType;

    @Size(max = 32)
    @Schema(description = "可信度等级：verified/manual/ocr/estimated")
    private String confidenceLevel;

    @NotBlank
    @Schema(description = "洞察内容", requiredMode = Schema.RequiredMode.REQUIRED)
    private String insightText;

    @Schema(description = "下一步动作 JSON 字符串，默认 {}")
    private String nextActionJson;

    @Schema(description = "证据 JSON 字符串，默认 {}")
    private String evidenceJson;

    @Schema(description = "扩展元数据 JSON 字符串，默认 {}")
    private String metaJson;
}
