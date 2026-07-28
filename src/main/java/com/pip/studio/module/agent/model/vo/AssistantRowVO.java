package com.pip.studio.module.agent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 助手表格行。
 */
@Value
@Builder
@Schema(name = "AssistantRowVO", description = "助手表格行")
public class AssistantRowVO {

    @Schema(description = "行 ID")
    String id;

    @Schema(description = "标题")
    String title;

    @Schema(description = "账号名称")
    String account;

    @Schema(description = "状态")
    String status;

    @Schema(description = "时间")
    String time;

    @Schema(description = "摘要")
    String summary;

    @Schema(description = "操作列表")
    List<AssistantActionVO> actions;
}
