package com.pip.studio.module.agent.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.agent.entity.TbAgentSession;
import com.pip.studio.module.agent.entity.TbAgentTurn;
import com.pip.studio.module.agent.mapper.TbAgentSessionMapper;
import com.pip.studio.module.agent.mapper.TbAgentTurnMapper;
import com.pip.studio.module.agent.model.dto.AssistantExecutionPayload;
import com.pip.studio.module.agent.model.dto.AssistantTarget;
import com.pip.studio.module.agent.model.vo.AssistantSessionVO;
import com.pip.studio.module.agent.model.vo.AssistantSessionsVO;
import com.pip.studio.module.tool.service.ToolExecutionService;
import com.pip.studio.module.tool.service.ToolExecutionService.ToolExecutionStartRecord;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** 仅以当前 Workspace 成员的会话和轮次为事实。写事务不跨模型调用。 */
@Service
@RequiredArgsConstructor
public class AgentService {
    /** 首页与侧栏使用同一个 Agent 标识，沿用已有会话。 */
    private static final String HOME = "homeAssistant";
    /** 个人偏好与普通聊天隔离，不能作为会话打开。 */
    private static final String PREFERENCE = "assistantPreference";
    /** 会话列表默认读取最近 30 个。 */
    private static final int PAGE = 30;
    /** 已受理但未收口的云端调用最长保留 5 分钟。 */
    private static final int CLOUD_MINUTES = 5;
    private final TbAgentSessionMapper agentSessionMapper;
    private final TbAgentTurnMapper agentTurnMapper;
    private final ToolExecutionService toolExecutionService;
    private final ObjectMapper mapper;

    private LambdaQueryWrapper<TbAgentSession> sessions(WorkspaceRequestContext ctx, String key) {
        return new LambdaQueryWrapper<TbAgentSession>()
                .eq(TbAgentSession::getWorkspaceId, ctx.getWorkspaceId())
                .eq(TbAgentSession::getUserId, ctx.getOperatorUserId())
                .eq(TbAgentSession::getAgentKey, key).eq(TbAgentSession::getStatus, "active");
    }

    private LambdaQueryWrapper<TbAgentTurn> turns(WorkspaceRequestContext ctx) {
        return new LambdaQueryWrapper<TbAgentTurn>()
                .eq(TbAgentTurn::getWorkspaceId, ctx.getWorkspaceId())
                .eq(TbAgentTurn::getUserId, ctx.getOperatorUserId());
    }

    void lock(WorkspaceRequestContext ctx) {
        agentSessionMapper.lockOwner(ctx.getWorkspaceId(), ctx.getOperatorUserId());
    }

    private TbAgentSession preference(WorkspaceRequestContext ctx) {
        return agentSessionMapper.selectOne(sessions(ctx, PREFERENCE).last("limit 1"));
    }

    private TbAgentSession find(WorkspaceRequestContext ctx, Long id) {
        var session = agentSessionMapper.selectOne(sessions(ctx, HOME).eq(id != null, TbAgentSession::getId, id)
                .orderByDesc(TbAgentSession::getUpdateTime, TbAgentSession::getId).last("limit 1"));
        if (id != null && session == null) throw new BusinessException(Code.ASSISTANT_SESSION_INVALID);
        return session;
    }

    AssistantTarget target(JsonNode data) {
        var node = data.path("target");
        if (node.isMissingNode() || node.isNull()) return AssistantTarget.PLATFORM;
        return mapper.convertValue(node, AssistantTarget.class);
    }

    private AssistantSessionVO summary(TbAgentSession session) {
        if (session == null) return new AssistantSessionVO(null, "", "", AssistantTarget.PLATFORM, 0L, "");
        var state = AgentPayloads.parseObject(session.getStateJson());
        boolean preference = PREFERENCE.equals(session.getAgentKey());
        return new AssistantSessionVO(preference ? null : session.getId().toString(), state.path("title").asText("历史对话"),
                Objects.toString(session.getUpdateTime(), ""), target(state),
                Objects.requireNonNullElse(session.getVersion(), 0L), state.path("status").asText(""));
    }

    /** 只读本人会话和默认偏好。offset 为数据库偏移量。 */
    public AssistantSessionsVO list(WorkspaceRequestContext ctx, int offset) {
        if (offset < 0 || offset > 1000000) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        var rows = agentSessionMapper.selectList(sessions(ctx, HOME)
                .orderByDesc(TbAgentSession::getUpdateTime, TbAgentSession::getId)
                .last("limit " + (PAGE + 1) + " offset " + offset));
        boolean more = rows.size() > PAGE;
        if (more) rows.removeLast();
        return new AssistantSessionsVO(rows.stream().map(this::summary).toList(), more, summary(preference(ctx)));
    }

