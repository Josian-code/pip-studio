package com.pip.studio.module.operation.model.dto;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 定时配置触发形成的内容日历槽位记录。
 */
@Value
@Builder
public class ScheduledCalendarSlotRecord {

    Long platformAccountId;

    Long commandId;

    Long taskId;

    Long scheduleId;

    String scheduleType;

    String scheduleName;

    String triggerKey;

    LocalDate slotDate;

    String slotTime;

    LocalDateTime plannedPublishTime;

    String contentType;

    JsonNode metaJson;
}
