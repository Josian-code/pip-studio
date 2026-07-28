package com.pip.studio.module.agent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 助手列表项。
 */
@Value
@Builder
@Schema(name = "AssistantItemVO", description = "助手列表项")
public class AssistantItemVO {

    @Schema(description = "项 ID")
    String id;

    @Schema(description = "色调")
    String tone;

    @Schema(description = "标签")
    List<String> tags;

    @Schema(description = "标题")
    String title;

    @Schema(description = "描述")
    String desc;

    @Schema(description = "操作列表")
    List<AssistantActionVO> actions;
}
