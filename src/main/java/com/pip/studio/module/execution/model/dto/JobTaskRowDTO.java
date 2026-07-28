package com.pip.studio.module.execution.model.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * Job 任务列表行快照。
 */
@Value
@Builder
public class JobTaskRowDTO {

    Long id;

    Long jobId;

    Long workspaceId;

    String type;

    String displayType;

    String status;

    String statusLabel;

    String message;

    String accountName;

    String updatedAt;

    Long articleId;

    String articleTitle;

    String qualityLabel;

    String compositeScore;

    String qualityHumanizerSummary;

    List<String> qualityHumanizerLabels;

    JobTaskRowJobDTO job;
}
