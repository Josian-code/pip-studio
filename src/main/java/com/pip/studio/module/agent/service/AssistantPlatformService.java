package com.pip.studio.module.agent.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.common.enums.JobCompletionStatusEnum;
import com.pip.studio.common.enums.ModelSelectionReasonEnum;
import com.pip.studio.common.enums.QuotaBudgetStatusEnum;
import com.pip.studio.module.billing.model.dto.QuotaBudgetSnapshotDTO;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.agent.entity.TbAgentTurn;
import com.pip.studio.module.agent.model.dto.AssistantExecutionPayload;
import com.pip.studio.module.agent.model.vo.AssistantQuoteVO;
import com.pip.studio.module.agent.service.AgentService.AgentTurnRecord;
import com.pip.studio.module.ai.model.dto.ManagedTextStepInputDTO;
import com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO;
import com.pip.studio.module.ai.model.dto.TextModelInvocationDTO;
import com.pip.studio.module.ai.model.dto.WorkspaceTextStepInputDTO;
import com.pip.studio.module.ai.service.CreationModelSelectionService;
import com.pip.studio.module.ai.service.ManagedTextModelInvocationService;
import com.pip.studio.module.ai.service.TextModelRuntimeService;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.execution.model.dto.ConfirmedCreationIntentDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedJobIntentDTO;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.model.dto.WorkspaceCreationPolicyDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobCenterService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** 平台短答在原 HTTP 线程领取一次。报价不发请求，受理和收尾各自为短事务。 */
@Service
@RequiredArgsConstructor
public class AssistantPlatformService {
    private static final BudgetedGenerationTypeEnum TYPE = BudgetedGenerationTypeEnum.ASSISTANT_CHAT;
    private static final int PERSONAL_LEASE_SECONDS = 180;
    private final CreationModelSelectionService selections;
    private final ManagedTextModelInvocationService managed;
    private final TextModelRuntimeService personal;
    private final CreationQuotaService quota;
    private final CommandService commands;
    private final JobService jobs;
    private final JobCenterService center;
    private final AgentService sessions;
    private final ObjectMapper mapper;

    record Prompt(String system, String user) {
        @Override public String toString() { return "AssistantPrompt"; }
    }
    record Step(ModelSelectionPreviewDTO model, WorkspaceTextStepInputDTO workspace,
                ManagedTextStepInputDTO hosted, String hash, BigDecimal units) {}
    record Plan(Step planner, Step answer, AssistantQuoteVO quote, BigDecimal maximum) {}
    record Run(Plan plan, JobExecutionLeaseDTO lease, Long reservationId) {}

    ModelSelectionPreviewDTO model(WorkspaceRequestContext ctx) {
        var model = selections.selected(ctx, CreationModelRoleEnum.EXECUTOR);
        if (!configured(model)) throw new BusinessException(Code.MODEL_SELECTION_INVALID,
                "当前选择的文本执行模型不可用，请检查模型设置，或选择已连接的电脑。");
        return model;
    }

    private boolean configured(ModelSelectionPreviewDTO model) {
        return model != null && model.reason() == ModelSelectionReasonEnum.CONFIGURED && model.source() != null
                && model.configurationId() != null && model.configurationHash() != null;
    }

    /** 不以另一个来源替代未配置的角色。独立策略模型缺失时只使用已展示的执行模型作答。 */
    Plan prepare(WorkspaceRequestContext ctx, AssistantExecutionPayload payload, Prompt route, Prompt chat, String context) {
        var executor = model(ctx);
        var strategy = route == null ? null : selections.selected(ctx, CreationModelRoleEnum.STRATEGY);
        if (configured(strategy) && executor.source() != strategy.source())
            throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
        var planner = configured(strategy) ? step(ctx, strategy, route, true) : null;
        var answer = step(ctx, executor, chat, false);
        var maximum = answer.units().add(planner == null ? BigDecimal.ZERO : planner.units());
        var identity = List.of("assistant.chat.v2", ctx.getWorkspaceId(), ctx.getOperatorUserId(),
                Objects.toString(payload.sessionId(), "new"), Objects.toString(payload.sessionVersion(), ""),
                payload.requestId(), payload.contextRefs(), executor.source(), executor.configurationHash(),
                answer.hash(), planner == null ? "" : planner.hash(), maximum.toPlainString());
        String hash = DigestUtil.sha256Hex(mapper.valueToTree(identity).toString());
        boolean hosted = executor.source() == CreationModelSourceEnum.MANAGED;
        if (hosted) quota.quotePolicy(ctx, maximum, hash);
        String notice = Objects.toString(executor.dataHandlingNotice(), "");
        if (planner != null && !Objects.equals(strategy.dataHandlingNotice(), executor.dataHandlingNotice()))
            notice += " " + Objects.toString(strategy.dataHandlingNotice(), "");
        String configuration = DigestUtil.sha256Hex(executor.configurationHash() + ":"
                + (planner == null ? "" : strategy.configurationHash()));
        return new Plan(planner, answer, new AssistantQuoteVO(hash, configuration, executor.source().getValue(), executor.model(),
                planner == null ? "" : strategy.model(), hosted ? maximum.stripTrailingZeros().toPlainString() : "",
                planner == null ? 1 : 2, notice.strip(), context), maximum);
    }

