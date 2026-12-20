package com.pip.studio.module.agent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 助手展示卡片。
 */
@Value
@Builder
@Schema(name = "AssistantCardVO", description = "助手展示卡片")
public class AssistantCardVO {

    @Schema(description = "卡片类型")
    String kind;

    @Schema(description = "色调")
    String tone;

    @Schema(description = "标题")
    String title;

    @Schema(description = "描述")
    String desc;

    @Schema(description = "正文")
    String body;

    @Schema(description = "表格列")
    List<AssistantColumnVO> columns;

    @Schema(description = "表格行")
    List<AssistantRowVO> rows;

    @Schema(description = "列表项")
    List<AssistantItemVO> items;

    @Schema(description = "操作列表")
    List<AssistantActionVO> actions;

    @Schema(description = "关联 Command ID")
    @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING)
    Long commandId;

    @Schema(description = "关联 Command 类型")
    String commandType;

    @Schema(description = "关联 Command 状态")
    String commandStatus;

    @Schema(description = "关联 Command 风险等级")
    String commandRiskLevel;

    @Schema(description = "Trace ID")
    String traceId;

    @Schema(description = "关联 Job 状态")
    String jobStatus;

    /** 精确候选的对比及采用基线，仅 edit 卡片返回。 */
    String contentItemId;
    String baseBodyId;
    String baseItemVersion;
    String baseBodyHash;
    String candidateId;
    Boolean adopted;
    String documentHash;
    String original;
    String replacement;
    AssistantSelectionVO selection;
}
