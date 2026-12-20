package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.JobCompletionStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.ai.service.ManagedTextModelInvocationService;
import com.pip.studio.module.ai.service.WorkspaceTextModelInvocationService;
import com.pip.studio.module.execution.model.dto.WorkspaceCreationPolicyDTO;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.content.model.dto.ContentEditInputSnapshotDTO;
import com.pip.studio.module.content.model.dto.ContentEditPreparationDTO;
import com.pip.studio.module.content.model.dto.ContentEditSelectionDTO;
import com.pip.studio.module.content.mapper.TbContentEditInputMapper;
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

/** 中立图文选区的独立受控编辑；不覆盖人工稿，也不参与平台发送。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ContentEditService {
    /** 单次文本编辑任务最大执行时间，单位秒。 */
    public static final int JOB_TIMEOUT_SECONDS = 300;
    /** 已派发的步骤不能自动重发。 */
    private static final int MAX_JOB_ATTEMPTS = 1;
    /** 原 Job 的稳定文本步骤键。 */
    private static final String STEP_KEY = "content.article.edit";
    /** Command 仅保存有限输入引用，不包含正文。 */
    private static final int MAX_REFERENCE_CHARS = 4096;
    /** 收尾时允许的任务终态。 */
    private static final List<String> TERMINAL_STATUSES = List.of("completed", "failed", "canceled");

    private final ContentRevisionService revisions;
    private final TbContentEditInputMapper editInputs;
    private final CreationQuotaService quota;
    private final CommandService commands;
    private final JobService jobs;
    private final ManagedTextModelInvocationService text;
    private final WorkspaceContextService contexts;
    private final WorkspaceService workspaces;
    private final PlatformTransactionManager transactionManager;
    private final ObjectMapper objectMapper;
    private final WorkspaceTextModelInvocationService workspaceText;

    /**
     * 查询当前数据库是否具备选区编辑的最小事实结构，不缓存迁移前的结果。
     * @param context 已解析的空间与操作者
     * @return 结构可用时为 true；此检查不能替代正式迁移读回
     */
    public boolean isEditAvailable(WorkspaceRequestContext context) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        return Boolean.TRUE.equals(editInputs.schemaReady());
    }

    /**
     * 编辑事实结构未安装时拒绝本次动作，避免先建立确认或扣费任务。
     * @param context 当前空间与操作者
     */
    public void requireEditAvailable(WorkspaceRequestContext context) {
        if (!isEditAvailable(context)) throw new BusinessException(Code.CONTENT_EDIT_UNAVAILABLE);
    }

    /**
     * 同事务冻结当前工作稿、模型输入和独立预算确认；重复原键只读原事实。
     * @param context 明确空间和原操作者
     * @param selection 用户看到的选区及双 CAS
     * @param instruction 本次局部编辑要求
     * @param requestId 永久原请求键
     * @return 原或新报价；不预占、不调用模型
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ContentEditPreparationDTO prepare(WorkspaceRequestContext context, ContentEditSelectionDTO selection,
            String instruction, String requestId) {
        return prepare(context, selection, instruction, requestId, null);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ContentEditPreparationDTO prepare(WorkspaceRequestContext context, ContentEditSelectionDTO selection,
            String instruction, String requestId, String operation) {
        return prepare(context, selection, instruction, requestId, operation, null);
    }

    /** 在同一原稿和选区基础上继续修改本人上一版，重新冻结本轮输入与报价。 */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ContentEditPreparationDTO prepare(WorkspaceRequestContext context, ContentEditSelectionDTO selection,
            String instruction, String requestId, String operation, Long previousCandidateId) {
        requireEditAvailable(context);
        var previous = commands.lockCreationRequest(context, requestId);
        var id = previousCandidateId != null
                ? revisions.freezeEditInput(context, selection, instruction, requestId, operation, previousCandidateId)
                : operation == null ? revisions.freezeEditInput(context, selection, instruction, requestId)
                : revisions.freezeEditInput(context, selection, instruction, requestId, operation);
        var frozen = revisions.editInputByRequest(context, requestId);
        if (frozen == null || !Objects.equals(id, frozen.inputId()) || !frozen.input().executable()) {
            throw new BusinessException(Code.CONTENT_REVISION_REQUEST_CONFLICT);
        }
        if (previous != null) return verified(context, previous, frozen, requestId);
        var reference = reference(frozen);
        String json = JsonPayloads.toJsonString(reference);
        CommandRefDTO command;
        if (frozen.input().workspaceInput() != null) {
            var policy = new WorkspaceCreationPolicyDTO(1, CreationModelSourceEnum.WORKSPACE, DigestUtil.sha256Hex(json));
            command = commands.createConfirmedWorkspaceActionRef(context, null, requestId, json, policy,
                    BudgetedGenerationTypeEnum.ARTICLE_EDIT.getCommandType());
        } else {
            var policy = quota.quotePolicy(context, frozen.input().maximumQuotaUnits(), DigestUtil.sha256Hex(json));
            command = commands.createConfirmedArticleEditRef(context, new ConfirmedCreationIntentDTO(null, requestId, json, policy));
        }
        revisions.bindEditCommand(context, id, command.commandId());
        return verified(context, command, revisions.editInputByRequest(context, requestId), requestId);
    }

    /**
     * 用户确认原报价后原子预占并排队唯一 Job；正文基线变化则拒绝启动。
     * @param context 原空间和操作者
     * @param commandId 原待确认 Command
     * @param expectedScopeHash 用户查看的报价摘要
     * @return 原任务及费用状态；此方法不调用模型
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ContentEditPreparationDTO start(WorkspaceRequestContext context, Long commandId, String expectedScopeHash) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        requireEditAvailable(context);
        jobs.lockJobCreation("confirmed-command", context.getWorkspaceId() + ":" + commandId);
        var command = requireCommand(context, commandId);
        var frozen = requireInput(context, command);
        var prepared = verified(context, command, frozen, command.idempotencyKey());
        if (!Objects.equals(scopeHash(prepared), expectedScopeHash)) {
            throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        }
        if (prepared.job() != null) return prepared;
        var input = frozen.input();
        if ("insertAfter".equals(input.operation())) revisions.lockEditSelection(context, input.selection(), input.operation());
        else revisions.lockEditSelection(context, input.selection());
        if (input.workspaceInput() != null) workspaceText.verify(context, input.workspaceInput());
        else {
            var quote = text.quote(context, input.textInput());
            if (!Objects.equals(quote.inputHash(), input.textInputHash())
                    || quote.maximumQuotaUnits().compareTo(prepared.policy().maximumUnits()) != 0) {
                throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
            }
        }
        commands.approveCreation(context, commandId, expectedScopeHash);
        if (input.workspaceInput() == null) commands.attachCreationBudget(context, commandId, quota.reserve(context, commandId));
        jobs.createConfirmedJobRef(context, new ConfirmedJobIntentDTO(commandId,
                BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue(), JOB_TIMEOUT_SECONDS,
                MAX_JOB_ATTEMPTS, "等待编辑选区"));
        return snapshot(context, requireCommand(context, commandId), frozen, prepared.policy());
    }

    /**
     * 按原键只读恢复，不因当前工作稿或默认策略变化重新准备、扣费或重发。
     * @param context 原空间和操作者
     * @param requestId 原准备键
     * @return 原状态；未观察到时为空
     */
    @Transactional(readOnly = true)
    public ContentEditPreparationDTO recover(WorkspaceRequestContext context, String requestId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        var command = commands.findCreationRequest(context, requestId);
        return command == null ? null : verified(context, requireCommand(context, command.commandId()),
                requireInput(context, command), requestId);
    }

    /**
     * 按原 Command 只读查看任务和候选；从不返回冻结 Prompt。
     * @param context 原空间和操作者
     * @param commandId 原确认 ID
     * @return 原报价与成功任务的唯一候选
     */
    @Transactional(readOnly = true)
    public ContentEditPreparationDTO detail(WorkspaceRequestContext context, Long commandId) {
        var command = requireCommand(context, commandId);
        return verified(context, command, requireInput(context, command), command.idempotencyKey());
    }

    /**
     * 取消原编辑任务并收尾预算；已派发的文本步骤保留账本，不另建请求。
     * @param context 当前原操作者
     * @param jobId 原任务 ID
     * @return 当前任务状态
     */
    @Transactional(rollbackFor = Exception.class)
    public JobRefDTO cancelJob(WorkspaceRequestContext context, Long jobId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        var job = jobs.findJobRef(jobId);
        if (job == null || !Objects.equals(job.workspaceId(), context.getWorkspaceId())
                || !BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue().equals(job.type())) {
            throw new BusinessException(Code.TASK_NOT_FOUND);
        }
        var current = jobs.cancelConfirmedJob(context, jobId);
        if (TERMINAL_STATUSES.contains(current.status())) finishBudget(context.getWorkspaceId(), jobId);
        return current;
    }

    /**
     * 用原 Job 账本收敛过期/取消状态，不重新发出已派发的模型步骤。
     * @param workspaceId 扫描得到的原空间
     * @param jobId 原任务 ID
     * @return 是否有受控恢复
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean recoverJob(Long workspaceId, Long jobId) {
        var job = jobs.findJobRef(jobId);
        if (job == null || !Objects.equals(job.workspaceId(), workspaceId)
                || !BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue().equals(job.type())) return false;
        boolean changed = jobs.recoverConfirmedJob(workspaceId, jobId);
        var current = jobs.findJobRef(jobId);
        if (TERMINAL_STATUSES.contains(current.status())) finishBudget(workspaceId, jobId);
        return changed;
    }

    /**
     * Worker 用原租约、冻结输入和账本调用模型；先保存编辑候选再完成 Job。
     * @param lease 原 Worker 领取身份
     */
    @Transactional(propagation = Propagation.NEVER)
    public void execute(JobExecutionLeaseDTO lease) {
        if (lease == null || !BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue().equals(lease.jobType())) {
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
                var frozen = requireInput(context, command);
                var prepared = verified(context, command, frozen, command.idempotencyKey());
                if (!CommandService.STATUS_APPROVED.equals(command.status()) || command.confirmedTime() == null
                        || frozen.input().workspaceInput() == null && command.quotaReservationId() == null || prepared.job() == null
                        || !Objects.equals(lease.jobId(), prepared.job().jobId())
                        || lease.accountId() != null) {
                    throw new BusinessException(Code.COMMAND_STATUS_INVALID);
                }
                return new ExecutionInput(command, frozen, prepared.policy());
            });
            if (original == null) throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            var input = original.frozen().input();
            final String replacement;
            if (input.workspaceInput() != null) {
                var result = workspaceText.invoke(context, lease, STEP_KEY, input.workspaceInput());
                var evidence = result == null ? null : result.evidence();
                if (evidence == null || evidence.callStatus() != ModelCallObservationStatusEnum.RETURNED
                        || !evidence.completeResponseObserved() || !evidence.finishObserved()
                        || !"stop".equals(evidence.finishReason()) || result.reply() == null)
                    throw new BusinessException(Code.CREATIVE_GENERATION_OUTPUT_INVALID);
                replacement = result.reply();
            } else {
                var result = text.invoke(lease, original.command().quotaReservationId(),
                        original.policy().scopeHash(), STEP_KEY, input.textInput(), input.textInputHash());
                if (result.failure() != null) throw new BusinessException(result.failure());
                replacement = result.invocation().reply();
            }
            transaction.executeWithoutResult(status -> {
                jobs.requireExecutionLease(lease, false);
                if (input.workspaceInput() == null) quota.lockGenerationFinish(lease);
                var candidate = revisions.appendEditCandidate(context, lease, original.frozen().inputId(), replacement);
                var output = JsonPayloads.objectNode().put("editInputId", original.frozen().inputId().toString())
                        .put("candidateId", candidate.candidateId().toString());
                commands.completeConfirmedAction(context, lease.commandId(), output);
                jobs.finishLeasedJob(lease, JobCompletionStatusEnum.COMPLETED, output, "编辑候选待审阅");
                if (input.workspaceInput() == null) quota.finishGenerationBudget(lease.workspaceId(), lease.jobId());
            });
        } catch (Exception exception) {
            Code reason = exception instanceof BusinessException business
                    ? Code.getCodeByCodeInt(business.getCodeInt()) : Code.TEXT_MODEL_NO_CONTENT;
            if (reason == null) reason = Code.TEXT_MODEL_NO_CONTENT;
            Code failure = reason;
            try {
                transaction.executeWithoutResult(status -> {
                    boolean workspace = commands.workspaceCreationPolicy(commands.requireCommandRef(lease.workspaceId(), lease.commandId())) != null;
                    if (!workspace) quota.lockGenerationFinish(lease);
                    jobs.failLeasedAction(lease, failure);
                    if (!workspace) quota.finishGenerationBudget(lease.workspaceId(), lease.jobId());
                });
            } catch (Exception ignored) {
                log.warn("编辑任务未收敛，jobId={}，等待原租约恢复，不重发模型", lease.jobId());
            }
        }
    }

    private ContentEditPreparationDTO verified(WorkspaceRequestContext context, CommandRefDTO command,
            ContentEditInputSnapshotDTO frozen, String requestId) {
        var reference = reference(frozen);
        var workspacePolicy = commands.workspaceCreationPolicy(command);
        var policy = workspacePolicy == null ? read(command.policySnapshotJson(), CreationBudgetPolicyDTO.class) : null;
        if (!BudgetedGenerationTypeEnum.ARTICLE_EDIT.getCommandType().equals(command.commandType())
                || !Objects.equals(command.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !Objects.equals(command.idempotencyKey(), requestId)
                || !Boolean.TRUE.equals(command.requiresConfirmation())
                || command.activePlatformAccountId() != null
                || !Objects.equals(frozen.commandId(), command.commandId())
                || !Objects.equals(read(command.requestJson(), EditReference.class), reference)
                || !Objects.equals(workspacePolicy == null ? policy.scopeHash() : workspacePolicy.scopeHash(),
                    DigestUtil.sha256Hex(JsonPayloads.toJsonString(reference)))
                || (workspacePolicy == null) != (frozen.input().workspaceInput() == null)
                || workspacePolicy != null && (command.quotaReservationId() != null || frozen.input().maximumQuotaUnits() != null)
                || policy != null && policy.maximumUnits().compareTo(frozen.input().maximumQuotaUnits()) != 0) {
            throw new BusinessException(Code.CONTENT_REVISION_REQUEST_CONFLICT);
        }
        return snapshot(context, command, frozen, policy);
    }

    private ContentEditPreparationDTO snapshot(WorkspaceRequestContext context, CommandRefDTO command,
            ContentEditInputSnapshotDTO frozen, CreationBudgetPolicyDTO policy) {
        var job = jobs.findConfirmedJobRef(context, command.commandId());
        if (job != null && (!BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue().equals(job.type())
                || job.accountId() != null)) throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        var budget = command.quotaReservationId() == null || command.quotaReservationId() <= 0
                ? null : quota.detail(context, command.quotaReservationId());
        var candidate = job != null && JobCompletionStatusEnum.COMPLETED.getValue().equals(job.status())
                && CommandService.STATUS_SUCCEEDED.equals(command.status())
                ? revisions.editCandidateByInput(context, frozen.inputId(), job.jobId()) : null;
        return new ContentEditPreparationDTO(command, frozen.inputId(), frozen.inputHash(),
                frozen.input().contentItemId(), frozen.input().baseBodyId(), frozen.input().baseItemVersion(),
                frozen.input().baseBodyVersion(), frozen.input().baseBodyHash(), policy, job, budget, candidate,
                commands.workspaceCreationPolicy(command));
    }

    private String scopeHash(ContentEditPreparationDTO value) {
        return value.workspacePolicy() == null ? value.policy().scopeHash() : value.workspacePolicy().scopeHash();
    }

    private void finishBudget(Long workspaceId, Long jobId) {
        var job = jobs.findJobRef(jobId);
        if (job == null || commands.workspaceCreationPolicy(commands.requireCommandRef(workspaceId, job.commandId())) == null)
            quota.finishGenerationBudget(workspaceId, jobId);
    }

    private ContentEditInputSnapshotDTO requireInput(WorkspaceRequestContext context, CommandRefDTO command) {
        var frozen = revisions.editInputByRequest(context, command.idempotencyKey());
        if (frozen == null || !frozen.input().executable()) {
            throw new BusinessException(Code.CONTENT_REVISION_REQUEST_CONFLICT);
        }
        return frozen;
    }

    private EditReference reference(ContentEditInputSnapshotDTO frozen) {
        var input = frozen.input();
        return new EditReference(frozen.inputId(), frozen.inputHash(), input.contentItemId(), input.baseBodyId(),
                input.baseItemVersion(), input.baseBodyVersion(), input.baseBodyHash(), input.textInputHash());
    }

    private CommandRefDTO requireCommand(WorkspaceRequestContext context, Long commandId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (commandId == null || commandId <= 0) throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        var command = commands.requireCommandRef(context.getWorkspaceId(), commandId);
        if (!BudgetedGenerationTypeEnum.ARTICLE_EDIT.getCommandType().equals(command.commandType())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !Boolean.TRUE.equals(command.requiresConfirmation())
                || command.activePlatformAccountId() != null) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return command;
    }

    private <T> T read(String json, Class<T> type) {
        if (json == null || json.length() > MAX_REFERENCE_CHARS) {
            throw new BusinessException(Code.CONTENT_REVISION_REQUEST_CONFLICT);
        }
        try {
            var value = objectMapper.readerFor(type).with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(json);
            if (value == null) throw new BusinessException(Code.CONTENT_REVISION_REQUEST_CONFLICT);
            return type.cast(value);
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.CONTENT_REVISION_REQUEST_CONFLICT);
        }
    }

    private void requirePermission(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
    }

    private record EditReference(Long inputId, String inputHash, Long contentItemId, Long baseBodyId,
            Long baseItemVersion, Long baseBodyVersion, String baseBodyHash, String textInputHash) {
    }

    private record ExecutionInput(CommandRefDTO command, ContentEditInputSnapshotDTO frozen,
            CreationBudgetPolicyDTO policy) {
    }
}