    private Step step(WorkspaceRequestContext ctx, ModelSelectionPreviewDTO model, Prompt prompt, boolean routing) {
        double temperature = routing ? 0.05 : 0.7;
        if (model.source() == CreationModelSourceEnum.MANAGED) {
            var input = new ManagedTextStepInputDTO(1, model.configurationId(), model.configurationHash(),
                    prompt.system(), prompt.user(), temperature);
            var quote = managed.quote(ctx, input);
            return new Step(model, null, input, quote.inputHash(), quote.maximumQuotaUnits());
        }
        var input = new WorkspaceTextStepInputDTO(1, model, prompt.system(), prompt.user(), temperature,
                routing ? 300 : 1200, routing ? 60 : 90);
        return new Step(model, input, null, DigestUtil.sha256Hex(mapper.valueToTree(input).toString()), BigDecimal.ZERO);
    }

    /** 会话锁内复核确认、创建唯一意图和 Job，并在同一事务内领取，避免异步队列重复调用。 */
    Run start(WorkspaceRequestContext ctx, AgentTurnRecord turn, AssistantExecutionPayload payload, Plan plan) {
        if (plan == null || !Objects.equals(plan.quote().hash(), payload.confirmedQuote())
                || (!payload.contextRefs().isEmpty() || plan.answer().hosted() != null) && !payload.confirmed()) {
            throw new BusinessException(Code.ASSISTANT_SCOPE_CHANGED, "模型、资料或费用范围有变化，请重新核对后发送。");
        }
        var quote = plan.quote();
        String intent = mapper.createObjectNode().put("turnId", turn.agentTurnId().toString()).put("quote", quote.hash())
                .put("source", quote.source()).put("model", quote.model()).put("planner", quote.planner())
                .put("maximumCalls", quote.maximumCalls()).toString();
        String key = "assistant:chat:" + turn.agentTurnId();
        boolean hosted = plan.answer().hosted() != null;
        var command = hosted
                ? commands.createConfirmedAssistantRef(ctx, new ConfirmedCreationIntentDTO(null, key, intent,
                        quota.quotePolicy(ctx, plan.maximum(), quote.hash())))
                : commands.createConfirmedWorkspaceActionRef(ctx, null, key, intent,
                        new WorkspaceCreationPolicyDTO(1, CreationModelSourceEnum.WORKSPACE, quote.hash()), TYPE.getCommandType());
        commands.approveCreation(ctx, command.commandId(), quote.hash());
        Long reservation = null;
        if (hosted) {
            var budget = quota.reserve(ctx, command.commandId());
            commands.attachCreationBudget(ctx, command.commandId(), budget);
            reservation = budget.reservationId();
        }
        // 托管策略每次调用最长 600 秒，失去进程后只回收，不另发一次。
        int seconds = hosted ? quote.maximumCalls() * 600 + 30 : PERSONAL_LEASE_SECONDS;
        var job = jobs.createConfirmedJobRef(ctx, new ConfirmedJobIntentDTO(command.commandId(), TYPE.getValue(),
                seconds, 1, "等待平台助手回复"));
        String worker = "assistant-" + turn.agentTurnId();
        var claimed = center.claimQueuedJobById(job.jobId(), List.of(TYPE.getValue()), worker, "平台助手已受理", seconds, true);
        if (claimed == null) throw new BusinessException(Code.JOB_LEASE_LOST);
        var lease = new JobExecutionLeaseDTO(job.jobId(), job.workspaceId(), command.commandId(), job.userId(),
                job.accountId(), job.type(), worker, claimed.getExecutionToken(), job.traceId());
        jobs.appendJobEventRef(jobs.requireExecutionLease(lease, false), "job.claimed", "execution", "平台助手已受理",
                mapper.createObjectNode(), "user", "running");
        sessions.bindJob(turn, job.jobId(), mapper.createObjectNode().put("phase", "platformChat")
                .put("deadline", System.currentTimeMillis() + seconds * 1000L).put("modelLabel",
                        modelLabel(plan, plan.planner() != null)));
        return new Run(plan, lease, reservation);
    }

