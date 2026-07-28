package com.pip.studio.module.execution.model.dto;

import lombok.Builder;
import lombok.Value;

/**
 * 文章编辑器使用的关联任务快照。
 */
@Value
@Builder
public class ArticleEditorTaskDTO {

    Long userId;

    Long accountId;

    String inputJson;

    String outputJson;

    String createdAt;

    String startedAt;

    String finishedAt;

    JobTaskRowDTO row;
}
