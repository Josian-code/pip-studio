package com.pip.studio.module.operation.model.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 内容日历槽位响应。
 */
@Value
@Builder
@Schema(name = "ContentCalendarSlotVO", description = "内容日历槽位响应")
public class ContentCalendarSlotVO {

    Long contentCalendarSlotId;
    Long workspaceId;
    Long platformAccountId;
    Long growthGoalId;
    Long topicIdeaId;
    Long contentItemId;
    Long commandId;
    LocalDate slotDate;
    String slotTime;
    LocalDateTime plannedPublishTime;
    String contentType;
    String title;
    String status;
    String traceId;
    String metaJson;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime updateTime;
}
