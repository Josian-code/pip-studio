package com.pip.studio.module.agent.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.agent.entity.TbAgentTurn;
import com.pip.studio.module.agent.mapper.TbAgentTurnMapper;
import com.pip.studio.module.agent.model.dto.AssistantExecutionPayload;
import com.pip.studio.module.agent.service.AgentService.AgentTurnRecord;
import com.pip.studio.module.content.model.dto.ContentEditCandidateDTO;
import com.pip.studio.module.content.service.ContentEditService;
import com.pip.studio.module.content.service.ContentRevisionService;
import com.pip.studio.module.execution.model.dto.AssistantDeviceDTO;
import com.pip.studio.module.execution.model.dto.AssistantWorkerDTO;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.model.form.AssistantWorkerForm;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.model.vo.AssistantWorkerVO;
import com.pip.studio.module.execution.service.AssistantDeviceService;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobCenterService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** 只在短事务内受理、领取和收口。锁序为设备、成员会话、轮次、任务。 */
@Service
@RequiredArgsConstructor
public class AssistantDispatchService {
    private static final int WAIT_SECONDS = 45;
    private static final int RUN_SECONDS = 180;
    private static final int RETURN_SECONDS = 30;
    private static final int MAX_OUTPUT = 64000;
    private static final String UNKNOWN = "电脑未确认执行结果，请先在本机核对。本次不会自动重发。";
    private static final Set<String> ACTIONS = Set.of("join", "poll", "heartbeat", "check", "finish");
    private final AssistantDeviceService devices;
    private final AgentService sessions;
    private final TbAgentTurnMapper turns;
    private final CommandService commands;
    private final JobService jobs;
    private final JobCenterService center;
    private final ContentRevisionService revisions;
    private final ContentEditService edits;
    private final WorkspaceContextService contexts;
    private final ObjectMapper mapper;
    private final AssistantPlatformService platform;

    record Submission(AgentTurnRecord record, TbAgentTurn replay,
                      com.pip.studio.module.agent.model.vo.AssistantSessionVO session, AssistantPlatformService.Run run) {
        Submission(AgentService.Accepted accepted, AssistantPlatformService.Run run) {
            this(accepted.record(), accepted.replay(), accepted.session(), run);
        }
    }

    /** 与会话受理一起提交任务和原稿版本，首个外部动作发生在事务提交后。 */
    @Transactional(rollbackFor = Exception.class)
    public Submission accept(WorkspaceRequestContext ctx, AssistantExecutionPayload payload,
                             AssistantPlatformService.Plan chat) {
        var target = payload.target();
        boolean device = target.local() && payload.shortcut() == null;
        if ((device || payload.initialTarget() != null) && sessions.detail(ctx, payload.requestId()) != null)
            return new Submission(sessions.begin(ctx, payload, ""), null);
        if (payload.initialTarget() != null && payload.initialTarget().local())
            devices.requirePaired(ctx, payload.initialTarget().deviceId());
        String name = device ? devices.require(ctx, target.deviceId(), target.provider(), true).name() : "";
        var accepted = sessions.begin(ctx, payload, name);
        if (accepted.replay() != null) return new Submission(accepted, null);
        var turn = accepted.record();
        Long previousId = payload.previousCandidateId();
        if (previousId != null && !Objects.equals(revisions.previousEditText(ctx, payload.selection(), previousId),
                payload.contextRefs().getFirst().text())) throw invalid();
        if (device) {
            queue(ctx, turn, payload);
        } else if (payload.selection() != null) {
            // 用相同请求键、原文与指令复核用户看到的原报价。任何字段变化均拒绝启动。
            var prepared = edits.prepare(ctx, payload.selection(), payload.message(), payload.requestId(), null, previousId);
            if (!Objects.equals(prepared.command().commandId(), payload.editCommandId())) {
                throw new BusinessException(Code.ASSISTANT_SCOPE_CHANGED);
            }
            var started = edits.start(ctx, payload.editCommandId(), payload.editScopeHash());
            var plan = mapper.createObjectNode().put("phase", "platformEdit")
                    .put("modelLabel", started.workspacePolicy() == null ? "平台托管 · 选区编辑" : "我的配置 · 服务商计费")
                    .put("commandId", payload.editCommandId().toString()).put("deadline", deadline(5));
            sessions.bindJob(turn, started.job().jobId(), plan);
        } else if (payload.shortcut() == null) {
            return new Submission(accepted, platform.start(ctx, turn, payload, chat));
        }
        return new Submission(accepted, null);
    }

