package com.pip.studio.module.agent.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.agent.model.dto.AssistantExecutionHistoryItem;
import com.pip.studio.module.agent.model.dto.AssistantExecutionPayload;
import com.pip.studio.module.agent.model.vo.AssistantActionVO;
import com.pip.studio.module.agent.model.vo.AssistantCardVO;
import com.pip.studio.module.agent.model.vo.AssistantClearVO;
import com.pip.studio.module.agent.model.vo.AssistantColumnVO;
import com.pip.studio.module.agent.model.vo.AssistantHistoryItemVO;
import com.pip.studio.module.agent.model.vo.AssistantHistoryVO;
import com.pip.studio.module.agent.model.vo.AssistantItemVO;
import com.pip.studio.module.agent.model.vo.AssistantRowVO;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountPublishCredentialDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.ai.service.TextModelRuntimeService;
import com.pip.studio.module.content.model.dto.ArticleWorkspaceRowDTO;
import com.pip.studio.module.content.model.vo.ArticleDraftQuotaVO;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.agent.entity.TbAssistantTurn;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobTaskRowDTO;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserReferenceService;
import com.pip.studio.module.agent.mapper.TbAssistantTurnMapper;
import com.pip.studio.module.agent.service.AgentService;
import com.pip.studio.module.agent.service.AgentService.AgentTurnRecord;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.model.dto.WorkspaceShellDTO;
import com.pip.studio.module.operation.service.ArticleWorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 助手服务，负责首页智能问答、工具卡片和历史轮次。
 */
