package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.JobCompletionStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.content.entity.TbCreativeReplicaAnalysisCandidate;
import com.pip.studio.module.content.mapper.TbCreativeReplicaAnalysisCandidateMapper;
import com.pip.studio.module.content.model.dto.CreativeReplicaAnalysisCandidateDTO;
import com.pip.studio.module.content.model.dto.CreativeReplicaAnalysisFrozenDTO;
import com.pip.studio.module.content.model.dto.CreativeReplicaAnalysisPreparationDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefSnapshotDTO;
import com.pip.studio.module.content.model.form.CreativeReplicaAnalysisAdoptForm;
import com.pip.studio.module.ai.service.ManagedTextModelInvocationService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedCreationIntentDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedJobIntentDTO;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Objects;

/** 复刻方法分析 Owner；冻结、确认、模型账本、候选和恢复不依赖 HTTP 生命周期。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CreativeReplicaAnalysisService {
    /** 受限 Command 引用长度上限；不允许在此保存原文。 */
    private static final int MAX_REFERENCE_CHARS = 8192;
    /** 模型候选可能含多栏原文短锚点，读取时单独限制体积。 */
    private static final int MAX_CANDIDATE_CHARS = 65536;
    /** 一次分析及账本收尾的总执行预算，单位秒。 */
    public static final int JOB_TIMEOUT_SECONDS = 300;
    /** 已发起文本步骤不能自动再次领取后换键重发。 */
    private static final int MAX_JOB_ATTEMPTS = 1;
    /** 冻结分析的稳定步骤键；同一 Job 只有一次发送许可。 */
    private static final String STEP_KEY = "content.replica.analysis";
    /** 已结束的受控任务，取消和恢复时需结算原预算。 */
    private static final List<String> TERMINAL_JOB_STATUSES = List.of("completed", "failed", "canceled");

    private final CreativeReplicaAnalysisInputService inputs;
    private final CreativeBriefService briefs;
    private final CreativeSourceSnapshotService sources;
    private final CreationQuotaService quota;
    private final CommandService commands;
    private final JobService jobs;
    private final ManagedTextModelInvocationService text;
    private final CreativeReplicaAnalysisResultParser parser;
    private final TbCreativeReplicaAnalysisCandidateMapper candidates;
    private final WorkspaceContextService contexts;
    private final WorkspaceService workspaces;
    private final PlatformTransactionManager transactionManager;
    private final ObjectMapper objectMapper;

    /**
     * 在同一短事务中冻结已读链接与分析报价，并建立唯一的待确认 Command。
     * @param context 原操作者及 Workspace
     * @param briefId 复刻草稿 ID
     * @param expectedVersion 用户看到的头版本
     * @param requestId 永久原请求键，重复调用只读原输入与原确认
     * @return 原或新分析确认；不预占额度、不创建 Job、不调用模型
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CreativeReplicaAnalysisPreparationDTO prepare(WorkspaceRequestContext context, Long briefId,
            Long expectedVersion, String requestId) {
        var previous = commands.lockCreationRequest(context, requestId);
        if (previous != null) {
            return replay(context, previous, briefId, expectedVersion, requestId);
        }
        var frozen = inputs.freeze(context, briefId, expectedVersion, requestId);
        var brief = briefs.detail(context, briefId);
        if (!Objects.equals(brief.version(), expectedVersion)) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        }
        Long accountId = brief.preview().input().accountId();
        var reference = reference(frozen, accountId);
        String json = JsonPayloads.toJsonString(reference);
        String scopeHash = DigestUtil.sha256Hex(json);
        var policy = quota.quotePolicy(context, frozen.input().maximumQuotaUnits(), scopeHash);
        var command = commands.createConfirmedReplicaAnalysisRef(context,
                new ConfirmedCreationIntentDTO(accountId, requestId, json, policy));
        return verified(command, reference, policy, frozen, context, requestId);
    }

    /**
     * 用户确认原范围和独立费用后预占并创建唯一分析 Job；同一确认不能再次收费或重开终态。
     * @param context 原空间和操作者
     * @param commandId 准备所得 Command
     * @param expectedScopeHash 用户实际查看的原摘要
     * @return 原任务及预算状态；请求线程不调用模型
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CreativeReplicaAnalysisPreparationDTO start(WorkspaceRequestContext context, Long commandId,
            String expectedScopeHash) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        jobs.lockJobCreation("confirmed-command", context.getWorkspaceId() + ":" + commandId);
        var command = requireCommand(context, commandId);
        var original = replay(context, command, readReference(command.requestJson()).briefId(),
                readReference(command.requestJson()).briefVersion(), command.idempotencyKey());
        if (!Objects.equals(expectedScopeHash, original.policy().scopeHash())) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        if (original.job() != null) return original;
        var current = briefs.lockForSourceResolution(context, original.briefId(), original.briefVersion());
        if (!Objects.equals(current.sourceSnapshotId(), original.sourceSnapshotId())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        }
        var frozen = inputs.frozenByRequest(context, command.idempotencyKey());
        var quote = text.quote(context, frozen.input().textInput());
        if (!Objects.equals(quote.inputHash(), frozen.input().textInputHash())
                || quote.maximumQuotaUnits().compareTo(original.policy().maximumUnits()) != 0) {
            throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
        }
        commands.approveCreation(context, commandId, expectedScopeHash);
        commands.attachCreationBudget(context, commandId, quota.reserve(context, commandId));
        jobs.createConfirmedJobRef(context, new ConfirmedJobIntentDTO(commandId,
                BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue(), JOB_TIMEOUT_SECONDS,
                MAX_JOB_ATTEMPTS, "等待分析创作方法"));
        return snapshot(context, requireCommand(context, commandId), frozen, original.policy());
    }

    /**
     * 只读恢复原请求键，绝不按当前 Brief 或当前模型配置再准备一次分析。
     * @param context 原空间和操作者，要求内容读取权限
     * @param requestId 原永久准备键
     * @return 原确认、预算和候选，不存在时为空
     */
    @Transactional(readOnly = true)
    public CreativeReplicaAnalysisPreparationDTO recover(WorkspaceRequestContext context, String requestId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        var command = commands.findCreationRequest(context, requestId);
        if (command == null) return null;
        return replay(context, requireCommand(context, command.commandId()),
                readReference(command.requestJson()).briefId(), readReference(command.requestJson()).briefVersion(), requestId);
    }

    /**
     * 按原 Command 读取状态，不暴露冻结 Prompt 或第三方原文。
     * @param context 原空间和操作者
     * @param commandId 原分析 Command
     * @return 原确认及分析任务状态
     */
    @Transactional(readOnly = true)
    public CreativeReplicaAnalysisPreparationDTO detail(WorkspaceRequestContext context, Long commandId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        var command = requireCommand(context, commandId);
        var reference = readReference(command.requestJson());
        return replay(context, command, reference.briefId(), reference.briefVersion(), command.idempotencyKey());
    }

    /** 只采用本人已完成任务的不可变候选；客户端文本是审阅后的原创方法，不是分析证明。 */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CreativeBriefSnapshotDTO adopt(WorkspaceRequestContext context, CreativeReplicaAnalysisAdoptForm form) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        if (form == null || !Objects.equals(context.getWorkspaceId(), form.workspaceId())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_INVALID);
        }
        var command = requireCommand(context, form.commandId());
        var reference = readReference(command.requestJson());
        if (!Objects.equals(reference.briefId(), form.briefId())
                || !Objects.equals(reference.briefVersion(), form.expectedVersion())
                || !Objects.equals(reference.sourceSnapshotId(), form.sourceSnapshotId())
                || !Objects.equals(reference.sourceSnapshotHash(), form.sourceSnapshotHash())) {
            throw new BusinessException(Code.CREATIVE_SOURCE_ADOPTION_CONFLICT);
        }
        var prepared = replay(context, command, reference.briefId(), reference.briefVersion(),
                command.idempotencyKey());
        if (!CommandService.STATUS_SUCCEEDED.equals(command.status()) || prepared.job() == null
                || !JobCompletionStatusEnum.COMPLETED.getValue().equals(prepared.job().status())
                || prepared.candidate() == null || !Objects.equals(prepared.candidateId(), form.candidateId())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        var frozen = inputs.frozenByRequest(context, command.idempotencyKey());
        return briefs.adoptAnalyzedReplicaMethod(context, form, frozen, sources.detail(context, form.sourceSnapshotId()));
    }

    /**
     * 取消分析任务；排队任务连同预算收尾，已发出的文本步骤仍保留账本核对。
     * @param context 原空间和操作者
     * @param jobId 原分析任务
     * @return 当前任务状态
     */
    @Transactional(rollbackFor = Exception.class)
    public JobRefDTO cancelJob(WorkspaceRequestContext context, Long jobId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        var job = jobs.findJobRef(jobId);
        if (job == null || !Objects.equals(job.workspaceId(), context.getWorkspaceId())
                || !BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue().equals(job.type())) {
            throw new BusinessException(Code.TASK_NOT_FOUND);
        }
        var current = jobs.cancelConfirmedJob(context, jobId);
        if (TERMINAL_JOB_STATUSES.contains(current.status())) quota.finishGenerationBudget(context.getWorkspaceId(), jobId);
        return current;
    }

    /**
     * 过期或取消的分析任务使用原账本恢复；不会重新发出已经 dispatch 的文本步骤。
     * @param workspaceId 扫描所得租户
     * @param jobId 扫描所得任务
     * @return 是否发生受控恢复
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean recoverJob(Long workspaceId, Long jobId) {
        var job = jobs.findJobRef(jobId);
        if (job == null || !Objects.equals(job.workspaceId(), workspaceId)
                || !BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue().equals(job.type())) return false;
        boolean changed = jobs.recoverConfirmedJob(workspaceId, jobId);
        var current = jobs.findJobRef(jobId);
        if (TERMINAL_JOB_STATUSES.contains(current.status())) quota.finishGenerationBudget(workspaceId, jobId);
        return changed;
    }

    /**
     * Worker 只消费原租约、冻结输入和账本；输出候选持久化前不得报告任务成功。
     * @param lease 已从数据库领取的执行身份，不接受 HTTP 提供
     */
    @Transactional(propagation = Propagation.NEVER)
    public void execute(JobExecutionLeaseDTO lease) {
        if (lease == null || !BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue().equals(lease.jobType())) {
            throw new BusinessException(Code.JOB_LEASE_LOST);
        }
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        try {
            var context = contexts.resolveExecution(lease.workspaceId(), lease.operatorUserId(), "job",
                    lease.traceId(), WorkspacePermissionEnum.CONTENT_WRITE);
            var original = transaction.execute(status -> {
                jobs.requireExecutionLease(lease, false);
                var command = requireCommand(context, lease.commandId());
                var reference = readReference(command.requestJson());
                var prepared = replay(context, command, reference.briefId(), reference.briefVersion(),
                        command.idempotencyKey());
                if (!CommandService.STATUS_APPROVED.equals(command.status()) || command.confirmedTime() == null
                        || command.quotaReservationId() == null || command.quotaReservationId() <= 0
                        || !Objects.equals(lease.accountId(), reference.accountId())
                        || prepared.job() == null || !Objects.equals(prepared.job().jobId(), lease.jobId())) {
                    throw new BusinessException(Code.COMMAND_STATUS_INVALID);
                }
                return new ExecutionInput(command, inputs.frozenByRequest(context, command.idempotencyKey()),
                        prepared.policy());
            });
            if (original == null) throw new BusinessException(Code.CREATIVE_GENERATION_INTERRUPTED);
            var result = text.invoke(lease, original.command().quotaReservationId(), original.policy().scopeHash(),
                    STEP_KEY, original.frozen().input().textInput(), original.frozen().input().textInputHash());
            if (result.failure() != null) throw new BusinessException(result.failure());
            var candidate = parser.parse(result.invocation().reply(),
                    original.frozen().input().textInput().userPrompt());
            transaction.executeWithoutResult(status -> {
                jobs.requireExecutionLease(lease, false);
                quota.lockGenerationFinish(lease);
                requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
                var row = new TbCreativeReplicaAnalysisCandidate();
                row.setId(IdWorker.getId());
                row.setWorkspaceId(context.getWorkspaceId());
                row.setAnalysisInputId(original.frozen().id());
                row.setJobId(lease.jobId());
                row.setCreateUserId(context.getOperatorUserId());
                row.setCandidateJson(JsonPayloads.toJsonString(candidate));
                if (candidates.insertIfAbsent(row) != 1) {
                    var previous = candidates.find(context.getWorkspaceId(), original.frozen().id(), lease.jobId(),
                            context.getOperatorUserId());
                    if (previous == null || !Objects.equals(JsonPayloads.parseJson(previous.getCandidateJson()),
                            JsonPayloads.toJsonNode(candidate))) {
                        throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
                    }
                    row = previous;
                }
                var output = JsonPayloads.objectNode().put("analysisInputId", original.frozen().id().toString())
                        .put("candidateId", row.getId().toString());
                commands.completeConfirmedAction(context, lease.commandId(), output);
                jobs.finishLeasedJob(lease, JobCompletionStatusEnum.COMPLETED, output, "复刻方法待审阅");
                quota.finishGenerationBudget(lease.workspaceId(), lease.jobId());
            });
        } catch (Exception exception) {
            Code reason = exception instanceof BusinessException business
                    ? Code.getCodeByCodeInt(business.getCodeInt()) : Code.TEXT_MODEL_NO_CONTENT;
            if (reason == null) reason = Code.TEXT_MODEL_NO_CONTENT;
            Code failure = reason;
            try {
                transaction.executeWithoutResult(status -> {
                    quota.lockGenerationFinish(lease);
                    jobs.failLeasedAction(lease, failure);
                    quota.finishGenerationBudget(lease.workspaceId(), lease.jobId());
                });
            } catch (Exception ignored) {
                log.warn("复刻分析任务未收敛，jobId={}，等待原租约恢复，不重发模型", lease.jobId());
            }
        }
    }

    private CreativeReplicaAnalysisPreparationDTO replay(WorkspaceRequestContext context, CommandRefDTO command,
            Long briefId, Long expectedVersion, String requestId) {
        var frozen = inputs.frozenByRequest(context, requestId);
        if (frozen == null || !Objects.equals(frozen.input().briefId(), briefId)
                || !Objects.equals(frozen.input().briefVersion(), expectedVersion)) {
            throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
        }
        var reference = reference(frozen, command.activePlatformAccountId());
        var policy = readPolicy(command.policySnapshotJson());
        return verified(command, reference, policy, frozen, context, requestId);
    }

    private CreativeReplicaAnalysisPreparationDTO verified(CommandRefDTO command, AnalysisReference reference,
            CreationBudgetPolicyDTO policy, CreativeReplicaAnalysisFrozenDTO frozen,
            WorkspaceRequestContext context, String requestId) {
        if (command == null || !BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getCommandType().equals(command.commandType())
                || !Objects.equals(command.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !Objects.equals(command.idempotencyKey(), requestId)
                || !Objects.equals(command.activePlatformAccountId(), reference.accountId())
                || !Boolean.TRUE.equals(command.requiresConfirmation())
                || !Objects.equals(readReference(command.requestJson()), reference)
                || !Objects.equals(policy.scopeHash(), DigestUtil.sha256Hex(JsonPayloads.toJsonString(reference)))
                || policy.maximumUnits().compareTo(frozen.input().maximumQuotaUnits()) != 0) {
            throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
        }
        return snapshot(context, command, frozen, policy);
    }

    private CreativeReplicaAnalysisPreparationDTO snapshot(WorkspaceRequestContext context, CommandRefDTO command,
            CreativeReplicaAnalysisFrozenDTO frozen, CreationBudgetPolicyDTO policy) {
        var job = jobs.findConfirmedJobRef(context, command.commandId());
        if (job != null && (!BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue().equals(job.type())
                || !Objects.equals(job.accountId(), command.activePlatformAccountId()))) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        var budget = command.quotaReservationId() == null ? null : quota.detail(context, command.quotaReservationId());
        CreativeReplicaAnalysisCandidateDTO candidate = null;
        Long candidateId = null;
        if (job != null && JobCompletionStatusEnum.COMPLETED.getValue().equals(job.status())
                && CommandService.STATUS_SUCCEEDED.equals(command.status())) {
            var row = candidates.find(context.getWorkspaceId(), frozen.id(), job.jobId(), context.getOperatorUserId());
            if (row == null) throw new BusinessException(Code.CREATIVE_BRIEF_DATA_INVALID);
            candidate = read(row.getCandidateJson(), CreativeReplicaAnalysisCandidateDTO.class, MAX_CANDIDATE_CHARS);
            candidateId = row.getId();
        }
        return new CreativeReplicaAnalysisPreparationDTO(command, frozen.id(), frozen.inputHash(),
                frozen.input().briefId(), frozen.input().briefVersion(), frozen.input().sourceSnapshotId(),
                frozen.input().sourceSnapshotHash(), policy, job, budget, candidateId, candidate);
    }

    private AnalysisReference reference(CreativeReplicaAnalysisFrozenDTO frozen, Long accountId) {
        var input = frozen.input();
        return new AnalysisReference(frozen.id(), frozen.inputHash(), input.briefId(), input.briefVersion(),
                input.sourceSnapshotId(), input.sourceSnapshotHash(), input.contextHash(),
                input.textInputHash(), accountId);
    }

    private AnalysisReference readReference(String json) {
        return read(json, AnalysisReference.class);
    }

    private CommandRefDTO requireCommand(WorkspaceRequestContext context, Long commandId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (commandId == null || commandId <= 0) throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        var command = commands.requireCommandRef(context.getWorkspaceId(), commandId);
        if (!BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getCommandType().equals(command.commandType())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !Boolean.TRUE.equals(command.requiresConfirmation())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return command;
    }

    private CreationBudgetPolicyDTO readPolicy(String json) {
        return read(json, CreationBudgetPolicyDTO.class);
    }

    private <T> T read(String json, Class<T> type) {
        return read(json, type, MAX_REFERENCE_CHARS);
    }

    private <T> T read(String json, Class<T> type, int maximumChars) {
        if (json == null || json.length() > maximumChars) {
            throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
        }
        try {
            T value = objectMapper.readerFor(type).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(json);
            if (value == null) throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
            return value;
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.CREATIVE_BRIEF_REQUEST_CONFLICT);
        }
    }

    private record AnalysisReference(Long inputId, String inputHash, Long briefId, Long briefVersion,
            Long sourceSnapshotId, String sourceSnapshotHash, String contextHash, String textInputHash,
            Long accountId) {
    }

    private record ExecutionInput(CommandRefDTO command, CreativeReplicaAnalysisFrozenDTO frozen,
            CreationBudgetPolicyDTO policy) {
    }

    private void requirePermission(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
    }
}
