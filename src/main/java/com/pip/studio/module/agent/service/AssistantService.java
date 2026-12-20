package com.pip.studio.module.agent.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import com.pip.studio.module.account.model.dto.PlatformAccountCredentialReadinessDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.agent.model.vo.AssistantQuoteVO;
import com.pip.studio.module.content.model.dto.ArticleWorkspaceRowDTO;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.content.service.ContentRevisionService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.content.model.dto.WorkspaceWorkSummaryDTO;
import com.pip.studio.module.agent.service.AgentService.AgentTurnRecord;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.TaskFeedService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.module.agent.entity.TbAgentTurn;
import com.pip.studio.module.agent.model.form.AssistantHistoryForm;
import com.pip.studio.module.agent.model.form.AssistantSessionForm;
import com.pip.studio.module.agent.model.vo.AssistantProvidersVO;
import com.pip.studio.module.agent.model.vo.AssistantSessionVO;
import com.pip.studio.module.inspiration.model.form.HotspotListForm;
import com.pip.studio.module.inspiration.service.hotspot.HotspotLiveQueryService;
import com.pip.studio.module.execution.service.AssistantDeviceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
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
@lombok.extern.slf4j.Slf4j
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
    private final PlatformAccountService platformAccountService;
    private final ContentService contentApplicationService;
    private final TaskFeedService taskFeed;
    private final AssistantPlatformService platform;
    private final WorkspaceService workspaceApplicationService;
    private final CommandService commandApplicationService;
    private final AgentService agentApplicationService;

    private final AssistantDeviceService devices;
    private final AssistantDispatchService dispatch;
    private final HotspotLiveQueryService hotspots;
    private final ContentRevisionService revisions;
    private final ObjectMapper mapper;

    /** 仅返回可公开的模型名称。平台配置不影响本机能力判定。 */
    public AssistantProvidersVO providers(WorkspaceRequestContext ctx) {
        boolean installed = devices.installed();
        String model = "";
        String source = "";
        if (ctx.hasPermission(WorkspacePermissionEnum.CONTENT_WRITE.getValue())) {
            try {
                var selected = platform.model(ctx);
                model = selected.model();
                source = selected.source().getValue();
            } catch (BusinessException ex) {
                log.info("助手无法读取空间文本模型，业务码 {}", ex.getCodeInt());
            }
        }
        return new AssistantProvidersVO(installed, model, source, installed ? devices.list(ctx) : List.of());
    }

    /** 两次均从服务端组装同一份输入，确认期间修改模型、资料或会话会使摘要失效。 */
    public AssistantQuoteVO quote(WorkspaceRequestContext ctx, AssistantExecutionPayload payload) {
        if (payload.target().local() || payload.selection() != null || payload.shortcut() != null)
            throw new BusinessException(Code.ASSISTANT_SCOPE_CHANGED);
        workspaceApplicationService.requirePermission(ctx.getWorkspaceId(), ctx.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_WRITE);
        return preparePlatform(ctx, payload).quote();
    }

    private AssistantPlatformService.Plan preparePlatform(WorkspaceRequestContext ctx, AssistantExecutionPayload payload) {
        if (payload.sessionId() != null) agentApplicationService.session(ctx, payload.sessionId());
        boolean plain = payload.contextRefs().isEmpty();
        List<ObjectNode> history = plain ? platformHistory(ctx, payload.sessionId()) : List.of();
        var context = plain ? workspaceContext(ctx) : objectNode();
        var route = plain ? routingPrompt(context, payload.message(), history) : null;
        String conversation = historyPrompt(history);
        String prompt = joinNonBlank(conversation, AssistantPrompts.question(payload));
        String scope = joinNonBlank(plain ? contextPrompt(context) : "", conversation);
        return platform.prepare(ctx, payload, route, new AssistantPlatformService.Prompt(chatSystemPrompt(context), prompt), scope);
    }

    /** 只保存当前操作者可选的目标。 */
    public AssistantSessionVO prefer(WorkspaceRequestContext ctx, AssistantSessionForm form) {
        if (form.target() != null && form.target().local()) {
            devices.require(ctx, form.target().deviceId(), form.target().provider(), false);
        }
        return agentApplicationService.prefer(ctx, form.sessionId(), form.target(), form.version());
    }

    /** 只返回指定会话的历史，按时间正序显示。 */
    public AssistantHistoryVO historyPayload(WorkspaceRequestContext ctx, AssistantHistoryForm form) {
        var session = agentApplicationService.session(ctx, form.getSessionId());
        int limit = clamp(form.getLimit() == null ? 20 : form.getLimit(), 1, 50);
        var rows = agentApplicationService.history(ctx, session.sessionId() == null ? null : Long.valueOf(session.sessionId()),
                form.getBeforeSeq(), limit + 1);
        return AssistantHistoryVO.builder().ok(true).session(session).hasMore(rows.size() > limit)
                .items(items(ctx, rows.subList(0, Math.min(rows.size(), limit)).reversed())).build();
    }

    /** 按用户和请求键读取已受理的原始轮次。 */
    public AssistantHistoryItemVO detail(WorkspaceRequestContext ctx, String requestId) {
        var row = agentApplicationService.detail(ctx, requestId);
        if (row == null) throw new BusinessException(Code.ASSISTANT_SESSION_INVALID);
        return items(ctx, List.of(row)).getFirst().toBuilder()
                .session(agentApplicationService.session(ctx, row.getAgentSessionId())).build();
    }

    /** 停止请求后回读数据库事实，完成与取消并发时只接受已提交结果。 */
    public AssistantHistoryItemVO stop(WorkspaceRequestContext ctx, String requestId) {
        dispatch.stop(ctx, requestId);
        return detail(ctx, requestId);
    }

    @Transactional(rollbackFor = Exception.class)
    public AssistantClearVO clearPayload(WorkspaceRequestContext ctx, Long sessionId) {
        if (sessionId == null) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        var command = command(ctx, "agent.clear_history", objectNode().put("action", "clearHistory")
                .put("sessionId", sessionId.toString()), "assistant-clear:" + UUID.randomUUID());
        int deleted = agentApplicationService.clear(ctx, sessionId);
        return AssistantClearVO.builder().ok(true).deleted(deleted).commandId(command.commandId())
                .commandStatus(command.status()).traceId(command.traceId()).build();
    }

    /** 输出 NDJSON。浏览器离开页面时继续收口本轮，重连只查原请求。 */
    public void writeAssistantEvents(WorkspaceRequestContext ctx, AssistantExecutionPayload payload, OutputStream stream) {
        EventSink sink = new EventSink() {
            private boolean closed;
            public void emit(ObjectNode event) {
                if (closed) return;
                try {
                    stream.write((toJsonString(event) + "\n").getBytes(StandardCharsets.UTF_8));
                    stream.flush();
                } catch (IOException ex) {
                    closed = true;
                }
            }
        };
        try {
            executeAssistantEvents(ctx, payload, sink);
        } catch (BusinessException ex) {
            sink.emit(errorEvent(ex.getMessage()).put("code", ex.getCodeInt()));
        } catch (Exception ex) {
            log.error("助手请求未收口，类型 {}", ex.getClass().getSimpleName());
            sink.emit(errorEvent("请求状态暂时无法确认，请查看原对话。"));
        } finally {
            sink.emit(doneEvent());
        }
    }

    private void executeAssistantEvents(WorkspaceRequestContext ctx, AssistantExecutionPayload payload, EventSink sink) {
        workspaceApplicationService.requirePermission(ctx.getWorkspaceId(), ctx.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_WRITE);
        var plan = !payload.target().local() && payload.shortcut() == null && payload.selection() == null
                && agentApplicationService.detail(ctx, payload.requestId()) == null ? preparePlatform(ctx, payload) : null;
        var accepted = dispatch.accept(ctx, payload, plan);
        var turn = accepted.record();
        var event = objectNode().put("type", "accepted").put("requestId", turn.traceId());
        event.set("session", mapper.valueToTree(accepted.session()));
        sink.emit(event);
        if (accepted.replay() == null && payload.shortcut() == null && payload.target().local()) {
            sink.emit(statusEvent("等待已配对的电脑返回结果"));
        } else if (accepted.replay() == null && payload.selection() == null) {
            runPlatformOrShortcut(ctx, turn, payload, accepted.run(), sink);
        }
        var result = detail(ctx, turn.traceId());
        var terminal = objectNode().put("type", "turn");
        terminal.set("item", mapper.valueToTree(result));
        terminal.set("session", mapper.valueToTree(result.getSession()));
        sink.emit(terminal);
    }

    private void runPlatformOrShortcut(WorkspaceRequestContext ctx, AgentTurnRecord turn, AssistantExecutionPayload payload,
                                       AssistantPlatformService.Run run, EventSink sink) {
        StringBuilder answer = new StringBuilder();
        ArrayNode cards = arrayNode();
        String status = "completed";
        try {
            String message = payload.message();
            if (payload.shortcut() != null) {
                String intent = switch (payload.shortcut()) {
                    case "drafts" -> "recent_drafts";
                    case "morning" -> "today_articles";
                    case "pending" -> "pending_publish";
                    default -> "inspirations";
                };
                var args = objectNode();
                if ("morning".equals(payload.shortcut())) args.put("time_range", "morning");
                if ("trending".equals(payload.shortcut())) args.put("startArticle", true);
                runTool(ctx, turn, intent, args, sink, answer, cards);
                if ("pending".equals(payload.shortcut())) runTool(ctx, turn, "account_status", objectNode(), sink, answer, cards);
            } else {
                String intent = "chat";
                var arguments = objectNode();
                if (run.plan().planner() != null) {
                    sink.emit(statusEvent("正在理解你的问题"));
                    var plan = parsePlan(platform.invoke(ctx, run, true, null));
                    intent = nodeText(plan, "function");
                    arguments = objectField(plan, "arguments");
                }
                if (isToolIntent(intent)) {
                    runTool(ctx, turn, intent, arguments, sink, answer, cards);
                } else {
                    if (run.plan().planner() != null)
                        agentApplicationService.annotate(turn, "modelLabel", AssistantPlatformService.modelLabel(run.plan(), false));
                    sink.emit(statusEvent("正在回复"));
                    long[] lastCheck = {0L};
                    String reply = platform.invoke(ctx, run, false, chunk -> {
                        if (System.nanoTime() - lastCheck[0] > 500_000_000L || lastCheck[0] == 0L) {
                            agentApplicationService.assertRunning(turn);
                            lastCheck[0] = System.nanoTime();
                        }
                        appendTextEvents(sink, answer, chunk);
                    });
                    if (answer.isEmpty()) appendTextEvents(sink, answer, reply);
                }
            }
        } catch (Exception ex) {
            log.warn("助手轮次 {} 处理失败，类型 {}", turn.agentTurnId(), ex.getClass().getSimpleName());
            status = "failed";
            String reason = "助手处理失败，请检查权限或稍后重试。";
            if (isModelConnectionError(ex)) {
                reason = "平台模型连接失败，请检查当前空间的模型配置。";
                var card = modelErrorCard();
                cards.add(card);
                sink.emit(cardEvent(card));
            }
            if (!answer.isEmpty()) answer.append("\n");
            answer.append(reason);
            sink.emit(errorEvent(reason));
        }
        if (run == null) agentApplicationService.completeAssistantTurn(turn, answer.toString(), cards, status);
        else platform.finish(ctx, turn, run, answer.toString(), cards, "completed".equals(status));
    }

    private void runTool(WorkspaceRequestContext ctx, AgentTurnRecord turn, String intent, ObjectNode arguments,
                         EventSink sink, StringBuilder answer, ArrayNode cards) {
        agentApplicationService.assertRunning(turn);
        workspaceApplicationService.requirePermission(ctx.getWorkspaceId(), ctx.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_READ);
        if ("pending_publish".equals(intent)) {
            workspaceApplicationService.requirePermission(ctx.getWorkspaceId(), ctx.getOperatorUserId(), WorkspacePermissionEnum.PUBLISH_READ);
        }
        sink.emit(statusEvent(toolStatus(intent)));
        var command = createAssistantCommand(ctx, intent, turn);
        var call = startAgentToolCall(turn, intent, arguments, command);
        try {
            ObjectNode context = "account_status".equals(intent) ? buildUserContext(ctx) : objectNode();
            ToolResult result = toolTextAndCard(intent, ctx, context, arguments, command);
            cards.add(toolCard(result));
            completeAgentToolCall(call, result, command);
            appendTextEvents(sink, answer, (answer.isEmpty() ? "" : "\n") + result.text());
            sink.emit(cardEvent(toolCard(result)));
        } catch (RuntimeException ex) {
            completeAgentToolCallError(call, ex);
            throw ex;
        }
    }

    /** 不透传客户端历史，不跨内核或选区自动拼接旧内容。 */
    private List<ObjectNode> platformHistory(WorkspaceRequestContext ctx, Long sessionId) {
        List<ObjectNode> history = new ArrayList<>();
        var rows = agentApplicationService.history(ctx, sessionId, null, 4);
        for (var row : rows) {
            var meta = AgentPayloads.parseObject(row.getMetaJson());
            if (agentApplicationService.target(meta).local() || meta.path("references").size() != 0
                    || meta.path("selection").asBoolean()) break;
            if (!"completed".equals(row.getStatus())) continue;
            history.addFirst(objectNode().put("role", "assistant").put("content", truncate(row.getAssistantText(), 1200)));
            history.addFirst(objectNode().put("role", "user").put("content", truncate(row.getUserMessage(), 1200)));
        }
        return history;
    }

    private List<AssistantHistoryItemVO> items(WorkspaceRequestContext ctx, List<TbAgentTurn> rows) {
        var cards = new LinkedHashMap<Long, ArrayNode>();
        List<Long> candidates = new ArrayList<>();
        for (var row : rows) {
            var values = AgentPayloads.parseArray(row.getCardsJson());
            cards.put(row.getId(), values);
            for (var card : values) {
                Long id = nodeLong(card.get("candidateId"));
                if ("edit".equals(nodeText(card, "kind")) && id != null) candidates.add(id);
            }
        }
        var adopted = revisions.adoptedEditIds(ctx, candidates);
        return rows.stream().map(row -> item(row, cards.get(row.getId()), adopted)).toList();
    }

    private AssistantHistoryItemVO item(TbAgentTurn row, ArrayNode cards, Set<Long> adopted) {
        var meta = AgentPayloads.parseObject(row.getMetaJson());
        var plan = AgentPayloads.parseObject(row.getPlanJson());
        String status = "running".equals(row.getStatus()) && ("stopping".equals(plan.path("phase").asText()) || plan.path("cancelRequested").asBoolean())
                ? "stopping" : row.getStatus();
        return AssistantHistoryItemVO.builder().id(row.getId()).sessionId(row.getAgentSessionId().toString())
                .userId(row.getUserId()).turnSeq(row.getTurnSeq())
                .requestId(row.getTraceId()).shortcut(meta.path("shortcut").asText(null)).deviceName(meta.path("deviceName").asText(""))
                .usage(meta.path("usage").asText("")).modelLabel(meta.path("modelLabel").asText(""))
                .target(agentApplicationService.target(meta)).jobId(meta.path("jobId").asText(null))
                .references(nodeStringList(arrayField(meta, "references"))).status(status)
                .userMessage(Objects.toString(row.getUserMessage(), "")).assistantText(Objects.toString(row.getAssistantText(), ""))
                .createdAt(formatDateTime(row.getCreateTime())).updatedAt(formatDateTime(row.getUpdateTime()))
                .cards(toCards(cards, adopted)).build();
    }

    private List<AssistantCardVO> toCards(JsonNode items, Set<Long> adopted) {
        List<AssistantCardVO> result = new ArrayList<>();
        for (JsonNode value : nodeArray(items)) {
            if (value != null && value.isObject()) {
                Long id = nodeLong(value.get("candidateId"));
                result.add(toCard(value, id != null && adopted.contains(id)));
            }
        }
        return result;
    }

    private AssistantCardVO toCard(JsonNode card, boolean adopted) {
        return AssistantCardVO.builder()
                .kind(nodeText(card, "kind"))
                .contentItemId(nodeText(card, "contentItemId"))
                .baseBodyId(nodeText(card, "baseBodyId"))
                .baseItemVersion(nodeText(card, "baseItemVersion"))
                .baseBodyHash(nodeText(card, "baseBodyHash"))
                .candidateId(nodeText(card, "candidateId")).adopted(adopted)
                .documentHash(nodeText(card, "documentHash"))
                .original(nodeText(card, "original"))
                .replacement(nodeText(card, "replacement"))
                .selection(card.hasNonNull("selection") ? mapper.convertValue(card.get("selection"),
                        com.pip.studio.module.agent.model.vo.AssistantSelectionVO.class) : null)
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
                        .contentItemId(nodeText(item, "contentItemId"))
                        .hotspotItemId(nodeLong(item.get("hotspotItemId")))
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
    private ObjectNode workspaceContext(WorkspaceRequestContext user) {
        var accounts = accounts(user);
        var context = objectNode();
        context.set("accounts", accountShellArray(accounts));
        if (user.hasPermission(WorkspacePermissionEnum.CONTENT_READ.getValue())) {
            var rows = arrayNode();
            for (var work : recentRows(user, false, null, null, "", 8, Map.of())) {
                rows.add(objectNode().put("title", nodeText(work, "title")).put("status", nodeText(work, "status"))
                        .put("updated_at", nodeText(work, "time")));
            }
            context.set("recent_articles", rows);
        }
        return context;
    }

    private ObjectNode buildUserContext(WorkspaceRequestContext user) {
        var context = objectNode();
        var accounts = accounts(user);
        context.set("accounts", accountShellArray(accounts));
        var active = accounts.stream().filter(account -> Boolean.TRUE.equals(account.getActive())).findFirst().orElse(null);
        if (user.hasPermission(WorkspacePermissionEnum.EXECUTION_READ.getValue())) {
            var counts = taskFeed.overview(user.getWorkspaceId(), user.getOperatorUserId(), null).counts();
            context.put("attention", counts.attention()).put("active", counts.active());
        }
        context.set("readiness", accountReadiness(active, user));
        return context;
    }

    private List<PlatformAccountShellDTO> accounts(WorkspaceRequestContext ctx) {
        return ctx.hasPermission(WorkspacePermissionEnum.ACCOUNT_READ.getValue())
                ? platformAccountService.assistantShells(ctx) : List.of();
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
        var result = objectNode().put("name", account.getName()).put("active", Boolean.TRUE.equals(account.getActive()));
        result.set("topics", arrayNodeFromStrings(account.getTopics()));
        return result;
    }

    /**
     * 选择工具并归一化参数。
     *
     * @param context 用户上下文
     * @param message 用户消息
     * @param history 最近对话
     * @return 工具计划
     */
    private AssistantPlatformService.Prompt routingPrompt(ObjectNode context, String message, List<ObjectNode> history) {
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
        return new AssistantPlatformService.Prompt(systemPrompt, userPrompt);
    }

    private ObjectNode parsePlan(String raw) {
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
    private ToolResult toolTextAndCard(String intent, WorkspaceRequestContext user, ObjectNode context, ObjectNode arguments, AssistantCommand command) {
        return switch (intent) {
            case "today_articles" -> {
                ObjectNode card = listTodayArticlesCard(user, arguments);
                attachCommandMeta(card, command);
                int count = arrayField(card, "rows").size();
                yield toolResult(count == 0 ? nodeText(card, "desc") : "找到了 " + count + " 条相关内容。", card);
            }
            case "inspirations" -> {
                ObjectNode card = inspirationsCard(user, arguments);
                attachCommandMeta(card, command);
                yield toolResult(nodeText(card, "desc"), card);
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

    private CommandRefDTO command(WorkspaceRequestContext ctx, String type, ObjectNode body, String key) {
        var form = new CommandCreateForm();
        form.setWorkspaceId(ctx.getWorkspaceId());
        form.setCommandSource("assistant");
        form.setCommandType(type);
        form.setIdempotencyKey(key);
        form.setRiskLevel("normal");
        form.setRequiresConfirmation(false);
        form.setRequestJson(body.toString());
        form.setPolicySnapshotJson("{}");
        form.setMetaJson("{}");
        return commandApplicationService.createCommandRef(ctx, form);
    }

    private AssistantCommand createAssistantCommand(WorkspaceRequestContext ctx, String intent, AgentTurnRecord turn) {
        // 这里只生成只读卡片，实际起稿和发布由业务页面重新准备和确认。
        String type = switch (intent) {
            case "creation" -> "agent.creation_preview";
            case "pending_publish" -> "agent.publish_preview";
            case "inspirations" -> "agent.list_hotspots";
            case "today_articles", "recent_drafts" -> "agent.list_recent";
            case "account_status" -> "agent.account_status";
            default -> throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        };
        var body = objectNode().put("assistantTurnId", turn.agentTurnId().toString()).put("assistantIntent", intent);
        var command = command(ctx, type, body, "assistant:" + intent + ":" + turn.agentTurnId());
        return new AssistantCommand(command.commandId(), command.commandType(), command.status(),
                command.riskLevel(), command.traceId());
    }

    private Long startAgentToolCall(AgentTurnRecord turn, String intent, ObjectNode arguments, AssistantCommand command) {
        return agentApplicationService.startToolCall(turn, intent, command.commandType(), arguments,
                command.commandId(), command.traceId());
    }

    private void completeAgentToolCall(Long id, ToolResult result, AssistantCommand command) {
        var observation = objectNode().put("commandId", command.commandId().toString()).put("commandStatus", command.status());
        var output = objectNode().put("text", result.text());
        output.set("card", toolCard(result));
        agentApplicationService.completeToolCall(id, output, observation, "completed", "");
    }

    private void completeAgentToolCallError(Long id, Exception ex) {
        agentApplicationService.completeToolCall(id, objectNode(), objectNode().put("errorType", ex.getClass().getSimpleName()),
                "failed", "业务查询失败");
    }

    private ObjectNode listTodayArticlesCard(WorkspaceRequestContext user, ObjectNode arguments) {
        int limit = limit(arguments, 6, 12);
        String timeRange = normalizeTimeRange(arguments.get("time_range"));
        LocalDateTime start = todayWindowStart(timeRange);
        LocalDateTime end = todayWindowEnd(timeRange);
        ArrayNode rows = arrayNode();
        recentRows(user, false, start, end, nodeText(arguments, "query"), limit, accountNameMap(user))
                .forEach(rows::add);
        int accountCount = uniqueAccountCount(rows);
        ObjectNode card = objectNode();
        card.put("kind", "table");
        card.put("tone", "blue");
        card.put("title", timeLabel(timeRange) + "写过的内容 · " + start.toLocalDate() + " " + start.toLocalTime() + "–" + end.toLocalTime().withNano(0));
        card.put("desc", rows.isEmpty() ? "在此时段内没有找到符合条件的作品。" : "找到 " + articlesLabel(rows.size(), limit)
                + (accountCount > 0 ? "，涉及 " + accountCount + " 个账号。" : "。"));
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
    private ObjectNode inspirationsCard(WorkspaceRequestContext user, ObjectNode arguments) {
        ArrayNode items = arrayNode();
        ObjectNode card = objectNode();
        card.put("kind", "list");
        card.put("tone", "green");
        var form = new HotspotListForm();
        form.setKeyword(nodeText(arguments, "query"));
        form.setLimit(limit(arguments, 6, 12));
        var results = hotspots.listHotspots(form, user);
        if (results.getItems() != null) for (var hit : results.getItems()) {
            String title = firstNonBlank(hit.getDisplayTitle(), hit.getTitle());
            var action = creationAction("用这个起稿", true, "createArticleFromHotspot", title, null);
            if (hit.getId() != null) action.put("hotspotItemId", hit.getId().toString());
            String source = firstNonBlank(hit.getChannelName(), hit.getSource(), "热点");
            String time = firstNonBlank(hit.getPublishedAt(), hit.getTimeLabel());
            items.add(statusItem(Objects.toString(hit.getId(), ""), "green",
                    time.isBlank() ? List.of(source) : List.of(source, time),
                    title, truncate(hit.getSummary(), 160), action));
        }
        card.put("title", arguments.path("startArticle").asBoolean() ? "选一个热点开始起稿" : "热门灵感");
        card.put("desc", items.isEmpty() ? "暂时没有匹配思路，可以先刷新热点。" : "按当前热度排序，选择一个开始创作。");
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
    private ObjectNode pendingPublishCard(WorkspaceRequestContext user, ObjectNode arguments) {
        int limit = limit(arguments, 6, 12);
        Long workspaceId = user.getWorkspaceId();
        Map<Long, String> accountNames = accountNameMap(user);
        String keyword = cleanText(nodeText(arguments, "query")).toLowerCase(Locale.ROOT);
        var ready = contentApplicationService.listWorkspaceResultRows(workspaceId, null, 50, 0).stream()
                .filter(item -> "ready_to_publish".equals(AgentPayloads.text(item.getStatus())))
                .filter(item -> keyword.isBlank() || containsAny(keyword, item.getTitle(), item.getSummary(),
                        item.getQualityHumanizerSummary(), accountNames.get(item.getAccountId())))
                .limit(limit).toList();
        ArrayNode items = arrayNode();
        if (ready.isEmpty()) {
            for (var row : recentRows(user, false, null, null, keyword, limit, accountNames)) {
                items.add(listItemFromRow(row, "amber"));
            }
        } else {
            for (var article : ready) items.add(listItemFromArticleRow(article, "green", accountNames));
        }
        ObjectNode card = objectNode();
        card.put("kind", "list");
        card.put("tone", "blue");
        card.put("title", ready.isEmpty() ? "最近可以继续处理的作品" : "等待确认的内容");
        card.put("desc", ready.isEmpty()
                ? (items.isEmpty() ? "最近没有找到符合条件的待发布内容。" : "暂时没有明确的待发布内容，以下是近期作品。")
                : Math.min(ready.size(), limit) + " 篇可以进入发布确认。");
        card.set("items", items);
        ArrayNode actions = arrayNode();
        actions.add(action("发布记录", false, "openRecords", ""));
        actions.add(action("检查授权", false, "openAccounts", ""));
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
    private ObjectNode recentDraftsCard(WorkspaceRequestContext user, ObjectNode arguments) {
        int limit = limit(arguments, 6, 12);
        var drafts = recentRows(user, true, null, null, nodeText(arguments, "query"), limit, accountNameMap(user));
        ArrayNode items = arrayNode();
        for (var draft : drafts) {
            items.add(listItemFromRow(draft, "purple"));
        }
        ObjectNode card = objectNode();
        card.put("kind", "list");
        card.put("tone", "purple");
        card.put("title", "最近草稿");
        card.put("desc", drafts.isEmpty() ? "最近没有找到符合条件的草稿。" : (limit == 1 ? "这是最新一条草稿。" : "打开草稿就能继续编辑。"));
        card.set("items", items);
        ArrayNode actions = arrayNode();
        if (drafts.stream().anyMatch(row -> !nodeText(row, "id").startsWith("work:")))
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
        long attention = context.path("attention").asLong();
        long active = context.path("active").asLong();
        ArrayNode items = arrayNode();
        if (nodeBoolean(missing.get("llm"))) {
            items.add(statusItem("missing-llm", "amber", List.of("模型"), "平台文本模型不可用", "平台对话和创作会受影响。仍可选择已连接的电脑进行文字对话。", action("去配置", true, "openSettings", "")));
        }
        if (nodeBoolean(missing.get("wechat"))) {
            items.add(statusItem("missing-wechat", "amber", List.of("发布账号"), "微信发布授权未完成", "可以生成内容，但暂时不能发送到微信草稿箱。", action("去配置", false, "openAccounts", "")));
        }
        int unconfiguredAccounts = countUnconfiguredAccounts(accounts);
        if (unconfiguredAccounts > 0) {
            items.add(statusItem("account-profile-missing", "amber", List.of("账号配置"), unconfiguredAccounts + " 个账号资料不完整", "补齐账号名称和内容方向后，灵感推荐和起稿会更准。", action("去配置", false, "openAccounts", "")));
        }
        if (attention > 0) {
            items.add(statusItem("attention-tasks", "amber", List.of("待处理"), attention + " 个任务需要核对",
                    "请在任务中心核对结果和费用，避免重复提交。", action("查看任务", true, "openTasks", "")));
        }
        if (active > 0) {
            items.add(statusItem("active-tasks", "blue", List.of("处理中"), active + " 个任务正在执行", "生成、排版或发布任务正在队列中。", action("看进度", false, "openTasks", "")));
        }
        if (items.isEmpty()) {
            items.add(statusItem("healthy", "green", List.of("账号"), "当前没有阻塞事项", "账号、模型和任务状态暂时正常。", action("开始创作", true, "createArticle", "")));
        }
        ObjectNode card = objectNode();
        card.put("kind", "list");
        card.put("tone", hasTone(items, "amber") ? "amber" : active > 0 ? "blue" : "green");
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

    private boolean isStickerCreation(ObjectNode arguments, String text) {
        String query = cleanText(arguments == null ? "" : arguments.get("query")) + " " + cleanText(text);
        return List.of("贴图", "海报", "图片", "图文卡", "长图", "信息图").stream().anyMatch(query::contains);
    }

    private void attachCommandMeta(ObjectNode card, AssistantCommand command) {
        if (card == null || command == null || command.commandId() == null) {
            return;
        }
        card.put("commandId", command.commandId().toString());
        card.put("commandType", command.commandType());
        card.put("commandStatus", command.status());
        card.put("commandRiskLevel", command.riskLevel());
        card.put("traceId", command.traceId());
        card.put("jobStatus", "");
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
        String accountName = article.getAccountId() == null ? "" : accountNames.getOrDefault(article.getAccountId(), "");
        ObjectNode row = objectNode();
        row.put("id", nodeText(serialized, "id"));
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
        String label = firstNonBlank(nodeText(row, "account"), nodeText(row, "kindLabel"));
        if (!label.isBlank()) tags.add(label);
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

    private Map<Long, String> accountNameMap(WorkspaceRequestContext ctx) {
        Map<Long, String> result = new LinkedHashMap<>();
        for (PlatformAccountShellDTO account : accounts(ctx)) {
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

    /** 先按各自权限和时间读取两类目录，再统一筛选、排序和截断。作品 ID 与文章 ID 属于不同命名空间。 */
    private List<ObjectNode> recentRows(WorkspaceRequestContext user, boolean workingOnly, LocalDateTime start,
            LocalDateTime end, String query, int limit, Map<Long, String> accountNames) {
        String keyword = cleanText(query).toLowerCase(Locale.ROOT);
        int sample = keyword.isBlank() ? limit : 50;
        Long space = user.getWorkspaceId();
        var items = new ArrayList<ObjectNode>();
        for (var work : contentApplicationService.recentWorks(space, user.getOperatorUserId(), workingOnly, start, end, sample)) {
            items.add(workRow(work));
        }
        var articles = workingOnly ? contentApplicationService.listWorkspaceDraftRows(space, null, sample)
                : start == null ? contentApplicationService.listWorkspaceResultRows(space, null, sample, 0)
                : contentApplicationService.listWorkspaceResultRowsUpdatedBetween(space, start, end, sample);
        for (var article : articles) items.add(articleRow(article, accountNames));
        return items.stream().filter(row -> keyword.isBlank() || containsAny(keyword,
                        row.get("title"), row.get("summary"), row.get("account")))
                .sorted(Comparator.comparing((ObjectNode row) -> nodeText(row, "time")).reversed())
                .limit(limit).toList();
    }

    private ObjectNode workRow(WorkspaceWorkSummaryDTO work) {
        var row = objectNode().put("id", "work:" + work.contentItemId()).put("title", work.title())
                .put("summary", work.summary()).put("kindLabel", work.sourceTypeLabel())
                .put("status", work.statusLabel()).put("time", work.updatedAt());
        row.set("actions", arrayNode().add(action("打开作品", true, "editWork", "")
                .put("contentItemId", work.contentItemId())));
        return row;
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
    private ObjectNode accountReadiness(PlatformAccountShellDTO account, WorkspaceRequestContext user) {
        boolean accountVisible = user.hasPermission(WorkspacePermissionEnum.ACCOUNT_READ.getValue());
        PlatformAccountCredentialReadinessDTO credential = accountVisible && account != null
                ? platformAccountService.wechatCredentialReadiness(user.getOperatorUserId(), account) : null;
        ObjectNode missing = objectNode();
        try {
            platform.model(user);
            missing.put("llm", false);
        } catch (BusinessException ex) {
            missing.put("llm", true);
        }
        missing.put("wechat", accountVisible && (credential == null
                || AgentPayloads.text(credential.wechatAppId()).isBlank()
                || !credential.secretAvailable()));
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
        return String.join("\n",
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
        if (text == null || text.isEmpty()) return;
        assistantText.append(text);
        sink.emit(textEvent(text));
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
            action.put("articleId", article.getId().toString());
        }
        return action;
    }

    private ObjectNode creationAction(String label, boolean primary, String actionKey, String title, AssistantCommand command) {
        ObjectNode action = action(label, primary, actionKey, "");
        if (!AgentPayloads.text(title).isBlank()) {
            action.put("title", title);
        }
        if (command != null && command.commandId() != null) {
            action.put("commandId", command.commandId().toString());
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
        // PostgreSQL 时间戳精确到微秒，使用最后一微秒可避免舍入到下一个时段。
        if ("afternoon".equals(timeRange)) return LocalDateTime.of(today, LocalTime.of(18, 0).minusNanos(1_000));
        if ("morning".equals(timeRange)) {
            return LocalDateTime.of(today, LocalTime.NOON.minusNanos(1_000));
        }
        return LocalDateTime.of(today, LocalTime.MAX.withNano(999_999_000));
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

}