    static String modelLabel(Plan plan, boolean routingOnly) {
        String origin = plan.answer().hosted() == null ? "我的配置 · " : "平台托管 · ";
        if (plan.planner() == null) return origin + plan.quote().model();
        String routing = "意图识别 " + plan.quote().planner();
        return origin + (routingOnly ? routing : plan.quote().model() + " · " + routing);
    }

    /** 调用前检查本人的原选择与配置版本，绝不自动尝试另一模型。 */
    String invoke(WorkspaceRequestContext ctx, Run run, boolean routing, Consumer<String> chunks) {
        var step = routing ? run.plan().planner() : run.plan().answer();
        var model = step.model();
        var selected = selections.selected(ctx, model.role());
        if (!configured(selected) || model.source() != selected.source()
                || !Objects.equals(model.configurationId(), selected.configurationId())
                || !Objects.equals(model.configurationVersion(), selected.configurationVersion())
                || !Objects.equals(model.configurationHash(), selected.configurationHash())) {
            throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
        }
        String key = routing ? "assistant.plan" : "assistant.reply";
        TextModelInvocationDTO result;
        if (step.hosted() != null) {
            var response = managed.invoke(run.lease(), run.reservationId(), run.plan().quote().hash(), key,
                    step.hosted(), step.hash());
            if (response.failure() != null) throw new BusinessException(response.failure());
            result = response.invocation();
        } else {
            jobs.beginWorkspaceTextCall(run.lease(), key, step.hash());
            result = personal.invokeFrozenText(ctx, step.workspace(), chunks);
            jobs.completeWorkspaceTextCall(run.lease(), key, step.hash(), mapper.valueToTree(result.evidence()));
        }
        String text = result == null ? null : result.reply();
        if (text == null || text.isBlank() || text.length() > 64000 || text.indexOf(0) >= 0)
            throw new BusinessException(Code.ASSISTANT_STREAM_FAILED);
        return text;
    }

    /** 先锁定本人原轮次，再锁 Job 和预算。取消优先于迟到回复，未消费的预占同步释放。 */
    @Transactional(rollbackFor = Exception.class)
    public void finish(WorkspaceRequestContext ctx, AgentTurnRecord turn, Run run, String text, ArrayNode cards, boolean ok) {
        sessions.lock(ctx);
        var lease = run.lease();
        var job = jobs.requireExecutionLease(lease, true);
        if (run.reservationId() != null) quota.lockGenerationFinish(lease);
        boolean canceled = Boolean.TRUE.equals(job.cancelRequested());
        if (ok && !canceled) {
            var output = mapper.createObjectNode().put("turnId", turn.agentTurnId().toString());
            commands.completeConfirmedAction(ctx, lease.commandId(), output);
            jobs.finishLeasedJob(lease, JobCompletionStatusEnum.COMPLETED, output, "平台助手已回复");
        } else {
            jobs.failLeasedAction(lease, canceled ? Code.JOB_CANCELED : Code.ASSISTANT_STREAM_FAILED);
        }
        if (run.reservationId() != null) settle(turn, job.jobId());
        if (!sessions.completeAssistantTurn(turn, canceled ? "已停止接收回复。" : text, canceled ? null : cards,
                canceled ? "canceled" : ok ? "completed" : "failed")) throw new BusinessException(Code.JOB_LEASE_LOST);
    }

    void recover(TbAgentTurn row, Long jobId) {
        jobs.recoverConfirmedJob(row.getWorkspaceId(), jobId);
        var job = jobs.findJobRef(jobId);
        if (job == null || !TYPE.getValue().equals(job.type()) || !Objects.equals(job.userId(), row.getUserId())
                || !Objects.equals(job.workspaceId(), row.getWorkspaceId()) || "running".equals(job.status())) return;
        var turn = sessions.handle(row);
        Long budget = commands.requireCommandRef(job.workspaceId(), job.commandId()).quotaReservationId();
        if (budget != null && budget > 0) settle(turn, jobId);
        boolean stopped = "canceled".equals(job.status());
        sessions.completeAssistantTurn(turn, stopped ? "已停止接收回复。" : "本轮执行中断，请到任务中心核对。未自动重发。",
                null, stopped ? "canceled" : "unknown");
    }

    private void settle(AgentTurnRecord turn, Long jobId) {
        var budget = quota.finishGenerationBudget(turn.workspaceId(), jobId);
        sessions.annotate(turn, "usage", usage(budget));
    }

    static String usage(QuotaBudgetSnapshotDTO budget) {
        return budget.status() == QuotaBudgetStatusEnum.CLOSED
                ? "使用 " + budget.consumedUnits().stripTrailingZeros().toPlainString() + " 额度" : "用量待核对";
    }
}
