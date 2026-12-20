package com.pip.studio.module.agent.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 助手历史响应。
 */
@Value
@Builder
@Schema(name = "AssistantHistoryVO", description = "助手历史响应")
public class AssistantHistoryVO {

    @Schema(description = "是否请求成功")
    Boolean ok;

    @Schema(description = "当前会话")
    AssistantSessionVO session;
    @Schema(description = "可继续向前读取")
    Boolean hasMore;

    @Schema(description = "历史轮次")
    List<AssistantHistoryItemVO> items;
}
