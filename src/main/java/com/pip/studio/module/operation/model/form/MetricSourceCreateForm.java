package com.pip.studio.module.operation.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 创建指标来源请求。
 */
@Data
@Schema(name = "MetricSourceCreateForm", description = "创建指标来源请求")
public class MetricSourceCreateForm {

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

    @Schema(description = "平台账号 ID")
    private Long platformAccountId;

    @NotBlank
    @Size(max = 64)
    @Schema(description = "来源类型：platformApi/manual/ocr/shortLink/qrCode/communityFeedback/estimated", requiredMode = Schema.RequiredMode.REQUIRED)
    private String sourceType;

    @Size(max = 32)
    @Schema(description = "可信度等级：verified/manual/ocr/estimated")
    private String trustLevel;

    @Size(max = 32)
    @Schema(description = "校验状态")
    private String verificationStatus;

    @Size(max = 64)
    @Schema(description = "指标范围")
    private String metricScope;

    @Schema(description = "指标 JSON 字符串，默认 {}")
    private String metricJson;

    @Schema(description = "证据 JSON 字符串，默认 {}")
    private String evidenceJson;

    @Schema(description = "扩展元数据 JSON 字符串，默认 {}")
    private String metaJson;
}
