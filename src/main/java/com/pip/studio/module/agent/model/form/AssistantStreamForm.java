package com.pip.studio.module.agent.model.form;

import com.pip.studio.module.agent.model.dto.AssistantExecutionPayload;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import com.pip.studio.module.agent.model.dto.AssistantReference;
import com.pip.studio.module.agent.model.dto.AssistantTarget;
import com.pip.studio.module.content.model.dto.ContentEditSelectionDTO;

import java.util.List;

/**
 * 助手流式问答请求。
 */
@Data
@Schema(name = "AssistantStreamForm", description = "助手流式问答请求")
public class AssistantStreamForm {

    @Schema(description = "当前工作空间")
    private Long workspaceId;
    @Schema(description = "已有会话标识")
    private Long sessionId;
    @Schema(description = "发送时当前会话的版本，防止较旧页面覆盖新选择")
    private Long sessionVersion;
    @Schema(description = "平台聊天模型和本轮输入的报价摘要")
    private String confirmedQuote;
    @Schema(description = "幂等请求键，8 至 80 位")
    private String requestId;
    @Schema(description = "执行器与配对设备")
    private AssistantTarget target;
    @Schema(description = "新对话首轮为快捷查询或仅本次时，保留用户为本对话明确选择的执行器")
    private AssistantTarget initialTarget;
    @Schema(description = "本轮明确引用的文本，最多 8 份")
    private List<AssistantReference> contextRefs;
    @Schema(description = "已核对本轮目标、资料及费用来源")
    private Boolean confirmed;
    @Schema(description = "本轮后更新会话的默认目标")
    private Boolean rememberTarget;
    @Schema(description = "用户点击的快捷提问，文本修改后取消")
    private String shortcut;
    @Schema(description = "改稿时当前保存版本与精确选区")
    private ContentEditSelectionDTO selection;

    @Schema(description = "平台改稿原报价")
    private Long editCommandId;
    @Schema(description = "用户看到的报价范围摘要")
    private String editScopeHash;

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
        // 浏览器旧版历史仅保留传入兼容性，执行时从本人会话读取。
        return new AssistantExecutionPayload(message, initialTarget, sessionId, requestId, target, contextRefs,
                Boolean.TRUE.equals(confirmed), shortcut, selection, !Boolean.FALSE.equals(rememberTarget),
                editCommandId, editScopeHash, confirmedQuote, sessionVersion);
    }
}
