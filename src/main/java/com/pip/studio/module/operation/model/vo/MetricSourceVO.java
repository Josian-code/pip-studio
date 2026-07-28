package com.pip.studio.module.operation.model.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 指标来源响应。
 */
@Value
@Builder
@Schema(name = "MetricSourceVO", description = "指标来源响应")
public class MetricSourceVO {

    Long metricSourceId;
    Long workspaceId;
    Long contentItemId;
    Long topicIdeaId;
    Long publishPackageId;
    Long publishAttemptId;
    Long platformAccountId;
    String sourceType;
    String trustLevel;
    String verificationStatus;
    String metricScope;
    String metricJson;
    String evidenceJson;
    String status;
    String traceId;
    String metaJson;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime updateTime;
}