    AssistantSessionVO session(WorkspaceRequestContext ctx, Long id) {
        return summary(find(ctx, id));
    }

    private TbAgentSession insert(WorkspaceRequestContext ctx, String kind, String key, AssistantTarget target) {
        TbAgentSession row = new TbAgentSession();
        row.setUserId(ctx.getOperatorUserId());
        row.setWorkspaceId(ctx.getWorkspaceId());
        row.setAgentKey(kind);
        row.setSessionKey(key);
        row.setStatus("active");
        row.setVersion(0L);
        row.setSummaryJson("{}");
        row.setStateJson(mapper.createObjectNode().put("title", "新对话").set("target", mapper.valueToTree(target)).toString());
        row.setTraceId(UUID.randomUUID().toString());
        row.setMetaJson("{}");
        row.setUpdateUserId(ctx.getOperatorUserId());
        row.setCreateUserId(ctx.getOperatorUserId());
        row.setUpdateTime(LocalDateTime.now());
        agentSessionMapper.insert(row);
        return row;
    }

    private TbAgentSession createLocked(WorkspaceRequestContext ctx, String requestId) {
        String key = "assistant:" + ctx.getWorkspaceId() + ":" + ctx.getOperatorUserId() + ":" + requestId;
        var existing = agentSessionMapper.selectOne(sessions(ctx, HOME).eq(TbAgentSession::getSessionKey, key));
        if (existing != null) return existing;
        return insert(ctx, HOME, key, summary(preference(ctx)).target());
    }

    /** 首次发送前按客户端稳定请求键幂等创建会话，保留其他会话与消息。 */
    @Transactional(rollbackFor = Exception.class)
    public AssistantSessionVO create(WorkspaceRequestContext ctx, String requestId) {
        if (requestId == null) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        lock(ctx);
        return summary(createLocked(ctx, AssistantExecutionPayload.key(requestId)));
    }

    private void update(TbAgentSession row, ObjectNode state) {
        row.setStateJson(state.toString());
        row.setUpdateTime(LocalDateTime.now());
        row.setUpdateUserId(row.getUserId());
        if (agentSessionMapper.updateById(row) != 1) throw new BusinessException(Code.ASSISTANT_REQUEST_CONFLICT);
    }

    /** 修改本人在本空间的默认执行器或某个会话的偏好；多端冲突拒绝覆盖。 */
    @Transactional(rollbackFor = Exception.class)
    public AssistantSessionVO prefer(WorkspaceRequestContext ctx, Long sessionId, AssistantTarget target, Long version) {
        if (target == null || version == null) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        lock(ctx);
        var row = sessionId == null ? preference(ctx) : find(ctx, sessionId);
        if (!Objects.equals(summary(row).version(), version)) throw new BusinessException(Code.ASSISTANT_SCOPE_CHANGED);
        if (row == null) row = insert(ctx, PREFERENCE, PREFERENCE + ":" + ctx.getWorkspaceId() + ":" + ctx.getOperatorUserId(), target);
        var state = AgentPayloads.parseObject(row.getStateJson());
        state.set("target", mapper.valueToTree(target));
        update(row, state);
        return summary(agentSessionMapper.selectById(row.getId()));
    }

    List<TbAgentTurn> history(WorkspaceRequestContext ctx, Long sessionId, Long beforeSeq, int limit) {
        if (sessionId == null) return List.of();
        return agentTurnMapper.visibleTurns(ctx.getWorkspaceId(), ctx.getOperatorUserId(), sessionId, beforeSeq, limit);
    }

    TbAgentTurn detail(WorkspaceRequestContext ctx, String requestId) {
        if (requestId == null) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        var row = agentTurnMapper.selectOne(turns(ctx).eq(TbAgentTurn::getTraceId, AssistantExecutionPayload.key(requestId))
                .eq(TbAgentTurn::getSourceTurnId, 0L).last("limit 1"));
        if (row != null) find(ctx, row.getAgentSessionId());
        return row;
    }

