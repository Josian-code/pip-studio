package com.pip.studio.module.agent.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.agent.entity.TbAgentSession;
import com.pip.studio.module.agent.mapper.TbAgentSessionMapper;
import com.pip.studio.module.agent.entity.TbAgentTurn;
import com.pip.studio.module.agent.mapper.TbAgentTurnMapper;
import com.pip.studio.module.tool.service.ToolExecutionService;
import com.pip.studio.module.tool.service.ToolExecutionService.ToolExecutionStartRecord;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 轻量 Agent Runtime 事实记录服务。
 */
@Service
@RequiredArgsConstructor
public class AgentService {

    private static final String HOME_ASSISTANT_AGENT_KEY = "homeAssistant";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final TbAgentSessionMapper agentSessionMapper;
    private final TbAgentTurnMapper agentTurnMapper;
    private final ToolExecutionService toolExecutionService;
    private final WorkspaceService workspaceApplicationService;

    /**
     * 记录助手回合开始。
     *
     * @param userId       用户 ID
     * @param userName     用户名
     * @param sourceTurnId 来源助手轮次 ID
     * @param userMessage  用户消息
     * @return Agent 回合句柄
     */
    @Transactional(rollbackFor = Exception.class)
    public AgentTurnRecord startAssistantTurn(Long userId, String userName, Long sourceTurnId, String userMessage) {
        if (userId == null) {
            return null;
        }
        Long workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(userId, userName);
        TbAgentSession session = ensureHomeAssistantSession(workspaceId, userId);
        String traceId = UUID.randomUUID().toString();
        TbAgentTurn turn = new TbAgentTurn();
        turn.setWorkspaceId(workspaceId);
        turn.setAgentSessionId(session.getId());
        turn.setSourceTurnId(sourceTurnId == null ? 0L : sourceTurnId);
        turn.setUserId(userId);
        turn.setTurnSeq(nextTurnSeq(session.getId()));
        turn.setUserMessage(blankDefault(userMessage, ""));
        turn.setPlanJson("{}");
        turn.setAssistantText("");
        turn.setCardsJson("[]");
        turn.setStatus("running");
        turn.setTraceId(traceId);
        turn.setMetaJson("{}");
        turn.setCreateUserId(userId);
        turn.setUpdateUserId(userId);
        agentTurnMapper.insert(turn);
        return new AgentTurnRecord(workspaceId, session.getId(), turn.getId(), userId, traceId);
    }

    /**
     * 保存模型规划输出。
     *
     * @param record Agent 回合句柄
     * @param plan   规划 JSON
     */
    void recordAssistantPlan(AgentTurnRecord record, JsonNode plan) {
        if (record == null || record.agentTurnId() == null) {
            return;
        }
        TbAgentTurn turn = agentTurnMapper.selectById(record.agentTurnId());
        if (turn == null) {
            return;
        }
        turn.setPlanJson(toObjectJson(plan));
        turn.setUpdateUserId(record.userId());
        turn.setUpdateTime(LocalDateTime.now());
        agentTurnMapper.updateById(turn);
    }

    /**
     * 完成助手回合。
     *
     * @param record        Agent 回合句柄
     * @param assistantText 助手输出文本
     * @param cards         助手卡片
     * @param status        回合状态
     */
    void completeAssistantTurn(AgentTurnRecord record, String assistantText, JsonNode cards, String status) {
        if (record == null || record.agentTurnId() == null) {
            return;
        }
        TbAgentTurn turn = agentTurnMapper.selectById(record.agentTurnId());
        if (turn == null) {
            return;
        }
        turn.setAssistantText(blankDefault(assistantText, ""));
        turn.setCardsJson(toArrayJson(cards));
        turn.setStatus(blankDefault(status, "completed"));
        turn.setUpdateUserId(record.userId());
        turn.setUpdateTime(LocalDateTime.now());
        agentTurnMapper.updateById(turn);
    }