    private void queue(WorkspaceRequestContext ctx, AgentTurnRecord turn, AssistantExecutionPayload payload) {
        String key = JobService.ASSISTANT_PREFIX + turn.agentTurnId();
        var intent = mapper.createObjectNode().put("turnId", turn.agentTurnId().toString())
                .put("provider", payload.target().provider()).put("deviceId", payload.target().deviceId().toString())
                .put("edit", payload.selection() != null).put("confirmed", true);
        var command = new CommandCreateForm();
        command.setWorkspaceId(ctx.getWorkspaceId());
        command.setCommandType(CommandService.ASSISTANT_LOCAL);
        command.setIdempotencyKey(key);
        command.setCommandSource("assistant");
        command.setRequiresConfirmation(false);
        command.setRiskLevel("normal");
        command.setRequestJson(intent.toString());
        var ref = commands.createCommandRef(ctx, command);
        if (!CommandService.STATUS_APPROVED.equals(ref.status())) throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        var plan = mapper.createObjectNode().put("phase", "waiting").put("deadline", deadline(WAIT_SECONDS))
                .put("modelLabel", "本机配置 · 由服务商计费")
                .put("prompt", AssistantPrompts.local(payload));
        if (payload.selection() != null) {
            edits.requireEditAvailable(ctx);
            plan.put("inputId", revisions.freezeDeviceEdit(ctx, payload.selection(), payload.message(), key, ref.commandId()).toString());
        }
        var form = new JobCreateForm();
        form.setWorkspaceId(ctx.getWorkspaceId());
        form.setCommandId(ref.commandId());
        form.setJobType(JobService.ASSISTANT_JOB);
        form.setJobKey(key);
        form.setInputJson(mapper.createObjectNode().put("turnId", turn.agentTurnId().toString()).toString());
        form.setMessage("等待指定电脑领取");
        form.setMaxAttempts(1);
        form.setTimeoutSeconds(RUN_SECONDS + RETURN_SECONDS + 10);
        var job = jobs.createJobRef(ctx, form);
        if (!Objects.equals(ref.commandId(), job.commandId()) || !JobService.ASSISTANT_JOB.equals(job.type())
                || !Objects.equals(job.userId(), ctx.getOperatorUserId())) throw new BusinessException(Code.ASSISTANT_REQUEST_CONFLICT);
        sessions.bindJob(turn, job.jobId(), plan);
    }

    /** 连接器只可操作当前凭据对应的单台设备及其原任务，客户端没有选择空间、用户、路径或命令的参数。 */
    @Transactional(rollbackFor = Exception.class)
    public AssistantWorkerVO client(String token, AssistantWorkerForm form) {
        if (form == null || form.action() == null || !ACTIONS.contains(form.action())) throw invalid();
        var link = devices.connect(token, form);
        var ctx = link.context();
        var device = link.device();
        String state = device.status();
        AssistantWorkerDTO task = null;
        if ("paired".equals(state)) {
            if ("poll".equals(form.action()) && !device.refreshing() && device.checkedAt() != null) {
                task = claim(ctx, device);
            } else if ("check".equals(form.action()) || "finish".equals(form.action())) {
                state = report(ctx, device, form);
            }
        }
        return new AssistantWorkerVO(state, device.deviceId(), ctx.getWorkspaceId().toString(), device.verification(),
                link.refreshAt(), task);
    }

