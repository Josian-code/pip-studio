package com.pip.studio.module.operation.model.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 文章工作区列表行快照。
 */
@Value
@Builder
public class ArticleWorkspaceRowDTO {

    Long id;

    String title;

    String status;

    String statusLabel;

    String updatedAt;

    String summary;

    String sourceType;

    String sourceTypeLabel;

    String themeName;

    Long lastTaskId;

    String publishedMediaId;

    String qualityLabel;

    Integer compositeScore;

    String qualityHumanizerSummary;

    List<String> qualityHumanizerLabels;
}
