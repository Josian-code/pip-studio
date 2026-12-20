package com.pip.studio.module.execution.model.vo;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * Job 任务关联文章响应。
 */
@Value
@Builder
@Schema(name = "JobTaskArticleVO", description = "Job 任务关联文章响应")
public class JobTaskArticleVO {

    @Schema(description = "文章 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    Long id;

    @Schema(description = "标题")
    String title;

    @Schema(description = "摘要")
    String summary;

    @Schema(description = "状态")
    String status;

    @Schema(description = "状态显示文案")
    String statusLabel;

    @Schema(description = "质量标签")
    String qualityLabel;

    @Schema(description = "综合评分")
    String compositeScore;

    @Schema(description = "人味回修摘要")
    String qualityHumanizerSummary;

    @Schema(description = "人味回修标签")
    List<String> qualityHumanizerLabels;
}
