package com.pip.studio.module.operation.model.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 复盘洞察响应。
 */
@Value
@Builder
@Schema(name = "ReviewInsightVO", description = "复盘洞察响应")
public class ReviewInsightVO {

    Long reviewInsightId;
    Long workspaceId;
    Long contentItemId;
    Long topicIdeaId;
    Long publishPackageId;
    Long publishAttemptId;
    Long metricSourceId;
    Long attributionLinkId;
    String reviewType;
    String confidenceLevel;
    String insightText;
    String nextActionJson;
    String evidenceJson;
    String status;
    String traceId;
    String metaJson;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime updateTime;
}
