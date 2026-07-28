package com.pip.studio.module.operation.model.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 归因链路响应。
 */
@Value
@Builder
@Schema(name = "AttributionLinkVO", description = "归因链路响应")
public class AttributionLinkVO {

    Long attributionLinkId;
    Long workspaceId;
    Long contentItemId;
    Long topicIdeaId;
    Long publishPackageId;
    Long metricSourceId;
    String linkType;
    String touchpointType;
    String conversionGoal;
    String trackingCode;
    String targetUrl;
    String evidenceJson;
    String status;
    String traceId;
    String metaJson;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime updateTime;
}
