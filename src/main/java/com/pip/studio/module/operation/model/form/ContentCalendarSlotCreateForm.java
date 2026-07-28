package com.pip.studio.module.operation.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 创建内容日历槽位请求。
 */
@Data
@Schema(name = "ContentCalendarSlotCreateForm", description = "创建内容日历槽位请求")
public class ContentCalendarSlotCreateForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @Schema(description = "平台账号 ID")
    private Long platformAccountId;

    @Schema(description = "增长目标 ID")
    private Long growthGoalId;

    @Schema(description = "选题 ID")
    private Long topicIdeaId;

    @Schema(description = "内容资产 ID")
    private Long contentItemId;

    @Schema(description = "Command ID")
    private Long commandId;

    @NotNull
    @Schema(description = "计划日期", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalDate slotDate;

    @Size(max = 16)
    @Schema(description = "计划时间")
    private String slotTime;

    @Schema(description = "计划发布时间")
    private LocalDateTime plannedPublishTime;

    @Size(max = 64)
    @Schema(description = "内容类型")
    private String contentType;

    @Size(max = 255)
    @Schema(description = "标题")
    private String title;

    @Schema(description = "扩展元数据 JSON 字符串，默认 {}")
    private String metaJson;
}