    /** 先占用请求键，再允许调用执行器；重复请求只读取已受理结果。 */
    @Transactional(rollbackFor = Exception.class)
    public Accepted begin(WorkspaceRequestContext ctx, AssistantExecutionPayload payload, String deviceName) {
        lock(ctx);
        String fingerprint = DigestUtil.sha256Hex(mapper.valueToTree(payload).toString());
        var previous = detail(ctx, payload.requestId());
        if (previous != null) {
            if (!fingerprint.equals(AgentPayloads.parseObject(previous.getMetaJson()).path("fingerprint").asText())) {
                throw new BusinessException(Code.ASSISTANT_REQUEST_CONFLICT);
            }
            return new Accepted(handle(previous), previous, summary(find(ctx, previous.getAgentSessionId())));
        }
        if (agentTurnMapper.clearedRequest(ctx.getWorkspaceId(), ctx.getOperatorUserId(), payload.requestId())) {
            throw new BusinessException(Code.ASSISTANT_REQUEST_CONFLICT, "原对话已清除，请在新对话中重新提问。");
        }
        // 空白会话和首轮同事务提交。首次发送绝不猜测用户最近打开的是哪一段对话。
        var row = payload.sessionId() == null ? createLocked(ctx, payload.requestId()) : find(ctx, payload.sessionId());
        if (payload.sessionVersion() != null && !Objects.equals(payload.sessionVersion(), summary(row).version())) {
            throw new BusinessException(Code.ASSISTANT_SCOPE_CHANGED, "这段对话已在别处更新，请重新查询后再发送。");
        }
        var last = agentTurnMapper.selectOne(turns(ctx).eq(TbAgentTurn::getAgentSessionId, row.getId())
                .isNotNull(TbAgentTurn::getTurnSeq).orderByDesc(TbAgentTurn::getTurnSeq, TbAgentTurn::getId).last("limit 1"));
        if (last != null && "running".equals(last.getStatus()) && Long.valueOf(0).equals(last.getSourceTurnId())) {
            if (last.getUpdateTime() != null && last.getUpdateTime().isAfter(LocalDateTime.now().minusMinutes(CLOUD_MINUTES))
                    || AgentPayloads.parseObject(last.getMetaJson()).hasNonNull("jobId")) {
                throw new BusinessException(Code.ASSISTANT_TURN_ACTIVE);
            }
            last.setStatus("failed");
            agentTurnMapper.updateById(last);
        }
        var state = AgentPayloads.parseObject(row.getStateJson());
        if (last == null) state.put("title", payload.message().lines().findFirst().orElse("新对话")
                .codePoints().limit(32).collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString());
        if (payload.initialTarget() != null) state.set("target", mapper.valueToTree(payload.initialTarget()));
        else if (payload.rememberTarget() && payload.shortcut() == null) state.set("target", mapper.valueToTree(payload.target()));
        state.put("status", "running");
        update(row, state);
        var meta = mapper.createObjectNode().put("fingerprint", fingerprint).put("deviceName", deviceName);
        meta.set("target", mapper.valueToTree(payload.shortcut() == null ? payload.target() : AssistantTarget.PLATFORM));
        if (payload.shortcut() != null) meta.put("shortcut", payload.shortcut());
        meta.put("selection", payload.selection() != null);
        meta.set("references", mapper.valueToTree(payload.contextRefs().stream().map(ref -> ref.label()).toList()));
        TbAgentTurn turn = new TbAgentTurn();
        turn.setWorkspaceId(ctx.getWorkspaceId());
        turn.setAgentSessionId(row.getId());
        turn.setSourceTurnId(0L);
        turn.setUserId(ctx.getOperatorUserId());
        turn.setTurnSeq(last == null ? 1L : last.getTurnSeq() + 1);
        turn.setUserMessage(payload.message());
        turn.setPlanJson("{}");
        turn.setAssistantText("");
        turn.setCardsJson("[]");
        turn.setStatus("running");
        turn.setTraceId(payload.requestId());
        turn.setMetaJson(meta.toString());
        turn.setCreateUserId(ctx.getOperatorUserId());
        turn.setUpdateUserId(ctx.getOperatorUserId());
        agentTurnMapper.insert(turn);
        return new Accepted(handle(turn), null, summary(agentSessionMapper.selectById(row.getId())));
    }

    AgentTurnRecord handle(TbAgentTurn row) {
        return new AgentTurnRecord(row.getWorkspaceId(), row.getAgentSessionId(), row.getId(), row.getUserId(), row.getTraceId());
    }

    private LambdaUpdateWrapper<TbAgentTurn> running(AgentTurnRecord record) {
        return new LambdaUpdateWrapper<TbAgentTurn>().eq(TbAgentTurn::getWorkspaceId, record.workspaceId())
                .eq(TbAgentTurn::getUserId, record.userId()).eq(TbAgentTurn::getAgentSessionId, record.agentSessionId())
                .eq(TbAgentTurn::getId, record.agentTurnId()).eq(TbAgentTurn::getStatus, "running")
                .set(TbAgentTurn::getUpdateTime, LocalDateTime.now());
    }