    private AssistantWorkerDTO claim(WorkspaceRequestContext ctx, AssistantDeviceDTO device) {
        if (!turns.hasWaitingTurn(ctx.getWorkspaceId(), ctx.getOperatorUserId(), device.deviceId())) return null;
        sessions.lock(ctx);
        Long id = turns.nextDeviceTurn(ctx.getWorkspaceId(), ctx.getOperatorUserId(), device.deviceId());
        if (id == null) return null;
        var row = turns.selectById(id);
        var plan = plan(row);
        var target = sessions.target(meta(row));
        if (expired(plan) || device.agents().stream().noneMatch(agent ->
                target.provider().equals(agent.provider()) && "ready".equals(agent.status()))) {
            close(ctx, row, null, "failed", "指定助手未及时就绪，请重新检测电脑。", null);
            return null;
        }
        var job = center.claimQueuedJobById(jobId(row), List.of(JobService.ASSISTANT_JOB), worker(device),
                "电脑已领取", RUN_SECONDS + RETURN_SECONDS, true);
        if (job == null) throw invalid();
        var lease = jobs.deviceLease(ctx, jobId(row), worker(device));
        jobs.appendJobEventRef(jobs.requireExecutionLease(lease, false), "job.claimed", "execution", "电脑已领取",
                mapper.createObjectNode(), "user", "running");
        String receipt = UUID.randomUUID().toString();
        String prompt = plan.remove("prompt").asText();
        sessions.annotate(sessions.handle(row), "receiptHash", DigestUtil.sha256Hex(receipt));
        plan.put("phase", "claimed").put("deadline", deadline(RUN_SECONDS + RETURN_SECONDS));
        sessions.recordAssistantPlan(sessions.handle(row), plan);
        return new AssistantWorkerDTO(row.getTraceId(), target.provider(), prompt, receipt, RUN_SECONDS);
    }

    private String report(WorkspaceRequestContext ctx, AssistantDeviceDTO device, AssistantWorkerForm form) {
        sessions.lock(ctx);
        var row = sessions.detail(ctx, form.requestId());
        if (form.receipt() == null || !form.receipt().matches("[0-9a-f-]{36}")) throw invalid();
        String receipt = DigestUtil.sha256Hex(form.receipt());
        if (row == null && turns.clearedReceipt(ctx.getWorkspaceId(), ctx.getOperatorUserId(),
                device.deviceId(), form.requestId(), receipt)) return "closed";
        if (row == null || !device.deviceId().equals(meta(row).path("target").path("deviceId").asText())
                || !receipt.equals(meta(row).path("receiptHash").asText())) throw invalid();
        var plan = plan(row);
        if (!"running".equals(row.getStatus())) return "closed";
        if (expired(plan)) {
            close(ctx, row, null, "unknown", UNKNOWN, null);
            return "closed";
        }
        boolean stopping = "stopping".equals(phase(plan));
        if (!stopping && !"claimed".equals(phase(plan))) throw invalid();
        if ("check".equals(form.action())) return stopping ? "stop" : "running";
        var lease = jobs.deviceLease(ctx, jobId(row), worker(device));
        if (stopping || "canceled".equals(form.failure())) {
            close(ctx, row, lease, "canceled", "已停止，未采用本次结果。", null);
        } else if (form.failure() != null) {
            String text = switch (form.failure()) {
                case "timeout" -> "本机助手运行超时，请缩短要求后再试。";
                case "unauthorized" -> "请先在电脑上登录所选助手，再重新检测。";
                case "interrupted" -> UNKNOWN;
                case "overflow" -> "本机助手返回的内容过长，请缩短要求后再试。";
                case "unavailable" -> "所选本机助手暂不可用，请重新检测。";
                case "declined" -> "本次请求已在电脑上拒绝。";
                default -> Code.ASSISTANT_AGENT_FAILED.getMessage();
            };
            close(ctx, row, UNKNOWN.equals(text) ? null : lease, UNKNOWN.equals(text) ? "unknown" : "failed", text, null);
        } else {
            String text = form.text();
            if (text == null || text.isBlank() || text.length() > MAX_OUTPUT || text.indexOf(0) >= 0) {
                close(ctx, row, lease, "failed", "本机回复为空、过长或包含无效字符，未采用。", null);
                return "closed";
            }
            ContentEditCandidateDTO candidate = null;
            if (plan.hasNonNull("inputId")) {
                if (text.length() <= 24000)
                    candidate = revisions.appendEditCandidate(ctx, lease, plan.path("inputId").asLong(), text);
                if (candidate == null) {
                    close(ctx, row, lease, "failed", "改稿超出 24000 字或原稿格式限制，未生成候选，请缩短要求后再试。", null);
                    return "closed";
                }
            }
            close(ctx, row, lease, "completed", text, candidate);
        }
        return "closed";
    }

