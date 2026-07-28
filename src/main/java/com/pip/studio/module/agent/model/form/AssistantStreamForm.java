package com.pip.studio.module.agent.model.form;

import com.pip.studio.module.agent.model.dto.AssistantExecutionHistoryItem;
import com.pip.studio.module.agent.model.dto.AssistantExecutionPayload;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 助手流式问答请求。
 */
@Data
@Schema(name = "AssistantStreamForm", description = "助手流式问答请求")
public class AssistantStreamForm {

    @Schema(description = "用户消息")
    private String message;

    @Schema(description = "最近对话历史")
    private List<AssistantHistoryEntryForm> history;

    /**
     * 转为助手执行负载。
     *
     * @return 执行负载
     */
    public AssistantExecutionPayload toExecutionPayload() {
        List<AssistantExecutionHistoryItem> historyItems = new ArrayList<>();
        if (history != null) {
            for (AssistantHistoryEntryForm item : history) {
                if (item == null) {
                    continue;
                }
                historyItems.add(new AssistantExecutionHistoryItem(item.getRole(), item.getContent()));
            }
        }
        return new AssistantExecutionPayload(message, historyItems);
    }
}
