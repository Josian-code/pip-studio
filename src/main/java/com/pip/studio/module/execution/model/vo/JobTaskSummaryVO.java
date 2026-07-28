package com.pip.studio.module.execution.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * Job 任务列表行响应。
 */
@Value
@Builder
@Schema(name = "JobTaskSummaryVO", description = "Job 任务列表行响应")
public class JobTaskSummaryVO {

    @Schema(description = "任务 ID")
    Long id;

    @Schema(description = "Job ID")
    Long jobId;

    @Schema(description = "工作空间 ID")
    Long workspaceId;

    @Schema(description = "任务类型")
    String type;

    @Schema(description = "任务类型显示文案")
    String displayType;

    @Schema(description = "状态")
    String status;

    @Schema(description = "状态显示文案")
    String statusLabel;

    @Schema(description = "消息")
    String message;

    @Schema(description = "账号名称")
    String accountName;

    @Schema(description = "更新时间")
    String updatedAt;

    @Schema(description = "文章 ID")
    Long articleId;

    @Schema(description = "文章标题")
    String articleTitle;

    @Schema(description = "质量标签")
    String qualityLabel;

    @Schema(description = "综合评分")
    String compositeScore;

    @Schema(description = "人味回修摘要")
    String qualityHumanizerSummary;

    @Schema(description = "人味回修标签")
    List<String> qualityHumanizerLabels;

    @Schema(description = "Job 事实摘要")
    JobTaskFactsVO job;
}