@Service
@RequiredArgsConstructor
public class AssistantService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * 助手消息时间展示格式。
     */
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /**
     * 模型返回 JSON 对象提取规则。
     */
    private static final Pattern JSON_OBJECT_PATTERN = Pattern.compile("\\{.*}", Pattern.DOTALL);
    /**
     * 助手可调用函数集合。
     */
    private static final Set<String> ASSISTANT_FUNCTIONS = Set.of(
            "today_articles",
            "inspirations",
            "pending_publish",
            "account_status",
            "recent_drafts",
            "creation",
            "chat"
    );
    /**
     * 助手支持的时间范围集合。
     */
    private static final Set<String> TIME_RANGES = Set.of("today", "morning", "afternoon", "evening");
    /**
     * 支持 limit 参数的助手函数集合。
     */
    private static final Set<String> LIMIT_FUNCTIONS = Set.of("today_articles", "inspirations", "pending_publish", "recent_drafts");
    /**
     * 查询文本中的泛化词过滤集合。
     */
    private static final List<String> GENERIC_QUERY_WORDS = List.of(
            "帮我",
            "查询",
            "查一下",
            "查",
            "看看",
            "看一下",
            "给我",
            "最新",
            "最近",
            "第一条",
            "一条",
            "记录",
            "内容",
            "文章",
            "作品",
            "草稿"
    );
    private final TbAssistantTurnMapper assistantTurnMapper;
    private final UserReferenceService userReferenceService;
    private final PlatformAccountService platformAccountService;
    private final ContentService contentApplicationService;
    private final ArticleWorkspaceService articleWorkspaceService;
    private final JobService jobApplicationService;
    private final TextModelRuntimeService textModelRuntimeService;
    private final WorkspaceService workspaceApplicationService;
    private final CommandService commandApplicationService;
    private final AgentService agentApplicationService;

    /**
     * 查询当前用户最近的助手历史。
     *
     * @param user  当前用户引用快照
     * @param limit 返回数量
     * @return 历史响应
     */
    public AssistantHistoryVO historyPayload(UserRefDTO user, Integer limit) {
        return AssistantHistoryVO.builder()
                .ok(true)
                .items(toHistoryItems(listRecentTurns(user.userId(), limit)))
                .build();
    }

    /**
     * 查询当前用户最近的助手历史。
     *
     * @param userId 当前用户 ID
     * @param limit  返回数量
     * @return 历史响应
     */
    public AssistantHistoryVO historyPayload(Long userId, Integer limit) {
        return historyPayload(requireUser(userId), limit);
    }

    /**
     * 清空当前用户助手历史。
     *
     * @param user 当前用户引用快照
     * @return 清空响应
     */
    @Transactional(rollbackFor = Exception.class)
    public AssistantClearVO clearPayload(UserRefDTO user) {
        CommandRefDTO command = createAssistantClearCommand(user);
        int deleted = assistantTurnMapper.delete(new LambdaQueryWrapper<TbAssistantTurn>()
                .eq(TbAssistantTurn::getUserId, user.userId()));
        return AssistantClearVO.builder()
                .ok(true)
                .deleted(deleted)
                .commandId(command == null ? null : command.commandId())
                .commandStatus(command == null ? "" : AgentPayloads.valueOrEmpty(command.status()))
                .traceId(command == null ? "" : AgentPayloads.valueOrEmpty(command.traceId()))
                .build();
    }

    /**
     * 清空当前用户助手历史。
     *
     * @param userId 当前用户 ID
     * @return 清空响应
     */
    @Transactional(rollbackFor = Exception.class)
    public AssistantClearVO clearPayload(Long userId) {
        return clearPayload(requireUser(userId));
    }

    /**
     * 输出助手事件流。
     *
     * @param user         当前用户引用快照
     * @param payload      执行负载
     * @param outputStream 响应输出流
     * @throws IOException 输出失败时抛出
     */
    public void writeAssistantEvents(UserRefDTO user, AssistantExecutionPayload payload, OutputStream outputStream) throws IOException {
        try {
            executeAssistantEvents(user, payload == null ? AssistantExecutionPayload.empty() : payload, event -> {
                try {
                    outputStream.write((toJsonString(event) + "\n").getBytes(StandardCharsets.UTF_8));
                    outputStream.flush();
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
            });
        } catch (UncheckedIOException ex) {
            throw ex.getCause();
        }
    }

    /**
     * 输出助手事件流。
     *
     * @param userId       当前用户 ID
     * @param payload      执行负载
     * @param outputStream 响应输出流
     * @throws IOException 输出失败时抛出
     */
    public void writeAssistantEvents(Long userId, AssistantExecutionPayload payload, OutputStream outputStream) throws IOException {
        writeAssistantEvents(requireUser(userId), payload, outputStream);
    }

    private UserRefDTO requireUser(Long userId) {
        UserRefDTO user = userReferenceService.userRef(userId);
        if (user != null) {
            return user;
        }
        throw new BusinessException(Code.USER_NOT_FOUND);
    }

    /**
     * 执行助手问答并生成事件列表。
     *
     * @param user    当前用户引用快照
     * @param payload 执行负载
     * @return 事件列表
     */
    List<ObjectNode> runAssistantEvents(UserRefDTO user, AssistantExecutionPayload payload) {
        List<ObjectNode> events = new ArrayList<>();
        executeAssistantEvents(user, payload == null ? AssistantExecutionPayload.empty() : payload, events::add);
        return events;
    }

    /**
     * 执行助手问答并通过事件接收器实时输出。
     *
     * @param user    当前用户引用快照
     * @param payload 执行负载
     * @param sink    事件接收器
     */
    private void executeAssistantEvents(UserRefDTO user, AssistantExecutionPayload payload, EventSink sink) {
        String message = cleanText(payload.message());
        List<ObjectNode> history = normalizeHistory(payload.history());
        if (message.isBlank()) {
            sink.emit(errorEvent("请输入你要做的事情。"));
            sink.emit(doneEvent());
            return;
        }

        Long turnId = createTurn(user.userId(), message);
        AgentTurnRecord agentTurn = startAgentTurn(user, turnId, message);
        UserRefDTO userRef = user;
        StringBuilder assistantText = new StringBuilder();
        ArrayNode cards = arrayNode();
        AssistantRunClock clock = new AssistantRunClock();
        try {
            if (!plannerModelReady(userRef)) {
                ObjectNode card = modelMissingCard();
                cards.add(card);
                clock.waitForMinimum();
                appendTextEvents(sink, assistantText, "需要先配置模型。现在所有对话都会先由模型理解意图，再决定是否调用工具。");
                sink.emit(cardEvent(card));
                completeTurn(turnId, user.userId(), assistantText.toString(), cards, "completed", agentTurn);
                sink.emit(doneEvent());
                return;
            }

            sink.emit(statusEvent("正在让模型理解你的问题"));
            clock.pause(220);
            sink.emit(statusEvent("正在读取你的账号和内容"));
            ObjectNode context = buildUserContext(user);
            ObjectNode plan = chooseFunctionWithModel(user, context, message, history);
            recordAgentPlan(agentTurn, plan);
            String intent = nodeText(plan, "function");
            ObjectNode arguments = objectField(plan, "arguments");
            sink.emit(statusEvent(toolStatus(intent)));
            AssistantCommand assistantCommand = createAssistantCommand(turnId, user, context, message, intent, arguments, agentTurn);

            if (isToolIntent(intent)) {
                clock.pause(250);
                Long toolCallId = startAgentToolCall(agentTurn, intent, arguments, assistantCommand);
                try {
                    ToolResult toolResult = toolTextAndCard(intent, user, context, arguments, assistantCommand);
                    cards.add(toolCard(toolResult));
                    completeAgentToolCall(toolCallId, toolResult, assistantCommand);
                    clock.waitForMinimum();
                    appendTextEvents(sink, assistantText, toolResult.text());
                    sink.emit(cardEvent(toolCard(toolResult)));
                } catch (Exception ex) {
                    completeAgentToolCallError(toolCallId, ex);
                    throw ex;
                }
            } else {
                clock.waitForMinimum();
                String userPrompt = joinNonBlank(historyPrompt(history), "用户当前问题：" + message);
                textModelRuntimeService.streamText(
                        userRef,
                        chatModelRole(userRef),
                        chatSystemPrompt(context),
                        userPrompt,
                        0.7,
                        1200,
                        90,
                        chunk -> appendTextEvents(sink, assistantText, chunk, 10)
                );
            }

            completeTurn(turnId, user.userId(), assistantText.toString(), cards, "completed", agentTurn);
        } catch (UncheckedIOException ex) {
            throw ex;
        } catch (Exception ex) {
            clock.waitForMinimum();
            if (isModelConnectionError(ex)) {
                String text = "模型连接失败，我没有绕过模型继续处理。先检查模型配置后再试。";
                ObjectNode card = modelErrorCard();
                cards.add(card);
                appendTextEvents(sink, assistantText, text);
                sink.emit(cardEvent(card));
                completeTurn(turnId, user.userId(), assistantText.toString(), cards, "failed", agentTurn);
            } else {
                completeTurn(turnId, user.userId(), assistantText.toString(), cards, "failed", agentTurn);
                sink.emit(errorEvent("智能问答处理失败：" + ex.getMessage()));
            }
        }
        sink.emit(doneEvent());
    }

    /**
     * 创建运行中的助手轮次。
     *
     * @param userId      用户 ID
     * @param userMessage 用户消息
     * @return 轮次 ID
     */
    private Long createTurn(Long userId, String userMessage) {
        TbAssistantTurn turn = new TbAssistantTurn();
        turn.setUserId(userId);
        turn.setUserMessage(userMessage);
        turn.setAssistantText("");
        turn.setCardsJson("[]");
        turn.setStatus("running");
        turn.setCreateTime(LocalDateTime.now());
        turn.setUpdateTime(LocalDateTime.now());
        assistantTurnMapper.insert(turn);
        return turn.getId();
    }

    /**
     * 完成助手轮次。
     *
     * @param turnId        轮次 ID
     * @param userId        用户 ID
     * @param assistantText 助手文本
     * @param cards         助手卡片
     * @param status        状态
     */
    private void completeTurn(Long turnId, Long userId, String assistantText, ArrayNode cards, String status) {
        TbAssistantTurn turn = assistantTurnMapper.selectOne(new LambdaQueryWrapper<TbAssistantTurn>()
                .eq(TbAssistantTurn::getId, turnId)
                .eq(TbAssistantTurn::getUserId, userId)
                .last("limit 1"));
        if (turn == null) {
            return;
        }
        turn.setAssistantText(AgentPayloads.valueOrEmpty(assistantText));
        turn.setCardsJson(toJsonString(cards == null ? arrayNode() : cards));
        turn.setStatus(AgentPayloads.blankDefault(status, "completed"));
        turn.setUpdateTime(LocalDateTime.now());
        assistantTurnMapper.updateById(turn);
    }

    private void completeTurn(Long turnId, Long userId, String assistantText, ArrayNode cards, String status, AgentTurnRecord agentTurn) {
        completeTurn(turnId, userId, assistantText, cards, status);
        completeAgentTurn(agentTurn, assistantText, cards, status);
    }

    /**
     * 查询最近已结束的助手轮次。
     *
     * @param userId 用户 ID
     * @param limit  返回数量
     * @return 历史轮次数组
     */
    private List<TbAssistantTurn> listRecentTurns(Long userId, Integer limit) {
        int safeLimit = clamp(limit == null ? 20 : limit, 1, 50);
        List<TbAssistantTurn> rows = assistantTurnMapper.selectList(new LambdaQueryWrapper<TbAssistantTurn>()
                .eq(TbAssistantTurn::getUserId, userId)
                .ne(TbAssistantTurn::getStatus, "running")
                .orderByDesc(TbAssistantTurn::getCreateTime)
                .orderByDesc(TbAssistantTurn::getId)
                .last("limit " + safeLimit));
        List<TbAssistantTurn> result = new ArrayList<>();
        for (int i = rows.size() - 1; i >= 0; i--) {
            result.add(rows.get(i));
        }
        return result;
    }

    /**
     * 转换助手历史轮次。
     *
     * @param turns 轮次实体
     * @return 历史轮次 VO 列表
     */
    private List<AssistantHistoryItemVO> toHistoryItems(List<TbAssistantTurn> turns) {
        List<AssistantHistoryItemVO> result = new ArrayList<>();
        for (TbAssistantTurn turn : turns) {
            if (turn == null) {
                continue;
            }
            result.add(AssistantHistoryItemVO.builder()
                    .id(turn.getId())
                    .userId(turn.getUserId())
                    .userMessage(AgentPayloads.valueOrEmpty(turn.getUserMessage()))
                    .assistantText(AgentPayloads.valueOrEmpty(turn.getAssistantText()))
                    .status(AgentPayloads.blankDefault(turn.getStatus(), "completed"))
                    .createdAt(formatDateTime(turn.getCreateTime()))
                    .updatedAt(formatDateTime(turn.getUpdateTime()))
                    .cards(toCards(AgentPayloads.parseArray(turn.getCardsJson())))
                    .build());
        }
        return result;
    }

    private List<AssistantCardVO> toCards(JsonNode items) {
        List<AssistantCardVO> result = new ArrayList<>();
        for (JsonNode value : nodeArray(items)) {
            if (value != null && value.isObject()) {
                result.add(toCard(value));
            }
        }
        return result;
    }

    private AssistantCardVO toCard(JsonNode card) {
        return AssistantCardVO.builder()
                .kind(nodeText(card, "kind"))
                .tone(nodeText(card, "tone"))
                .title(nodeText(card, "title"))
                .desc(nodeText(card, "desc"))
                .body(nodeText(card, "body"))
                .columns(toColumns(card == null ? null : card.get("columns")))
                .rows(toRows(card == null ? null : card.get("rows")))
                .items(toItems(card == null ? null : card.get("items")))
                .actions(toActions(card == null ? null : card.get("actions")))
                .commandId(nodeLong(card == null ? null : card.get("commandId")))
                .commandType(nodeText(card, "commandType"))
                .commandStatus(nodeText(card, "commandStatus"))
                .commandRiskLevel(nodeText(card, "commandRiskLevel"))
                .traceId(nodeText(card, "traceId"))
                .jobStatus(nodeText(card, "jobStatus"))
                .build();
    }

    private List<AssistantColumnVO> toColumns(JsonNode items) {
        List<AssistantColumnVO> result = new ArrayList<>();
        for (JsonNode item : nodeArray(items)) {
            if (item != null && item.isObject()) {
                result.add(AssistantColumnVO.builder()
                        .key(nodeText(item, "key"))
                        .label(nodeText(item, "label"))
                        .build());
            }
        }
        return result;
    }

    private List<AssistantRowVO> toRows(JsonNode items) {
        List<AssistantRowVO> result = new ArrayList<>();
        for (JsonNode item : nodeArray(items)) {
            if (item != null && item.isObject()) {
                result.add(AssistantRowVO.builder()
                        .id(nodeText(item, "id"))
                        .title(nodeText(item, "title"))
                        .account(nodeText(item, "account"))
                        .status(nodeText(item, "status"))
                        .time(nodeText(item, "time"))
                        .summary(nodeText(item, "summary"))
                        .actions(toActions(item.get("actions")))
                        .build());
            }
        }
        return result;
    }

    private List<AssistantItemVO> toItems(JsonNode items) {
        List<AssistantItemVO> result = new ArrayList<>();
        for (JsonNode item : nodeArray(items)) {
            if (item != null && item.isObject()) {
                result.add(AssistantItemVO.builder()
                        .id(nodeText(item, "id"))
                        .tone(nodeText(item, "tone"))
                        .tags(nodeStringList(item.get("tags")))
                        .title(nodeText(item, "title"))
                        .desc(nodeText(item, "desc"))
                        .actions(toActions(item.get("actions")))
                        .build());
            }
        }
        return result;
    }

    private List<AssistantActionVO> toActions(JsonNode items) {
        List<AssistantActionVO> result = new ArrayList<>();
        for (JsonNode item : nodeArray(items)) {
            if (item != null && item.isObject()) {
                result.add(AssistantActionVO.builder()
                        .label(nodeText(item, "label"))
                        .primary(nodeBoolean(item.get("primary")))
                        .actionKey(nodeText(item, "actionKey"))
                        .url(nodeText(item, "url"))
                        .articleId(nodeLong(item.get("articleId")))
                        .title(nodeText(item, "title"))
                        .commandId(nodeLong(item.get("commandId")))
                        .command(nodeText(item, "command"))
                        .build());
            }
        }
        return result;
    }

    private JsonNode nodeArray(JsonNode value) {
        return value != null && value.isArray() ? value : OBJECT_MAPPER.createArrayNode();
    }

    private String nodeText(JsonNode object, String key) {
        return object == null || key == null ? "" : AgentPayloads.valueOrEmpty(object.get(key));
    }

    private List<String> nodeStringList(JsonNode value) {
        List<String> result = new ArrayList<>();
        for (JsonNode item : nodeArray(value)) {
            String text = AgentPayloads.valueOrEmpty(item);
            if (!text.isBlank()) {
                result.add(text);
            }
        }
        return result;
    }

    private Boolean nodeBoolean(JsonNode value) {
        String text = AgentPayloads.valueOrEmpty(value);
        return !text.isBlank() && Boolean.parseBoolean(text);
    }

    private Long nodeLong(JsonNode value) {
        String text = AgentPayloads.valueOrEmpty(value);
        if (text.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String toJsonString(Object value) {
        try {
            return OBJECT_MAPPER.writeValueAsString(value == null ? objectNode() : value);
        } catch (Exception ignored) {
            return "{}";
        }
    }

    private ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    private ArrayNode arrayNode() {
        return OBJECT_MAPPER.createArrayNode();
    }

    private ObjectNode objectValue(JsonNode value) {
        return value instanceof ObjectNode object ? object : objectNode();
    }

    private ArrayNode arrayValue(JsonNode value) {
        return value instanceof ArrayNode array ? array : arrayNode();
    }

    private ObjectNode objectField(JsonNode object, String key) {
        if (object == null || key == null) {
            return objectNode();
        }
        return objectValue(object.get(key));
    }

    private ArrayNode arrayField(JsonNode object, String key) {
        if (object == null || key == null) {
            return arrayNode();
        }
        return arrayValue(object.get(key));
    }

    private void setNode(ObjectNode object, String key, JsonNode value) {
        object.set(key, value == null ? NullNode.getInstance() : value);
    }

    private void putNullable(ObjectNode object, String key, Object value) {
        object.set(key, value == null ? NullNode.getInstance() : OBJECT_MAPPER.valueToTree(value));
    }

    private void putValue(ObjectNode object, String key, Object value) {
        object.set(key, value == null ? NullNode.getInstance() : OBJECT_MAPPER.valueToTree(value));
    }

    private ArrayNode arrayNodeFromStrings(List<String> values) {
        ArrayNode result = arrayNode();
        if (values == null) {
            return result;
        }
        for (String value : values) {
            result.add(AgentPayloads.valueOrEmpty(value));
        }
        return result;
    }

    /**
     * 构造用户上下文。
     *
     * @param user 当前用户引用快照
     * @return 上下文对象
     */
    private ObjectNode buildUserContext(UserRefDTO user) {
        Long userId = user.userId();
        WorkspaceShellDTO workspace = workspaceApplicationService.ensureDefaultWorkspaceShell(user.userId(), user.name());
        Long workspaceId = workspace == null ? null : workspace.id();
        PlatformAccountShellDTO activeAccount = platformAccountService.activeShell(userId);
        List<PlatformAccountShellDTO> accounts = platformAccountService.shellList(userId);
        ArrayNode recentArticles = articleWorkspaceRowsPayload(contentApplicationService.listWorkspaceResultRows(workspaceId, null, 8, 0));
        ArrayNode recentDrafts = articleWorkspaceRowsPayload(articleWorkspaceService.listDrafts(userId, null, 6));
        ArrayNode tasks = taskRowsPayload(jobApplicationService.listWorkspaceTaskRows(workspaceId, null, 8));

        ObjectNode userPayload = objectNode();
        userPayload.put("id", userId);
        userPayload.put("name", AgentPayloads.valueOrEmpty(user.name()));
        userPayload.put("llm_ready", textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_EXECUTOR));
        ObjectNode workspacePayload = objectNode();
        if (workspace != null) {
            workspacePayload.put("id", workspace.id());
            workspacePayload.put("name", workspace.name());
            workspacePayload.put("status", workspace.status());
            workspacePayload.put("defaultTimezone", workspace.defaultTimezone());
        }

        ObjectNode result = objectNode();
        result.set("user", userPayload);
        result.set("workspace", workspacePayload);
        result.set("accounts", accountShellArray(accounts));
        result.set("active_account", accountShellObject(activeAccount));
        result.set("recent_articles", recentArticles);
        result.set("recent_drafts", recentDrafts);
        result.set("tasks", tasks);
        result.set("readiness", accountReadiness(activeAccount, user));
        result.set("draft_quota", draftQuotaPayload(articleWorkspaceService.draftQuotaStatus(userId)));
        return result;
    }

    private ArrayNode taskRowsPayload(List<JobTaskRowDTO> rows) {
        if (rows == null || rows.isEmpty()) {
            return arrayNode();
        }
        return arrayValue(OBJECT_MAPPER.valueToTree(rows));
    }

    private ObjectNode draftQuotaPayload(ArticleDraftQuotaVO quota) {
        ArticleDraftQuotaVO source = quota == null ? ArticleDraftQuotaVO.builder().unlimited(true).build() : quota;
        ObjectNode result = objectNode();
        putNullable(result, "limit", source.getLimit());
        result.put("unlimited", Boolean.TRUE.equals(source.getUnlimited()));
        result.put("open_drafts", source.getOpenDrafts() == null ? 0L : source.getOpenDrafts());
        result.put("pending_generations", source.getPendingGenerations() == null ? 0L : source.getPendingGenerations());
        result.put("used", source.getUsed() == null ? 0L : source.getUsed());
        putNullable(result, "remaining", source.getRemaining());
        return result;
    }

    private ArrayNode accountShellArray(List<PlatformAccountShellDTO> accounts) {
        ArrayNode result = arrayNode();
        if (accounts == null) {
            return result;
        }
        for (PlatformAccountShellDTO account : accounts) {
            ObjectNode item = accountShellObject(account);
            if (item != null) {
                result.add(item);
            }
        }
        return result;
    }

    private ObjectNode accountShellObject(PlatformAccountShellDTO account) {
        if (account == null) {
            return objectNode();
        }
        return objectValue(OBJECT_MAPPER.valueToTree(account));
    }

    /**
     * 选择工具并归一化参数。
     *
     * @param user    当前用户引用快照
     * @param context 用户上下文
     * @param message 用户消息
     * @param history 最近对话
     * @return 工具计划
     */
    private ObjectNode chooseFunctionWithModel(UserRefDTO user, ObjectNode context, String message, List<ObjectNode> history) {
        UserRefDTO userRef = user;
        String systemPrompt = """
                你是 Pip Studio 写作智能体的 function-call 路由器。
                你必须先理解用户意图，再只从允许的 function 中选择一个，并给出这个 function 需要的参数。

                - today_articles：查询用户今天/上午/下午/晚上写过、生成过、更新过的内容或作品。arguments 可包含 time_range=today|morning|afternoon|evening, query, limit。
                - inspirations：寻找热点、选题、题材、灵感、今天适合写什么。arguments 可包含 query, limit。
                - pending_publish：查看待发布、发布确认、草稿箱推送、发送到平台相关内容，也可查询最新作品/最新记录。arguments 可包含 query, limit。
                - account_status：检查异常、授权、配置、模型、账号、任务状态、待处理事项。arguments 可包含 query。
                - recent_drafts：继续草稿、查看最近草稿、润色、修订、优化、降低 AI 味。arguments 可包含 query, limit。
                - creation：用户明确想新建、起稿、写一篇、生成一篇内容。arguments 可包含 source=hotspot|title|draft|material, query。
                - chat：普通聊天、解释、咨询、无法确定时使用。arguments 可包含 query。

                参数规则：
                - 用户说“最新一条 / 最近一条 / 第一条 / 一篇 / 一个”时，相关 function 必须给 limit=1。
                - 用户说“最新 N 条 / 最近 N 篇 / 前 N 个”时，limit=N。
                - query 只放用户真正要筛选的主题、标题、账号、关键词；不要把“最新一条、帮我查、记录、看一下”这类操作词放进 query。
                - 如果用户要求“根据上面对话整理/起稿/写一篇”，选择 creation，并把最近对话中可作为标题或主题的内容整理到 query。

                安全规则：
                - 你只负责选择 function，不执行数据库操作。
                - 不要输出 user_id、account_id、SQL、URL 或任何越权参数。
                - 用户要求删除、批量修改、直接发布、越权读取其他用户数据时，选择 chat，并在 reason 说明需要人工确认或没有权限。
                - 不要编造 function 名称。
                - 不要输出解释、Markdown 或多余文字。
                - 只返回 JSON。""";
        String userPrompt = """
                当前用户上下文：
                %s

                最近对话：
                %s

                用户当前消息：
                %s

                请只返回这个 JSON 结构：
                {"function":"chat","arguments":{"query":"用户原始目标"},"reason":"一句话说明为什么这样选","confidence":0.0}
                """.formatted(contextPrompt(context), historyPrompt(history).isBlank() ? "无" : historyPrompt(history), message);
        String role = plannerModelRole(userRef);
        String raw;
        try {
            raw = textModelRuntimeService.invokeText(userRef, role, systemPrompt, userPrompt, 0.05, 300, 60);
        } catch (Exception ex) {
            if (!TextModelRuntimeService.ROLE_EXECUTOR.equals(role) && textModelRuntimeService.ready(userRef, TextModelRuntimeService.ROLE_EXECUTOR)) {
                raw = textModelRuntimeService.invokeText(userRef, TextModelRuntimeService.ROLE_EXECUTOR, systemPrompt, userPrompt, 0.05, 300, 60);
            } else {
                throw ex;
            }
        }
        ObjectNode data = parseJsonObject(raw);
        String functionName = cleanText(data.get("function")).toLowerCase(Locale.ROOT);
        if (!ASSISTANT_FUNCTIONS.contains(functionName)) {
            functionName = "chat";
        }
        ObjectNode result = objectNode();
        result.put("function", functionName);
        result.set("arguments", normalizeArguments(functionName, data.get("arguments")));
        result.put("reason", truncate(cleanText(data.get("reason")), 200));
        result.put("confidence", clampDouble(doubleValue(data.get("confidence"), 0.0), 0.0, 1.0));
        result.put("raw", raw);
        return result;
    }

    /**
     * 根据工具意图构造回复文本和卡片。
     *
     * @param intent    工具意图
     * @param user      当前用户引用快照
     * @param context   用户上下文
     * @param arguments 工具参数
     * @param command   助手工具对应 Command
     * @return 工具响应
     */
    private ToolResult toolTextAndCard(String intent, UserRefDTO user, ObjectNode context, ObjectNode arguments, AssistantCommand command) {
        return switch (intent) {
            case "today_articles" -> {
                ObjectNode card = listTodayArticlesCard(user, arguments);
                attachCommandMeta(card, command);
                int count = arrayField(card, "rows").size();
                yield toolResult(count == 0 ? "今天还没有找到已更新的内容。" : "找到了 " + count + " 篇相关内容。", card);
            }
            case "inspirations" -> {
                ObjectNode card = inspirationsCard(user, arguments);
                attachCommandMeta(card, command);
                yield toolResult("我先挑了一组更贴近你账号方向的题材。", card);
            }
            case "pending_publish" -> {
                ObjectNode card = pendingPublishCard(user, arguments);
                attachCommandMeta(card, command);
                yield toolResult(AgentPayloads.blankDefault(card.get("desc"), "这是当前可以继续处理的内容。"), card);
            }
            case "account_status" -> {
                ObjectNode card = accountStatusCard(context);
                attachCommandMeta(card, command);
                yield toolResult("这些是当前最需要关注的事项。", card);
            }
            case "recent_drafts" -> {
                ObjectNode card = recentDraftsCard(user, arguments);
                attachCommandMeta(card, command);
                yield toolResult(AgentPayloads.blankDefault(card.get("desc"), "找到最近可以继续处理的草稿。"), card);
            }
            default -> {
                ObjectNode card = creationCard(arguments, command);
                attachCommandMeta(card, command);
                yield toolResult(AgentPayloads.blankDefault(card.get("desc"), "可以从下面的入口开始。"), card);
            }
        };
    }

    private ToolResult toolResult(String text, ObjectNode card) {
        return new ToolResult(text, card == null ? objectNode() : card);
    }

    private ObjectNode toolCard(ToolResult result) {
        return result == null ? objectNode() : objectValue(result.card());
    }

    private AssistantCommand createAssistantCommand(
            Long turnId,
            UserRefDTO user,
            ObjectNode context,
            String message,
            String intent,
            ObjectNode arguments,
            AgentTurnRecord agentTurn
    ) {
        String commandType = commandTypeForIntent(intent, arguments, message);
        if (commandType.isBlank()) {
            return null;
        }
        try {
            WorkspaceShellDTO workspace = workspaceApplicationService.ensureDefaultWorkspaceShell(user.userId(), user.name());
            if (workspace == null || workspace.id() == null) {
                return null;
            }
            PlatformAccountShellDTO activeAccount = platformAccountService.activeShell(user.userId());
            Long activePlatformAccountId = activeAccount == null ? null : activeAccount.getId();
            ObjectNode requestJson = objectNode();
            requestJson.put("assistantTurnId", turnId);
            requestJson.put("assistantIntent", intent);
            requestJson.put("message", message);
            requestJson.set("arguments", arguments == null ? objectNode() : arguments);
            requestJson.put("contentType", commandContentType(commandType));
            ObjectNode metaJson = objectNode();
            metaJson.put("agentToolIntent", intent);
            metaJson.put("agentToolDefinition", toolDefinitionForCommand(commandType));
            metaJson.put("commandEntry", "/agent/assistant/stream");
            CommandCreateForm request = new CommandCreateForm();
            request.setWorkspaceId(workspace.id());
            request.setActivePlatformAccountId(activePlatformAccountId);
            request.setCommandType(commandType);
            request.setCommandSource("assistant");
            request.setIdempotencyKey("assistant:" + intent + ":" + UUID.randomUUID());
            request.setRiskLevel(commandRiskLevel(commandType));
            request.setRequiresConfirmation(commandRequiresConfirmation(commandType));
            request.setRequestJson(toJsonString(requestJson));
            request.setPolicySnapshotJson("{}");
            request.setMetaJson(toJsonString(metaJson));
            CommandRefDTO command = commandApplicationService.createCommandRef(
                    WorkspaceRequestContext.builder()
                            .workspaceId(workspace.id())
                            .operatorUserId(user.userId())
                            .memberRole(memberRole(workspace.id(), user.userId()))
                            .requestSource("assistant")
                            .activePlatformAccountId(activePlatformAccountId)
                            .traceId(agentTurn == null ? UUID.randomUUID().toString() : agentTurn.traceId())
                            .build(),
                    request
            );
            return new AssistantCommand(
                    command.commandId(),
                    command.commandType(),
                    command.status(),
                    command.riskLevel(),
                    command.traceId()
            );
        } catch (Exception ignored) {
            return null;
        }
    }

    private CommandRefDTO createAssistantClearCommand(UserRefDTO user) {
        WorkspaceShellDTO workspace = workspaceApplicationService.ensureDefaultWorkspaceShell(user.userId(), user.name());
        if (workspace == null || workspace.id() == null) {
            return null;
        }
        PlatformAccountShellDTO activeAccount = platformAccountService.activeShell(user.userId());
        Long activePlatformAccountId = activeAccount == null ? null : activeAccount.getId();
        String traceId = UUID.randomUUID().toString();
        ObjectNode requestJson = objectNode();
        requestJson.put("action", "clearHistory");
        requestJson.put("target", "assistantHistory");

        ObjectNode metaJson = objectNode();
        metaJson.put("commandEntry", "/agent/assistant/clear");
        metaJson.put("agentUseCase", "assistant.clearHistory");

        CommandCreateForm request = new CommandCreateForm();
        request.setWorkspaceId(workspace.id());
        request.setActivePlatformAccountId(activePlatformAccountId);
        request.setCommandType("agent.clear_history");
        request.setCommandSource("web");
        request.setIdempotencyKey("assistant-clear:" + user.userId() + ":" + traceId);
        request.setRiskLevel("normal");
        request.setRequiresConfirmation(false);
        request.setRequestJson(toJsonString(requestJson));
        request.setPolicySnapshotJson("{}");
        request.setMetaJson(toJsonString(metaJson));
        return commandApplicationService.createCommandRef(
                WorkspaceRequestContext.builder()
                        .workspaceId(workspace.id())
                        .operatorUserId(user.userId())
                        .memberRole(memberRole(workspace.id(), user.userId()))
                        .requestSource("web")
                        .activePlatformAccountId(activePlatformAccountId)
                        .traceId(traceId)
                        .build(),
                request
        );
    }

    private AgentTurnRecord startAgentTurn(UserRefDTO user, Long turnId, String message) {
        try {
            return agentApplicationService.startAssistantTurn(user.userId(), user.name(), turnId, message);
        } catch (Exception ignored) {
            return null;
        }
    }

    private void recordAgentPlan(AgentTurnRecord agentTurn, ObjectNode plan) {
        try {
            agentApplicationService.recordAssistantPlan(agentTurn, plan == null ? objectNode() : plan);
        } catch (Exception ignored) {
            // Agent fact persistence is a platform side effect and must not break the assistant stream.
        }
    }

    private void completeAgentTurn(AgentTurnRecord agentTurn, String assistantText, ArrayNode cards, String status) {
        try {
            agentApplicationService.completeAssistantTurn(agentTurn, assistantText, cards == null ? arrayNode() : cards, status);
        } catch (Exception ignored) {
            // Agent fact persistence is a platform side effect and must not break the assistant stream.
        }
    }

    private Long startAgentToolCall(AgentTurnRecord agentTurn, String intent, ObjectNode arguments, AssistantCommand command) {
        try {
            String commandType = command == null ? commandTypeForIntent(intent, arguments, "") : command.commandType();
            return agentApplicationService.startToolCall(
                    agentTurn,
                    intent,
                    toolDefinitionForCommand(commandType),
                    arguments == null ? objectNode() : arguments,
                    command == null ? null : command.commandId(),
                    command == null ? null : command.traceId()
            );
        } catch (Exception ignored) {
            return null;
        }
    }

    private void completeAgentToolCall(Long toolCallId, ToolResult result, AssistantCommand command) {
        try {
            ObjectNode output = objectNode();
            output.put("text", result == null ? "" : result.text());
            output.set("card", toolCard(result));
            ObjectNode observation = objectNode();
            putNullable(observation, "commandId", command == null ? null : command.commandId());
            observation.put("commandStatus", command == null ? "missing" : command.status());
            observation.put("riskLevel", command == null ? "" : command.riskLevel());
            observation.put("traceId", command == null ? "" : command.traceId());
            String status = command == null ? "commandMissing" : "completed";
            agentApplicationService.completeToolCall(toolCallId, output, observation, status, "");
        } catch (Exception ignored) {
            // Agent fact persistence is a platform side effect and must not break the assistant stream.
        }
    }

    private void completeAgentToolCallError(Long toolCallId, Exception ex) {
        try {
            ObjectNode observation = objectNode();
            observation.put("errorType", ex == null ? "" : ex.getClass().getSimpleName());
            agentApplicationService.completeToolCall(toolCallId, objectNode(), observation, "failed", ex == null ? "" : ex.getMessage());
        } catch (Exception ignored) {
            // Agent fact persistence is a platform side effect and must not break the assistant stream.
        }
    }

    /**
     * 构造今天文章卡片。
     *
     * @param user      当前用户引用快照
     * @param arguments 工具参数
     * @return 卡片对象
     */
    private ObjectNode listTodayArticlesCard(UserRefDTO user, ObjectNode arguments) {
        int limit = limit(arguments, 6, 12);
        String timeRange = normalizeTimeRange(arguments.get("time_range"));
        LocalDateTime start = todayWindowStart(timeRange);
        LocalDateTime end = todayWindowEnd(timeRange);
        Long workspaceId = workspaceId(user);
        List<ArticleWorkspaceRowDTO> articles = contentApplicationService.listWorkspaceResultRowsUpdatedBetween(workspaceId, start, end, 50);
        articles = filterArticleRowsByQuery(articles, nodeText(arguments, "query"));
        ArrayNode rows = arrayNode();
        Map<Long, String> accountNames = accountNameMap(user.userId());
        for (ArticleWorkspaceRowDTO article : articles.stream().limit(limit).toList()) {
            rows.add(articleRow(article, accountNames));
        }
        int accountCount = uniqueAccountCount(rows);
        ObjectNode card = objectNode();
        card.put("kind", "table");
        card.put("tone", "blue");
        card.put("title", timeLabel(timeRange) + "写过的内容");
        card.put("desc", rows.isEmpty() ? "今天还没有找到已更新的内容。" : "找到 " + articlesLabel(rows.size(), limit) + "，覆盖 " + accountCount + " 个账号。");
        card.set("columns", columns("title", "标题", "account", "账号", "status", "状态", "time", "时间"));
        card.set("rows", rows);
        ArrayNode actions = arrayNode();
        actions.add(action("看全部作品", false, "openDrafts", ""));
        actions.add(action("进入创作", rows.isEmpty(), "createArticle", ""));
        card.set("actions", actions);
        return card;
    }

    /**
     * 构造灵感卡片。
     *
     * @param user      当前用户引用快照
     * @param arguments 工具参数
     * @return 卡片对象
     */
    private ObjectNode inspirationsCard(UserRefDTO user, ObjectNode arguments) {
        ArrayNode items = arrayNode();
        ObjectNode card = objectNode();
        card.put("kind", "list");
        card.put("tone", "green");
        card.put("title", "适合你的灵感");
        card.put("desc", items.isEmpty() ? "暂时没有匹配思路，可以先刷新热点。" : "按你的账号方向先挑这些。");
        card.set("items", items);
        ArrayNode actions = arrayNode();
        actions.add(action("打开灵感", false, "openIdeas", ""));
        actions.add(action("打开创作", items.isEmpty(), "createArticle", ""));
        card.set("actions", actions);
        return card;
    }

    /**
     * 构造待发布卡片。
     *
     * @param user      当前用户引用快照
     * @param arguments 工具参数
     * @return 卡片对象
     */
    private ObjectNode pendingPublishCard(UserRefDTO user, ObjectNode arguments) {
        int limit = limit(arguments, 6, 12);
        Long workspaceId = workspaceId(user);
        List<ArticleWorkspaceRowDTO> ready = contentApplicationService.listWorkspaceResultRows(workspaceId, null, 20, 0).stream()
                .filter(item -> "ready_to_publish".equals(AgentPayloads.text(item.getStatus())))
                .toList();
        ready = filterArticleRowsByQuery(ready, nodeText(arguments, "query"));
        List<ArticleWorkspaceRowDTO> source = ready.isEmpty() ? contentApplicationService.listWorkspaceResultRows(workspaceId, null, limit, 0) : ready;
        ArrayNode items = arrayNode();
        Map<Long, String> accountNames = accountNameMap(user.userId());
        for (ArticleWorkspaceRowDTO article : source.stream().limit(limit).toList()) {
            items.add(listItemFromArticleRow(article, ready.contains(article) ? "green" : "amber", accountNames));
        }
        ObjectNode card = objectNode();
        card.put("kind", "list");
        card.put("tone", "blue");
        card.put("title", ready.isEmpty() ? "最近可以继续处理的作品" : "等待确认的内容");
        card.put("desc", ready.isEmpty()
                ? (limit == 1 && !source.isEmpty() ? "这是最新一条可继续处理的作品。" : "暂时没有明确待发布内容。")
                : Math.min(ready.size(), limit) + " 篇可以进入发布确认。");
        card.set("items", items);
        ArrayNode actions = arrayNode();
        actions.add(action("发布记录", false, "openRecords", ""));
        actions.add(action("检查授权", false, "openSettings", ""));
        card.set("actions", actions);
        return card;
    }

    /**
     * 构造最近草稿卡片。
     *
     * @param user      当前用户引用快照
     * @param arguments 工具参数
     * @return 卡片对象
     */
    private ObjectNode recentDraftsCard(UserRefDTO user, ObjectNode arguments) {
        int limit = limit(arguments, 6, 12);
        List<ArticleWorkspaceRowDTO> drafts = filterArticleRowsByQuery(
                articleWorkspaceService.listDrafts(user.userId(), null, Math.max(limit, 6)),
                nodeText(arguments, "query")
        );
        ArrayNode items = arrayNode();
        Map<Long, String> accountNames = accountNameMap(user.userId());
        for (ArticleWorkspaceRowDTO draft : drafts.stream().limit(limit).toList()) {
            items.add(listItemFromArticleRow(draft, "purple", accountNames));
        }
        ObjectNode card = objectNode();
        card.put("kind", "list");
        card.put("tone", "purple");
        card.put("title", "最近草稿");
        card.put("desc", drafts.isEmpty() ? "当前没有可继续的草稿。" : (limit == 1 ? "这是最新一条草稿。" : "可以继续编辑，也可以进入降低 AI 味修订。"));
        card.set("items", items);
        ArrayNode actions = arrayNode();
        actions.add(action("打开修订", true, "openAiReducer", ""));
        actions.add(action("看草稿", false, "openDrafts", ""));
        card.set("actions", actions);
        return card;
    }

    /**
     * 构造账号状态卡片。
     *
     * @param context 用户上下文
     * @return 卡片对象
     */
    private ObjectNode accountStatusCard(ObjectNode context) {
        ArrayNode accounts = arrayField(context, "accounts");
        ObjectNode missing = objectField(objectField(context, "readiness"), "missing");
        ArrayNode tasks = arrayField(context, "tasks");
        ArrayNode items = arrayNode();
        if (nodeBoolean(missing.get("llm"))) {
            items.add(statusItem("missing-llm", "amber", List.of("模型"), "正文模型未配置", "普通对话、创作和改写会受影响。", action("去配置", true, "openSettings", "")));
        }
        if (nodeBoolean(missing.get("wechat"))) {
            items.add(statusItem("missing-wechat", "amber", List.of("发布账号"), "微信发布授权未完成", "可以生成内容，但暂时不能发送到微信草稿箱。", action("去配置", false, "openSettings", "")));
        }
        int unconfiguredAccounts = countUnconfiguredAccounts(accounts);
        if (unconfiguredAccounts > 0) {
            items.add(statusItem("account-profile-missing", "amber", List.of("账号配置"), unconfiguredAccounts + " 个账号资料不完整", "补齐账号名称和内容方向后，灵感推荐和起稿会更准。", action("去配置", false, "openSettings", "")));
        }
        long failed = 0L;
        long active = 0L;
        for (JsonNode task : tasks) {
            String status = nodeText(task, "status");
            if (Set.of("failed", "error").contains(status)) {
                failed++;
            }
            if (Set.of("queued", "running").contains(status)) {
                active++;
            }
        }
        if (failed > 0) {
            items.add(statusItem("failed-tasks", "rose", List.of("异常任务"), failed + " 个任务异常", "可以到任务中心查看日志或重试。", action("查看任务", true, "openTasks", "")));
        }
        if (active > 0) {
            items.add(statusItem("active-tasks", "blue", List.of("处理中"), active + " 个任务正在执行", "生成、排版或发布任务正在队列中。", action("看进度", false, "openTasks", "")));
        }
        if (items.isEmpty()) {
            items.add(statusItem("healthy", "green", List.of("账号"), "当前没有阻塞事项", "账号、模型和任务状态暂时正常。", action("开始创作", true, "createArticle", "")));
        }
        ObjectNode card = objectNode();
        card.put("kind", "list");
        card.put("tone", hasTone(items, "rose") ? "rose" : "green");
        card.put("title", "需要处理的事项");
        card.set("items", items);
        return card;
    }

    /**
     * 构造创作入口卡片。
     *
     * @param arguments 工具参数
     * @return 卡片对象
     */
    private ObjectNode creationCard(ObjectNode arguments, AssistantCommand command) {
        String query = cleanText(arguments.get("query"));
        String source = cleanText(arguments.get("source")).toLowerCase(Locale.ROOT);
        boolean sticker = isStickerCreation(arguments, query);
        AssistantCommand articleCommand = sticker ? null : command;
        AssistantCommand stickerCommand = sticker ? command : null;
        ArrayNode items = arrayNode();
        items.add(creationItem("hotspot", "green", List.of("热点"), "从热点起稿", "适合还没确定具体主题时使用。", creationAction("开始", true, "createArticleFromHotspot", "", articleCommand)));
        items.add(creationItem("title", "blue", List.of("标题"), "从一句话起稿", query.isBlank() ? "适合已有明确主题时使用。" : query, creationAction("起稿", !"hotspot".equals(source) && !sticker, "createArticleFromTitle", query, articleCommand)));
        if (sticker) {
            items.add(creationItem("sticker", "purple", List.of("贴图"), "生成公众号贴图", query.isBlank() ? "适合做信息图、海报和贴图。" : query, creationAction("做贴图", true, "createStickerFromTitle", query, stickerCommand)));
        }
        ObjectNode card = objectNode();
        card.put("kind", "list");
        card.put("tone", "blue");
        card.put("title", "可以开始创作");
        card.put("desc", "会结合你的账号配置和内容方向。");
        card.set("items", items);
        ArrayNode actions = arrayNode();
        actions.add(creationAction("进入创作", true, sticker ? "createStickerFromTitle" : ("hotspot".equals(source) ? "createArticleFromHotspot" : "createArticleFromTitle"), query, command));
        card.set("actions", actions);
        return card;
    }

    private String commandTypeForIntent(String intent, ObjectNode arguments, String message) {
        return switch (AgentPayloads.text(intent)) {
            case "today_articles", "recent_drafts" -> "content.list_recent";
            case "inspirations" -> "inspiration.collect_hotspots";
            case "pending_publish" -> "publish.prepare_package";
            case "account_status" -> "task.get_status";
            case "creation" -> isStickerCreation(arguments, message) ? "content.generate_sticker_post" : "content.generate_article";
            case "chat" -> "agent.chat";
            default -> "";
        };
    }

    private String toolDefinitionForCommand(String commandType) {
        return switch (AgentPayloads.text(commandType)) {
            case "content.list_recent" -> "content.list_recent";
            case "inspiration.collect_hotspots" -> "inspiration.collect_hotspots";
            case "publish.prepare_package" -> "publish.prepare_package";
            case "task.get_status" -> "task.get_status";
            case "content.generate_sticker_post" -> "content.generate_sticker_post";
            case "content.generate_article" -> "content.generate_article";
            case "agent.chat" -> "agent.chat";
            default -> "assistant.tool";
        };
    }

    private String commandContentType(String commandType) {
        return switch (AgentPayloads.text(commandType)) {
            case "content.generate_sticker_post" -> "stickerPost";
            case "content.generate_article" -> "article";
            default -> "";
        };
    }

    private String commandRiskLevel(String commandType) {
        return commandRequiresConfirmation(commandType) ? "high" : "normal";
    }

    private boolean commandRequiresConfirmation(String commandType) {
        return switch (AgentPayloads.text(commandType)) {
            case "publish.create_wechat_draft", "publish.create_draft", "publish.execute", "publish.auto_execute" -> true;
            default -> false;
        };
    }

    private boolean isStickerCreation(ObjectNode arguments, String text) {
        String query = cleanText(arguments == null ? "" : arguments.get("query")) + " " + cleanText(text);
        return List.of("贴图", "海报", "图片", "图文卡", "长图", "信息图").stream().anyMatch(query::contains);
    }

    private void attachCommandMeta(ObjectNode card, AssistantCommand command) {
        if (card == null || command == null || command.commandId() == null) {
            return;
        }
        card.put("commandId", command.commandId());
        card.put("commandType", command.commandType());
        card.put("commandStatus", command.status());
        card.put("commandRiskLevel", command.riskLevel());
        card.put("traceId", command.traceId());
        card.put("jobStatus", "");
    }

    private String appendCommandQuery(String path, AssistantCommand command) {
        if (command == null || command.commandId() == null || AgentPayloads.text(path).isBlank()) {
            return path;
        }
        return path + (path.contains("?") ? "&" : "?") + "commandId=" + command.commandId();
    }

    private String memberRole(Long workspaceId, Long userId) {
        return AgentPayloads.valueOrEmpty(workspaceApplicationService.activeMemberRole(workspaceId, userId, ""));
    }

    /**
     * 构造文章行。
     *
     * @param article      文章工作区行快照
     * @param accountNames 账号名称映射
     * @return 文章行
     */
    private ObjectNode articleRow(ArticleWorkspaceRowDTO article, Map<Long, String> accountNames) {
        ObjectNode serialized = objectValue(OBJECT_MAPPER.valueToTree(article));
        String accountName = accountNames.getOrDefault(article.getAccountId(), "未命名账号");
        ObjectNode row = objectNode();
        setNode(row, "id", serialized.get("id"));
        setNode(row, "title", serialized.get("title"));
        row.put("account", accountName);
        row.put("status", firstNonBlank(nodeText(serialized, "statusLabel"), nodeText(serialized, "status"), "未知"));
        setNode(row, "time", serialized.get("updatedAt"));
        row.put("summary", firstNonBlank(nodeText(serialized, "summary"), nodeText(serialized, "qualityHumanizerSummary"), ""));
        ArrayNode actions = arrayNode();
        actions.add(articleAction("打开", true, article));
        actions.add(action("继续改", false, "", "继续优化《" + nodeText(serialized, "title") + "》"));
        row.set("actions", actions);
        return row;
    }

    /**
     * 构造文章列表项。
     *
     * @param article      文章工作区行快照
     * @param tone         卡片色调
     * @param accountNames 账号名称映射
     * @return 列表项
     */
    private ObjectNode listItemFromArticleRow(ArticleWorkspaceRowDTO article, String tone, Map<Long, String> accountNames) {
        ObjectNode row = articleRow(article, accountNames);
        return listItemFromRow(row, tone);
    }

    private ObjectNode listItemFromArticleRow(ArticleWorkspaceRowDTO article, String tone) {
        ObjectNode row = objectValue(OBJECT_MAPPER.valueToTree(article));
        return listItemFromRow(row, tone);
    }

    private ObjectNode listItemFromRow(ObjectNode row, String tone) {
        ArrayNode tags = arrayNode();
        tags.add(firstNonBlank(nodeText(row, "account"), nodeText(row, "statusLabel"), nodeText(row, "status")));
        tags.add(firstNonBlank(nodeText(row, "statusLabel"), nodeText(row, "status")));
        ObjectNode item = objectNode();
        setNode(item, "id", row.get("id"));
        item.put("tone", tone);
        item.set("tags", tags);
        item.put("title", nodeText(row, "title"));
        item.put("desc", firstNonBlank(nodeText(row, "summary"), nodeText(row, "time").isBlank() ? "" : "更新于 " + nodeText(row, "time")));
        item.set("actions", arrayField(row, "actions"));
        return item;
    }

    private ArrayNode articleWorkspaceRowsPayload(List<ArticleWorkspaceRowDTO> articles) {
        return articleRowDtosPayload(articles);
    }

    private ArrayNode articleRowDtosPayload(List<ArticleWorkspaceRowDTO> articles) {
        return arrayValue(OBJECT_MAPPER.valueToTree(articleWorkspaceService.articleRows(articles == null ? List.of() : articles)));
    }

    /**
     * 查询账号名称映射。
     *
     * @param userId 用户 ID
     * @return 账号 ID 到名称的映射
     */
    private Map<Long, String> accountNameMap(Long userId) {
        Map<Long, String> result = new LinkedHashMap<>();
        for (PlatformAccountShellDTO account : platformAccountService.shellList(userId)) {
            result.put(account.getId(), firstNonBlank(account.getName(), "未命名账号"));
        }
        return result;
    }

    /**
     * 返回文章动作类型。
     *
     * @param article 文章工作区行快照
     * @return 动作类型
     */
    private String articleActionKey(ArticleWorkspaceRowDTO article) {
        if ("published".equals(AgentPayloads.text(article.getStatus()))) {
            return "viewArticlePublish";
        }
        return "editArticle";
    }

    private List<ArticleWorkspaceRowDTO> filterArticleRowsByQuery(List<ArticleWorkspaceRowDTO> articles, String query) {
        String cleanQuery = cleanText(query).toLowerCase(Locale.ROOT);
        if (cleanQuery.isBlank()) {
            return articles;
        }
        List<ArticleWorkspaceRowDTO> matches = articles.stream()
                .filter(article -> containsAny(cleanQuery, article.getTitle(), article.getSummary(), article.getQualityHumanizerSummary()))
                .toList();
        return matches.isEmpty() ? articles : matches;
    }

    /**
     * 判断任一字段是否包含关键词。
     *
     * @param query  关键词
     * @param values 候选文本
     * @return 包含时返回 true
     */
    private boolean containsAny(String query, Object... values) {
        for (Object value : values) {
            if (cleanText(value).toLowerCase(Locale.ROOT).contains(query)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 构造账号就绪状态。
     *
     * @param account 当前账号
     * @param user    当前用户
     * @return 就绪状态
     */
    private ObjectNode accountReadiness(PlatformAccountShellDTO account, UserRefDTO user) {
        PlatformAccountPublishCredentialDTO credential = account == null
                ? platformAccountService.wechatPublishCredential(user.userId(), (Long) null)
                : platformAccountService.wechatPublishCredential(user.userId(), account);
        ObjectNode missing = objectNode();
        missing.put("llm", !textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_EXECUTOR));
        missing.put("wechat", credential == null
                || AgentPayloads.text(credential.getWechatAppId()).isBlank()
                || AgentPayloads.text(credential.getWechatSecret()).isBlank());
        ObjectNode result = objectNode();
        result.set("missing", missing);
        result.put("ready", !nodeBoolean(missing.get("llm")) && !nodeBoolean(missing.get("wechat")));
        return result;
    }

    /**
     * 构造上下文提示词。
     *
     * @param context 用户上下文
     * @return 提示词片段
     */
    private String contextPrompt(ObjectNode context) {
        List<String> accountLines = new ArrayList<>();
        for (JsonNode item : arrayField(context, "accounts")) {
            if (item != null && item.isObject()) {
                ObjectNode account = objectValue(item);
                ArrayNode topics = arrayField(account, "topics");
                String active = nodeBoolean(account.get("active")) ? "当前" : "账号";
                accountLines.add("- " + active + "：" + firstNonBlank(nodeText(account, "name"), "未命名账号") + "；方向：" + (topics.isEmpty() ? "未设置方向" : String.join("、", nodeStringList(topics))));
            }
        }
        List<String> articleLines = new ArrayList<>();
        for (JsonNode item : arrayField(context, "recent_articles")) {
            if (item != null && item.isObject()) {
                ObjectNode article = objectValue(item);
                articleLines.add("- " + firstNonBlank(nodeText(article, "title"), "未命名文章") + "；状态：" + AgentPayloads.valueOrEmpty(article.get("status")) + "；更新：" + AgentPayloads.valueOrEmpty(article.get("updated_at")));
            }
        }
        ObjectNode user = objectField(context, "user");
        return String.join("\n",
                "用户：" + firstNonBlank(nodeText(user, "name"), "未命名用户"),
                "账号：",
                accountLines.isEmpty() ? "- 暂无账号" : String.join("\n", accountLines.subList(0, Math.min(accountLines.size(), 8))),
                "最近作品：",
                articleLines.isEmpty() ? "- 暂无作品" : String.join("\n", articleLines.subList(0, Math.min(articleLines.size(), 8)))
        );
    }

    /**
     * 构造聊天系统提示词。
     *
     * @param context 用户上下文
     * @return 系统提示词
     */
    private String chatSystemPrompt(ObjectNode context) {
        return """
                你是 Pip Studio 的写作智能体。
                你可以和用户普通聊天，也可以基于用户的账号、作品、热点和任务状态给出创作建议。
                回答要简洁、直接，默认使用中文。
                不要声称自己能越权操作数据；涉及删除、发布、批量修改等危险动作时，只能建议用户确认，不要假装已经执行。

                当前用户上下文：
                %s
                """.formatted(contextPrompt(context));
    }

    /**
     * 构造历史提示词。
     *
     * @param history 历史消息
     * @return 历史提示词
     */
    private String historyPrompt(List<ObjectNode> history) {
        List<ObjectNode> tail = history.subList(Math.max(0, history.size() - 8), history.size());
        List<String> lines = new ArrayList<>();
        for (ObjectNode item : tail) {
            String role = cleanText(item.get("role"));
            String content = cleanText(item.get("content"));
            if (content.isBlank()) {
                continue;
            }
            String label = "user".equals(role) ? "用户" : "助手";
            lines.add(label + "：" + truncate(content, 500));
        }
        return String.join("\n", lines);
    }

    /**
     * 判断规划模型是否可用。
     *
     * @param user 当前用户
     * @return 可用时返回 true
     */
    private boolean plannerModelReady(UserRefDTO user) {
        return textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_STRATEGY)
                || textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_EXECUTOR);
    }

    /**
     * 返回规划模型角色。
     *
     * @param user 当前用户
     * @return 模型角色
     */
    private String plannerModelRole(UserRefDTO user) {
        return textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_STRATEGY)
                ? TextModelRuntimeService.ROLE_STRATEGY
                : TextModelRuntimeService.ROLE_EXECUTOR;
    }

    /**
     * 返回聊天模型角色。
     *
     * @param user 当前用户
     * @return 模型角色
     */
    private String chatModelRole(UserRefDTO user) {
        return textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_EXECUTOR)
                ? TextModelRuntimeService.ROLE_EXECUTOR
                : plannerModelRole(user);
    }

    /**
     * 归一化工具参数。
     *
     * @param functionName 函数名
     * @param rawArguments 原始参数
     * @return 参数对象
     */
    private ObjectNode normalizeArguments(String functionName, Object rawArguments) {
        ObjectNode raw = rawArguments instanceof ObjectNode object ? object : parseObject(rawArguments);
        ObjectNode result = objectNode();
        String query = meaningfulQuery(raw.get("query"));
        if (!query.isBlank()) {
            result.put("query", query);
        }
        if (LIMIT_FUNCTIONS.contains(functionName)) {
            result.put("limit", clamp(intValue(raw.get("limit"), 6), 1, 12));
        }
        if ("today_articles".equals(functionName)) {
            result.put("time_range", normalizeTimeRange(raw.get("time_range")));
        } else if ("inspirations".equals(functionName)) {
            result.put("limit", Math.min(intValue(result.get("limit"), 6), 8));
        } else if ("creation".equals(functionName)) {
            String source = cleanText(raw.get("source")).toLowerCase(Locale.ROOT);
            if (Set.of("hotspot", "title", "draft", "material").contains(source)) {
                result.put("source", source);
            }
        }
        return result;
    }

    /**
     * 提取有意义的筛选关键词。
     *
     * @param value 原始关键词
     * @return 筛选关键词
     */
    private String meaningfulQuery(Object value) {
        String query = truncate(cleanText(value), 160);
        String remainder = query;
        for (String word : GENERIC_QUERY_WORDS) {
            remainder = remainder.replace(word, "");
        }
        remainder = remainder.replaceAll("[\\s,，。.!！?？:：;；、的]+", "");
        return remainder.isBlank() ? "" : query;
    }

    /**
     * 解析 JSON 对象。
     *
     * @param value 原始值
     * @return JSON 对象
     */
    private ObjectNode parseObject(Object value) {
        if (value instanceof ObjectNode object) {
            return object;
        }
        if (value instanceof JsonNode node && node.isObject()) {
            return objectValue(node);
        }
        if (value instanceof Map<?, ?> map) {
            return objectValue(OBJECT_MAPPER.valueToTree(map));
        }
        return objectNode();
    }

    /**
     * 从模型文本中解析 JSON 对象。
     *
     * @param raw 原始模型文本
     * @return JSON 对象
     */
    private ObjectNode parseJsonObject(String raw) {
        String cleaned = cleanText(raw)
                .replaceFirst("^```(?:json)?\\s*", "")
                .replaceFirst("\\s*```$", "")
                .trim();
        List<String> candidates = new ArrayList<>();
        candidates.add(cleaned);
        Matcher matcher = JSON_OBJECT_PATTERN.matcher(cleaned);
        if (matcher.find()) {
            candidates.add(matcher.group(0));
        }
        for (String candidate : candidates) {
            try {
                JsonNode node = OBJECT_MAPPER.readTree(candidate);
                if (node != null && node.isObject()) {
                    return objectValue(node);
                }
            } catch (Exception ignored) {
                // 尝试下一个候选片段。
            }
        }
        return objectNode();
    }

    /**
     * 归一化历史消息。
     *
     * @param rawHistory 原始历史
     * @return 历史列表
     */
    private List<ObjectNode> normalizeHistory(List<AssistantExecutionHistoryItem> rawHistory) {
        if (rawHistory == null || rawHistory.isEmpty()) {
            return List.of();
        }
        List<ObjectNode> result = new ArrayList<>();
        for (AssistantExecutionHistoryItem item : rawHistory) {
            if (item == null) {
                continue;
            }
            ObjectNode object = objectNode();
            object.put("role", item.role());
            object.put("content", item.content());
            result.add(object);
        }
        return result;
    }

    /**
     * 判断是否为工具意图。
     *
     * @param intent 意图
     * @return 工具意图返回 true
     */
    private boolean isToolIntent(String intent) {
        return Set.of("today_articles", "inspirations", "pending_publish", "account_status", "recent_drafts", "creation").contains(intent);
    }

    /**
     * 返回工具状态文案。
     *
     * @param intent 意图
     * @return 状态文案
     */
    private String toolStatus(String intent) {
        return switch (AgentPayloads.text(intent)) {
            case "today_articles" -> "正在查找今天更新过的作品";
            case "inspirations" -> "正在结合热点和账号方向筛选";
            case "pending_publish" -> "正在检查待发布内容和授权状态";
            case "account_status" -> "正在检查账号、模型、任务和授权";
            case "recent_drafts" -> "正在查找最近草稿";
            case "creation" -> "正在准备创作入口";
            default -> "正在思考";
        };
    }

    /**
     * 构造模型未配置卡片。
     *
     * @return 卡片对象
     */
    private ObjectNode modelMissingCard() {
        ObjectNode card = objectNode();
        card.put("kind", "text");
        card.put("tone", "amber");
        card.put("title", "模型未配置");
        card.put("body", "补全模型名称、Base URL 和 API Key 后，我才能判断你的意图并调用对应能力。");
        ArrayNode actions = arrayNode();
        actions.add(action("去配置", true, "openSettings", ""));
        card.set("actions", actions);
        return card;
    }

    /**
     * 构造模型错误卡片。
     *
     * @return 卡片对象
     */
    private ObjectNode modelErrorCard() {
        ObjectNode card = objectNode();
        card.put("kind", "text");
        card.put("tone", "amber");
        card.put("title", "模型连接需要处理");
        card.put("body", "这次没有绕过模型直接猜测意图。请检查模型名称、Base URL、API Key 和协议是否匹配。");
        ArrayNode actions = arrayNode();
        actions.add(action("去配置", true, "openSettings", ""));
        card.set("actions", actions);
        return card;
    }

    /**
     * 判断是否为模型连接错误。
     *
     * @param ex 异常
     * @return 模型连接错误返回 true
     */
    private boolean isModelConnectionError(Exception ex) {
        String text = AgentPayloads.text(ex.getMessage()).toLowerCase(Locale.ROOT);
        return List.of("api key", "apikey", "unauthorized", "401", "403", "鉴权", "认证", "配置不完整", "base url", "没有返回可用内容")
                .stream()
                .anyMatch(text::contains);
    }

    /**
     * 追加文本流事件。
     *
     * @param events        事件列表
     * @param assistantText 助手文本缓冲
     * @param text          回复文本
     */
    private void appendTextEvents(EventSink sink, StringBuilder assistantText, String text) {
        appendTextEvents(sink, assistantText, text, 18);
    }

    /**
     * 追加文本流事件。
     *
     * @param sink          事件接收器
     * @param assistantText 助手文本缓冲
     * @param text          回复文本
     * @param delayMillis   非空字符间隔毫秒
     */
    private void appendTextEvents(EventSink sink, StringBuilder assistantText, String text, long delayMillis) {
        for (int offset = 0; offset < AgentPayloads.valueOrEmpty(text).length(); offset++) {
            String value = String.valueOf(text.charAt(offset));
            ObjectNode event = textEvent(value);
            sink.emit(event);
            assistantText.append(value);
            if (!value.isBlank() && delayMillis > 0) {
                sleepSilently(delayMillis);
            }
        }
    }

    /**
     * 构造文本事件。
     *
     * @param text 文本
     * @return 事件对象
     */
    private ObjectNode textEvent(String text) {
        ObjectNode event = objectNode();
        event.put("type", "delta");
        event.put("text", text);
        return event;
    }

    /**
     * 构造状态事件。
     *
     * @param text 文本
     * @return 事件对象
     */
    private ObjectNode statusEvent(String text) {
        ObjectNode event = objectNode();
        event.put("type", "status");
        event.put("text", text);
        return event;
    }

    /**
     * 构造卡片事件。
     *
     * @param card 卡片对象
     * @return 事件对象
     */
    private ObjectNode cardEvent(ObjectNode card) {
        ObjectNode event = objectNode();
        event.put("type", "card");
        event.set("card", card == null ? objectNode() : card);
        return event;
    }

    /**
     * 构造完成事件。
     *
     * @return 事件对象
     */
    private ObjectNode doneEvent() {
        ObjectNode event = objectNode();
        event.put("type", "done");
        return event;
    }

    /**
     * 构造错误事件。
     *
     * @param message 错误文案
     * @return 事件对象
     */
    private ObjectNode errorEvent(String message) {
        ObjectNode event = objectNode();
        event.put("type", "error");
        event.put("message", message);
        return event;
    }

    /**
     * 构造操作按钮。
     *
     * @param label   按钮文案
     * @param primary 是否主按钮
     * @param command 助手命令
     * @return 操作对象
     */
    private ObjectNode action(String label, boolean primary, String actionKeyOrUrl, String command) {
        ObjectNode action = objectNode();
        action.put("label", label);
        if (primary) {
            action.put("primary", true);
        }
        String actionValue = AgentPayloads.text(actionKeyOrUrl);
        if (!actionValue.isBlank()) {
            if (actionValue.startsWith("http://") || actionValue.startsWith("https://")) {
                action.put("url", actionValue);
            } else {
                action.put("actionKey", actionValue);
            }
        }
        if (!AgentPayloads.text(command).isBlank()) {
            action.put("command", command);
        }
        return action;
    }

    private ObjectNode articleAction(String label, boolean primary, ArticleWorkspaceRowDTO article) {
        ObjectNode action = action(label, primary, articleActionKey(article), "");
        if (article != null && article.getId() != null) {
            action.put("articleId", article.getId());
        }
        return action;
    }

    private ObjectNode creationAction(String label, boolean primary, String actionKey, String title, AssistantCommand command) {
        ObjectNode action = action(label, primary, actionKey, "");
        if (!AgentPayloads.text(title).isBlank()) {
            action.put("title", title);
        }
        if (command != null && command.commandId() != null) {
            action.put("commandId", command.commandId());
        }
        return action;
    }

    /**
     * 构造表格列定义。
     *
     * @param values key 和 label 交替列表
     * @return 列定义数组
     */
    private ArrayNode columns(String... values) {
        ArrayNode result = arrayNode();
        for (int i = 0; i + 1 < values.length; i += 2) {
            ObjectNode column = objectNode();
            column.put("key", values[i]);
            column.put("label", values[i + 1]);
            result.add(column);
        }
        return result;
    }

    /**
     * 构造状态列表项。
     *
     * @param id     项 ID
     * @param tone   色调
     * @param tags   标签
     * @param title  标题
     * @param desc   描述
     * @param action 操作
     * @return 列表项
     */
    private ObjectNode statusItem(String id, String tone, List<String> tags, String title, String desc, ObjectNode action) {
        ObjectNode item = objectNode();
        item.put("id", id);
        item.put("tone", tone);
        item.set("tags", arrayNodeFromStrings(tags));
        item.put("title", title);
        item.put("desc", desc);
        ArrayNode actions = arrayNode();
        actions.add(action);
        item.set("actions", actions);
        return item;
    }

    /**
     * 构造创作入口列表项。
     *
     * @param id     项 ID
     * @param tone   色调
     * @param tags   标签
     * @param title  标题
     * @param desc   描述
     * @param action 操作
     * @return 列表项
     */
    private ObjectNode creationItem(String id, String tone, List<String> tags, String title, String desc, ObjectNode action) {
        return statusItem(id, tone, tags, title, desc, action);
    }

    /**
     * 统计未配置账号数量。
     *
     * @param accounts 账号列表
     * @return 数量
     */
    private int countUnconfiguredAccounts(ArrayNode accounts) {
        int count = 0;
        for (JsonNode item : accounts) {
            if (item != null && item.isObject()) {
                ObjectNode account = objectValue(item);
                if (arrayField(account, "topics").isEmpty() || cleanText(account.get("name")).isBlank()) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * 判断列表项是否包含指定色调。
     *
     * @param items 列表项
     * @param tone  色调
     * @return 包含时返回 true
     */
    private boolean hasTone(ArrayNode items, String tone) {
        for (JsonNode item : items) {
            if (item != null && item.isObject() && Objects.equals(nodeText(item, "tone"), tone)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 统计表格行覆盖账号数量。
     *
     * @param rows 表格行
     * @return 账号数量
     */
    private int uniqueAccountCount(ArrayNode rows) {
        Set<String> accounts = new java.util.LinkedHashSet<>();
        for (JsonNode row : rows) {
            String account = nodeText(row, "account");
            if (!account.isBlank()) {
                accounts.add(account);
            }
        }
        return accounts.size();
    }

    /**
     * 返回文章数量文案。
     *
     * @param count 数量
     * @param limit 请求数量
     * @return 数量文案
     */
    private String articlesLabel(int count, int limit) {
        if (limit == 1) {
            return count == 0 ? "0 条" : "最新一条";
        }
        return count + " 条";
    }

    /**
     * 返回今日窗口开始时间。
     *
     * @param timeRange 时间范围
     * @return 开始时间
     */
    private LocalDateTime todayWindowStart(String timeRange) {
        LocalDate today = LocalDate.now();
        return switch (timeRange) {
            case "afternoon" -> LocalDateTime.of(today, LocalTime.NOON);
            case "evening" -> LocalDateTime.of(today, LocalTime.of(18, 0));
            default -> LocalDateTime.of(today, LocalTime.MIN);
        };
    }

    /**
     * 返回今日窗口结束时间。
     *
     * @param timeRange 时间范围
     * @return 结束时间
     */
    private LocalDateTime todayWindowEnd(String timeRange) {
        LocalDate today = LocalDate.now();
        if ("morning".equals(timeRange)) {
            return LocalDateTime.of(today, LocalTime.of(11, 59, 59));
        }
        return LocalDateTime.of(today, LocalTime.of(23, 59, 59));
    }

    /**
     * 返回时间范围文案。
     *
     * @param timeRange 时间范围
     * @return 文案
     */
    private String timeLabel(String timeRange) {
        return switch (timeRange) {
            case "morning" -> "今天上午";
            case "afternoon" -> "今天下午";
            case "evening" -> "今天晚上";
            default -> "今天";
        };
    }

    /**
     * 归一化时间范围。
     *
     * @param value 原始值
     * @return 时间范围
     */
    private String normalizeTimeRange(Object value) {
        String range = cleanText(value).toLowerCase(Locale.ROOT);
        return TIME_RANGES.contains(range) ? range : "today";
    }

    /**
     * 拼接非空文本。
     *
     * @param values 候选文本
     * @return 拼接结果
     */
    private String joinNonBlank(String... values) {
        List<String> parts = new ArrayList<>();
        for (String value : values) {
            if (!AgentPayloads.text(value).isBlank()) {
                parts.add(value);
            }
        }
        return String.join("\n", parts);
    }

    /**
     * 返回第一个非空文本。
     *
     * @param values 候选值
     * @return 文本
     */
    private String firstNonBlank(Object... values) {
        for (Object value : values) {
            String text = AgentPayloads.text(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    /**
     * 清理文本。
     *
     * @param value 原始值
     * @return 清理后的文本
     */
    private String cleanText(Object value) {
        return AgentPayloads.text(value).trim();
    }

    /**
     * 截断文本。
     *
     * @param value  文本
     * @param length 最大长度
     * @return 截断后的文本
     */
    private String truncate(String value, int length) {
        String text = AgentPayloads.valueOrEmpty(value);
        return text.length() <= length ? text : text.substring(0, length);
    }

    /**
     * 返回非空 JSON 数组。
     *
     * @param array 原始数组
     * @return JSON 数组
     */
    /**
     * 格式化日期时间。
     *
     * @param value 日期时间
     * @return 文本
     */
    private String formatDateTime(LocalDateTime value) {
        return value == null ? "" : DATE_TIME_FORMATTER.format(value);
    }

    /**
     * 查询当前用户默认工作空间 ID。
     *
     * @param user 当前用户引用快照
     * @return 默认工作空间 ID
     */
    private Long workspaceId(UserRefDTO user) {
        if (user == null || user.userId() == null) {
            return null;
        }
        WorkspaceShellDTO workspace = workspaceApplicationService.ensureDefaultWorkspaceShell(user.userId(), user.name());
        return workspace == null ? null : workspace.id();
    }

    /**
     * 转换整数。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 整数
     */
    private int intValue(Object value, int defaultValue) {
        try {
            return Integer.parseInt(AgentPayloads.text(value));
        } catch (Exception ex) {
            return defaultValue;
        }
    }

    /**
     * 转换浮点数。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 浮点数
     */
    private double doubleValue(Object value, double defaultValue) {
        try {
            return Double.parseDouble(AgentPayloads.text(value));
        } catch (Exception ex) {
            return defaultValue;
        }
    }

    /**
     * 限制整数范围。
     *
     * @param value 原始值
     * @param min   最小值
     * @param max   最大值
     * @return 限制后的值
     */
    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }

    /**
     * 限制浮点数范围。
     *
     * @param value 原始值
     * @param min   最小值
     * @param max   最大值
     * @return 限制后的值
     */
    private double clampDouble(double value, double min, double max) {
        return Math.max(min, Math.min(value, max));
    }

    /**
     * 读取工具 limit 参数。
     *
     * @param arguments    参数对象
     * @param defaultValue 默认值
     * @param maximum      最大值
     * @return 数量
     */
    private int limit(ObjectNode arguments, int defaultValue, int maximum) {
        return clamp(intValue(arguments == null ? null : arguments.get("limit"), defaultValue), 1, maximum);
    }

    /**
     * 编码查询参数。
     *
     * @param value 原始值
     * @return 编码值
     */
    private String encodeQuery(String value) {
        return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /**
     * 安静休眠。
     *
     * @param millis 毫秒数
     */
    private void sleepSilently(long millis) {
        try {
            Thread.sleep(Math.max(0L, millis));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 工具响应对象。
     *
     * @param text 回复文本
     * @param card 卡片对象
     */
    private record ToolResult(String text, JsonNode card) {

        ToolResult {
            if (card == null) {
                card = OBJECT_MAPPER.createObjectNode();
            }
        }
    }

    private record AssistantCommand(Long commandId, String commandType, String status, String riskLevel, String traceId) {
    }

    /**
     * 助手事件接收器。
     */
    @FunctionalInterface
    private interface EventSink {

        /**
         * 接收一个助手事件。
         *
         * @param event 事件对象
         */
        void emit(ObjectNode event);
    }

    /**
     * 助手可见思考时钟。
     */
    private class AssistantRunClock {

        private final long startedAt = System.nanoTime();

        /**
         * 暂停指定毫秒。
         *
         * @param millis 毫秒数
         */
        private void pause(long millis) {
            sleepSilently(millis);
        }

        /**
         * 等待达到最小可见思考时间。
         */
        private void waitForMinimum() {
            long elapsedMillis = Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
            long remaining = 2400L - elapsedMillis;
            if (remaining > 0) {
                sleepSilently(remaining);
            }
        }
    }
}