    private void close(WorkspaceRequestContext ctx, TbAgentTurn row, JobExecutionLeaseDTO lease, String status,
                       String answer, ContentEditCandidateDTO candidate) {
        var output = mapper.createObjectNode().put("turnId", row.getId().toString());
        if (candidate != null) output.put("candidateId", candidate.candidateId().toString());
        jobs.settleDeviceJob(ctx, jobId(row), lease, status, output, "completed".equals(status) ? "本机助手已回复" : answer);
        if (meta(row).hasNonNull("receiptHash")) sessions.annotate(sessions.handle(row), "usage", "用量未知");
        var cards = candidate == null ? null : candidateCards(ctx, row, candidate, answer);
        if (!sessions.completeAssistantTurn(sessions.handle(row), candidate == null ? answer : "已生成候选，请对比后再采用。",
                cards, status)) throw invalid();
    }

    private ArrayNode candidateCards(WorkspaceRequestContext ctx, TbAgentTurn row, ContentEditCandidateDTO candidate, String replacement) {
        String key = sessions.target(meta(row)).local() ? JobService.ASSISTANT_PREFIX + row.getId() : row.getTraceId();
        var input = revisions.editInputByRequest(ctx, key);
        if (input == null || !Objects.equals(input.inputId(), candidate.editInputId())
                || !Objects.equals(candidate.jobId(), jobId(row))) throw invalid();
        var frozen = input.input();
        if (replacement == null) replacement = revisions.editReplacement(frozen, candidate.document());
        var card = mapper.createObjectNode().put("kind", "edit").put("title", "选区改稿")
                .put("contentItemId", frozen.contentItemId().toString()).put("baseBodyId", frozen.baseBodyId().toString())
                .put("baseItemVersion", frozen.baseItemVersion().toString()).put("baseBodyHash", frozen.baseBodyHash())
                .put("candidateId", candidate.candidateId().toString()).put("documentHash", candidate.documentHash())
                .put("original", frozen.selectedText()).put("replacement", replacement);
        card.set("selection", mapper.valueToTree(
                com.pip.studio.module.agent.model.vo.AssistantSelectionVO.from(frozen.selection())));
        return mapper.createArrayNode().add(card);
    }
    /** 任务中心与聊天窗口共用相同停止入口。 */
    @Transactional(rollbackFor = Exception.class)
    public void stopJob(WorkspaceRequestContext ctx, Long jobId) {
        sessions.lock(ctx);
        var job = jobs.findJobRef(jobId);
        if (job == null || !JobService.isAssistantJob(job.type())
                || !Objects.equals(job.workspaceId(), ctx.getWorkspaceId())
                || !Objects.equals(job.userId(), ctx.getOperatorUserId())) throw invalid();
        var input = JobService.ASSISTANT_JOB.equals(job.type()) ? job.inputJson()
                : commands.requireCommandRef(ctx.getWorkspaceId(), job.commandId()).requestJson();
        var row = turns.selectById(AgentPayloads.parseObject(input).path("turnId").asLong());
        if (row == null || !Objects.equals(jobId(row), jobId) || !ctx.getWorkspaceId().equals(row.getWorkspaceId())
                || !ctx.getOperatorUserId().equals(row.getUserId())) throw invalid();
        stop(ctx, row.getTraceId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void stop(WorkspaceRequestContext ctx, String requestId) {
        sessions.lock(ctx);
        var row = sessions.detail(ctx, requestId);
        if (row == null) throw new BusinessException(Code.ASSISTANT_SESSION_INVALID);
        if (!"running".equals(row.getStatus())) return;
        var plan = plan(row);
        switch (phase(plan)) {
            case "waiting" -> close(ctx, row, null, "canceled", "已在电脑领取前停止。", null);
            case "claimed" -> {
                jobs.requestDeviceStop(ctx, jobId(row));
                sessions.recordAssistantPlan(sessions.handle(row), plan.put("phase", "stopping").put("deadline", deadline(25)));
            }
            case "platformChat" -> {
                jobs.cancelConfirmedJob(ctx, jobId(row));
                sessions.recordAssistantPlan(sessions.handle(row), plan.put("cancelRequested", true));
            }
            case "platformEdit" -> {
                edits.cancelJob(ctx, jobId(row));
                reconcileEdit(ctx, row);
            }
            case "stopping" -> { }
            default -> sessions.completeAssistantTurn(sessions.handle(row), "已停止接收回复。", null, "canceled");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public AssistantDeviceDTO updateDevice(WorkspaceRequestContext ctx, Long id, String action, String verification) {
        var device = devices.update(ctx, id, action, verification);
        if ("revoke".equals(action)) {
            sessions.lock(ctx);
            for (Long turnId : turns.deviceTurns(ctx.getWorkspaceId(), ctx.getOperatorUserId(), id.toString())) {
                var row = turns.selectById(turnId);
                if ("waiting".equals(phase(plan(row)))) close(ctx, row, null, "canceled", "电脑已解除连接。", null);
                else close(ctx, row, null, "unknown", UNKNOWN, null);
            }
        }
        return device;
    }

    /** 各实例均可回收，取得会话锁后重读状态，永不重派已经交给设备的任务。 */
    @Transactional(rollbackFor = Exception.class)
    public void reconcile(Long id) {
        var original = turns.selectById(id);
        if (original == null || !"running".equals(original.getStatus())) return;
        var ctx = WorkspaceRequestContext.builder().workspaceId(original.getWorkspaceId())
                .operatorUserId(original.getUserId()).traceId(original.getTraceId()).requestSource("assistant").build();
        sessions.lock(ctx);
        var row = sessions.detail(ctx, original.getTraceId());
        if (row == null || !"running".equals(row.getStatus()) || !id.equals(row.getId())) return;
        var plan = plan(row);
        if (plan.has("deadline") && !expired(plan)) return;
        switch (phase(plan)) {
            case "platformChat" -> platform.recover(row, jobId(row));
            case "platformEdit" -> {
                WorkspaceRequestContext current;
                try {
                    current = contexts.resolveExecution(row.getWorkspaceId(), row.getUserId(), "assistant",
                            row.getTraceId(), WorkspacePermissionEnum.CONTENT_READ);
                } catch (BusinessException ex) {
                    sessions.completeAssistantTurn(sessions.handle(row), "作品权限已变化，请检查原任务。", null, "failed");
                    return;
                }
                reconcileEdit(current, row);
            }
            case "waiting" -> close(ctx, row, null, "failed", "电脑未领取，请检查连接。", null);
            case "claimed", "stopping" -> close(ctx, row, null, "unknown", UNKNOWN, null);
            default -> sessions.completeAssistantTurn(sessions.handle(row), "本次回复超时，请重新提问。", null, "failed");
        }
    }

    private void reconcileEdit(WorkspaceRequestContext ctx, TbAgentTurn row) {
        var plan = plan(row);
        var result = edits.detail(ctx, plan.path("commandId").asLong());
        if (result.job() == null || !Objects.equals(result.job().jobId(), jobId(row))) throw invalid();
        if (result.quota() != null && Set.of("completed","failed","canceled","unknown").contains(result.job().status()))
            sessions.annotate(sessions.handle(row), "usage", AssistantPlatformService.usage(result.quota()));
        switch (result.job().status()) {
            case "completed" -> {
                if (result.candidate() == null) throw invalid();
                var cards = candidateCards(ctx, row, result.candidate(), null);
                sessions.completeAssistantTurn(sessions.handle(row), "已生成候选，请对比后再采用。", cards, "completed");
            }
            case "failed", "canceled", "unknown" -> sessions.completeAssistantTurn(sessions.handle(row),
                    "canceled".equals(result.job().status()) ? "已停止。" : "请到任务中心查看改稿结果。", null, result.job().status());
            default -> sessions.recordAssistantPlan(sessions.handle(row), plan.put("deadline", deadline(4))
                    .put("cancelRequested", Boolean.TRUE.equals(result.job().cancelRequested())));
        }
    }

    private ObjectNode plan(TbAgentTurn row) { return AgentPayloads.parseObject(row.getPlanJson()); }
    private ObjectNode meta(TbAgentTurn row) { return AgentPayloads.parseObject(row.getMetaJson()); }
    private String phase(ObjectNode plan) { return plan.path("phase").asText(""); }
    private Long jobId(TbAgentTurn row) { return meta(row).path("jobId").asLong(); }
    private String worker(AssistantDeviceDTO device) { return "pip-device-" + device.deviceId(); }
    private long deadline(int seconds) { return System.currentTimeMillis() + seconds * 1000L; }
    private boolean expired(ObjectNode plan) { return plan.path("deadline").asLong() <= System.currentTimeMillis(); }
    private BusinessException invalid() { return new BusinessException(Code.ASSISTANT_SCOPE_CHANGED); }
}