    /**
     * 记录工具调用开始。
     *
     * @param record            Agent 回合句柄
     * @param toolKey           工具 Key
     * @param toolDefinitionKey 工具定义 Key
     * @param input             工具输入
     * @param commandId         Command ID，可为空
     * @param traceId           Trace ID，可为空
     * @return 工具调用 ID
     */
    @Transactional(rollbackFor = Exception.class)
    Long startToolCall(
            AgentTurnRecord record,
            String toolKey,
            String toolDefinitionKey,
            JsonNode input,
            Long commandId,
            String traceId
    ) {
        if (record == null || record.agentTurnId() == null || toolKey == null || toolKey.isBlank()) {
            return null;
        }
        return toolExecutionService.startExecution(new ToolExecutionStartRecord(
                record.workspaceId(),
                record.agentSessionId(),
                record.agentTurnId(),
                record.userId(),
                commandId,
                null,
                toolKey,
                toolDefinitionKey,
                input,
                blankDefault(traceId, record.traceId())
        ));
    }

    /**
     * 完成工具调用记录。
     *
     * @param toolCallId 工具调用 ID
     * @param output     工具输出
     * @param observation 工具观察
     * @param status     状态
     * @param errorMessage 错误信息
     */
    void completeToolCall(Long toolCallId, JsonNode output, JsonNode observation, String status, String errorMessage) {
        if (toolCallId == null) {
            return;
        }
        toolExecutionService.completeExecution(toolCallId, output, observation, status, errorMessage);
    }

    private TbAgentSession ensureHomeAssistantSession(Long workspaceId, Long userId) {
        String sessionKey = "workspace:" + workspaceId + ":user:" + userId + ":agent:" + HOME_ASSISTANT_AGENT_KEY;
        TbAgentSession existing = agentSessionMapper.selectOne(new LambdaQueryWrapper<TbAgentSession>()
                .eq(TbAgentSession::getWorkspaceId, workspaceId)
                .eq(TbAgentSession::getUserId, userId)
                .eq(TbAgentSession::getAgentKey, HOME_ASSISTANT_AGENT_KEY)
                .eq(TbAgentSession::getSessionKey, sessionKey)
                .eq(TbAgentSession::getStatus, "active")
                .last("limit 1"));
        if (existing != null) {
            return existing;
        }
        TbAgentSession session = new TbAgentSession();
        session.setWorkspaceId(workspaceId);
        session.setUserId(userId);
        session.setAgentKey(HOME_ASSISTANT_AGENT_KEY);
        session.setSessionKey(sessionKey);
        session.setStatus("active");
        session.setSummaryJson("{}");
        session.setStateJson("{}");
        session.setTraceId(UUID.randomUUID().toString());
        session.setMetaJson("{}");
        session.setCreateUserId(userId);
        session.setUpdateUserId(userId);
        agentSessionMapper.insert(session);
        return session;
    }

    private Long nextTurnSeq(Long agentSessionId) {
        Long count = agentTurnMapper.selectCount(new LambdaQueryWrapper<TbAgentTurn>()
                .eq(TbAgentTurn::getAgentSessionId, agentSessionId));
        return count + 1;
    }

    private String toObjectJson(JsonNode value) {
        return toJson(value, "{}");
    }

    private String toArrayJson(JsonNode value) {
        return toJson(value, "[]");
    }

    private String toJson(JsonNode value, String defaultValue) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return defaultValue;
        }
        if ("{}".equals(defaultValue) && !value.isObject()) {
            return defaultValue;
        }
        if ("[]".equals(defaultValue) && !value.isArray()) {
            return defaultValue;
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(value);
        } catch (Exception ex) {
            return defaultValue;
        }
    }

    private String blankDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    /**
     * Agent 回合事实句柄。
     */
    public record AgentTurnRecord(Long workspaceId, Long agentSessionId, Long agentTurnId, Long userId, String traceId) {
    }
}
