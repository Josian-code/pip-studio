package com.pip.studio.module.operation.model.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 选题响应。
 */
@Value
@Builder
@Schema(name = "TopicIdeaVO", description = "选题响应")
public class TopicIdeaVO {

    Long topicIdeaId;
    Long workspaceId;
    Long platformAccountId;
    Long growthGoalId;
    String sourceType;
    Long sourceRefId;
    String topicType;
    String title;
    String summary;
    String plannedContentType;
    Long commandId;
    Long contentItemId;
    String status;
    String traceId;
    String metaJson;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime updateTime;
}