    void assertRunning(AgentTurnRecord record) {
        var turn = agentTurnMapper.selectOne(new LambdaQueryWrapper<TbAgentTurn>().select(TbAgentTurn::getPlanJson)
                .eq(TbAgentTurn::getId, record.agentTurnId()).eq(TbAgentTurn::getAgentSessionId, record.agentSessionId())
                .eq(TbAgentTurn::getWorkspaceId, record.workspaceId()).eq(TbAgentTurn::getUserId, record.userId())
                .eq(TbAgentTurn::getStatus, "running"));
        if (turn == null || AgentPayloads.parseObject(turn.getPlanJson()).path("cancelRequested").asBoolean())
            throw new BusinessException(Code.JOB_CANCELED);
    }

    void recordAssistantPlan(AgentTurnRecord record, JsonNode plan) {
        if (agentTurnMapper.update(null, running(record).set(TbAgentTurn::getPlanJson, plan.toString())) != 1)
            throw new BusinessException(Code.JOB_CANCELED);
    }

    void annotate(AgentTurnRecord record, String key, String value) {
        var row = agentTurnMapper.selectById(record.agentTurnId());
        var meta = AgentPayloads.parseObject(row.getMetaJson()).put(key, value);
        if (agentTurnMapper.update(null, running(record).set(TbAgentTurn::getMetaJson, meta.toString())) != 1)
            throw new BusinessException(Code.JOB_CANCELED);
    }

    void bindJob(AgentTurnRecord record, Long jobId, ObjectNode plan) {
        var row = agentTurnMapper.selectById(record.agentTurnId());
        var meta = AgentPayloads.parseObject(row.getMetaJson()).put("jobId", jobId.toString());
        if (plan.hasNonNull("modelLabel")) meta.set("modelLabel", plan.remove("modelLabel"));
        if (agentTurnMapper.update(null, running(record).set(TbAgentTurn::getPlanJson, plan.toString())
                .set(TbAgentTurn::getMetaJson, meta.toString())) != 1) throw new BusinessException(Code.JOB_CANCELED);
    }

    /** 按原始会话、身份和运行状态提交唯一终态，不能用迟到的结果覆盖停止操作。 */
    @Transactional(rollbackFor = Exception.class)
    public boolean completeAssistantTurn(AgentTurnRecord record, String text, JsonNode cards, String status) {
        agentSessionMapper.lockOwner(record.workspaceId(), record.userId());
        int count = agentTurnMapper.update(null, running(record)
                .set(TbAgentTurn::getAssistantText, Objects.toString(text, ""))
                .set(TbAgentTurn::getCardsJson, cards == null ? "[]" : cards.toString())
                .set(TbAgentTurn::getStatus, status).set(TbAgentTurn::getPlanJson, "{}"));
        if (count != 1) return false;
        var session = agentSessionMapper.selectById(record.agentSessionId());
        update(session, AgentPayloads.parseObject(session.getStateJson()).put("status", status));
        return true;
    }

    /** 已明确确认清除的本人对话作逻辑删除，不删除作品、任务或其他空间的历史。 */
    @Transactional(rollbackFor = Exception.class)
    public int clear(WorkspaceRequestContext ctx, Long sessionId) {
        if (sessionId == null) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        lock(ctx);
        find(ctx, sessionId);
        if (agentTurnMapper.exists(turns(ctx).eq(TbAgentTurn::getAgentSessionId, sessionId)
                .eq(TbAgentTurn::getSourceTurnId, 0).eq(TbAgentTurn::getStatus, "running"))) {
            throw new BusinessException(Code.ASSISTANT_TURN_ACTIVE);
        }
        int deleted = agentTurnMapper.delete(turns(ctx).eq(TbAgentTurn::getAgentSessionId, sessionId));
        agentSessionMapper.delete(sessions(ctx, HOME).eq(TbAgentSession::getId, sessionId));
        return deleted;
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
                AgentPayloads.blankDefault(traceId, record.traceId())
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

    /** 原始身份由服务端持有，客户端无法构造工具权限。 */
    public record AgentTurnRecord(Long workspaceId, Long agentSessionId, Long agentTurnId, Long userId, String traceId) {}

    /** 重复请求返回原轮次，只允许首次请求产生外部调用。 */
    record Accepted(AgentTurnRecord record, TbAgentTurn replay, AssistantSessionVO session) {}
}
