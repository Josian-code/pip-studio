package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.ContentJobTypeEnum;
import com.pip.studio.common.enums.JobCompletionStatusEnum;
import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.common.enums.QuotaStepStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.ai.service.ManagedImageModelInvocationService;
import com.pip.studio.module.ai.service.ManagedImageStepQuoteService;
import com.pip.studio.module.ai.service.WorkspaceImageModelInvocationService;
import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.billing.model.dto.QuotaImageStepRecordDTO;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.content.mapper.TbContentImageEditCandidateMapper;
import com.pip.studio.module.content.model.dto.ContentImageEditInputSnapshotDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditIntentDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditPreparationDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditReferenceDTO;
import com.pip.studio.module.content.model.dto.ContentRevisionWorkspaceDTO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedJobIntentDTO;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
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

/** 一个单图编辑Owner统一处理五目标；采用之前始终保留原工作稿。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ContentImageEditService {
    /** 默认图片任务限时；具体任务再加原策略调用上限，单位秒。 */
    public static final int JOB_TIMEOUT_SECONDS = 900;
    /** 不重新派发未知图片步骤。 */
    private static final int MAX_JOB_ATTEMPTS = 1;
    /** 精简确认引用原载荷上限，单位UTF-16单元。 */
    private static final int MAX_REFERENCE_CHARS = 4096;
    /** 预算收尾所支持的原任务终态。 */
    private static final List<String> TERMINAL_STATUSES = List.of("completed", "failed", "canceled");

    private final ContentImageEditInputService inputs;
    private final ContentRevisionService revisions;
    private final ContentImageSelectionPatchService patches;
    private final TbContentImageEditCandidateMapper candidates;
    private final ManagedImageStepQuoteService quotes;
    private final ManagedImageModelInvocationService models;
    private final WorkspaceImageModelInvocationService workspaceModels;
    private final ImmutableImageService images;
    private final CommandService commands;
    private final JobService jobs;
    private final CreationQuotaService quota;
    private final WorkspaceService workspaces;
    private final WorkspaceContextService contexts;
    private final PlatformTransactionManager transactionManager;
    private final ObjectMapper objectMapper;

    /**
     * 分阶段准备单图编辑，同键重放不捕获参考图也不重报价。
     * @param context 显式空间与原操作者
     * @param intent 原精确稿及用户图片要求
     * @return 唯一原确认及报价，不预占、不执行模型
     */
    @Transactional(propagation = Propagation.NEVER)
    public ContentImageEditPreparationDTO prepare(WorkspaceRequestContext context, ContentImageEditIntentDTO intent) {
        available(context);
        String requestHash = inputs.requestHash(context, intent);
        var previous = inputs.findByRequest(context, intent.requestId());
        if (previous != null) {
            if (!Objects.equals(previous.requestHash(), requestHash)) throw new BusinessException(Code.CONTENT_REVISION_REQUEST_CONFLICT);
            return verified(context, command(context, previous.commandId()), previous);
        }
        var compiled = inputs.compile(context, intent);
        var frozen = transaction().execute(status -> inputs.freezeAndBind(context, intent, compiled));
        if (frozen == null) throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        return verified(context, command(context, frozen.commandId()), frozen);
    }

    /**
     * 确认原图片报价并预占，只有首次启动才核原工作稿和冻结策略。
     * @param context 原成员和空间
     * @param commandId 用户审阅的确认定位
     * @param expectedScopeHash 原收费作用域
     * @return 唯一原任务与预算
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ContentImageEditPreparationDTO start(WorkspaceRequestContext context, Long commandId, String expectedScopeHash) {
        permission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        available(context);
        jobs.lockJobCreation("confirmed-command", context.getWorkspaceId() + ":" + commandId);
        var command = command(context, commandId);
        var frozen = original(context, command);
        var prepared = verified(context, command, frozen);
        if (!Objects.equals(prepared.scopeHash(), expectedScopeHash)) throw new BusinessException(Code.QUOTA_POLICY_INVALID);
        if (prepared.job() != null) return prepared;
        var baseline = revisions.lockImageEditBase(context, ContentImageEditInputService.selection(frozen.input()));
        patches.validateTarget(baseline.base().document(), frozen.input().target());
        int timeout = JOB_TIMEOUT_SECONDS;
        if (frozen.input().usesWorkspaceModel()) {
            workspaceModels.verify(context, frozen.input().workspaceImageInput());
        } else {
            var quote = quotes.quote(context, frozen.input().imageInput());
            if (!Objects.equals(quote.inputHash(), frozen.input().imageInputHash())
                    || quote.maximumQuotaUnits().compareTo(frozen.input().maximumQuotaUnits()) != 0) {
                throw new BusinessException(Code.MODEL_POLICY_CONFLICT);
            }
            timeout = Math.addExact(timeout, quotes.executablePolicy(context, frozen.input().imageInput()).spec().timeoutSeconds());
        }
        commands.approveCreation(context, commandId, expectedScopeHash);
        if (!frozen.input().usesWorkspaceModel()) commands.attachCreationBudget(context, commandId, quota.reserve(context, commandId));
        jobs.createConfirmedJobRef(context, new ConfirmedJobIntentDTO(commandId,
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue(), timeout, MAX_JOB_ATTEMPTS, "等待生成单图编辑候选"));
        return verified(context, command(context, commandId), frozen);
    }

    /** 只读原确认、任务及候选，不按当前策略重报价或读取对象字节。 */
    @Transactional(readOnly = true)
    public ContentImageEditPreparationDTO detail(WorkspaceRequestContext context, Long commandId) {
        available(context);
        var command = command(context, commandId);
        return verified(context, command, original(context, command));
    }

    /** 原键只读核对；null表示没有观察到持久事实，不自动新建意图。 */
    @Transactional(readOnly = true)
    public ContentImageEditPreparationDTO recover(WorkspaceRequestContext context, String requestId) {
        available(context);
        var frozen = inputs.findByRequest(context, requestId);
        return frozen == null ? null : verified(context, command(context, frozen.commandId()), frozen);
    }

    /** 用户审阅后精确采用原候选，原工作区双CAS由Revision Owner执行。 */
    public ContentRevisionWorkspaceDTO adopt(WorkspaceRequestContext context, Long candidateId,
            String expectedDocumentHash, Long expectedItemVersion) {
        available(context);
        permission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        var row = candidates.find(context.getWorkspaceId(), candidateId, false);
        if (row == null || !Objects.equals(row.getCreateUserId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        }
        var frozen = inputs.read(context, row.getEditInputId());
        verified(context, command(context, frozen.commandId()), frozen);
        return revisions.adoptImageEditCandidate(context, candidateId, expectedDocumentHash, expectedItemVersion, frozen);
    }

    /** 排队取消可收尾预算；已出站的实际用量及未知占用仍保留。 */
    @Transactional(rollbackFor = Exception.class)
    public JobRefDTO cancelJob(WorkspaceRequestContext context, Long jobId) {
        permission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        requireJob(context.getWorkspaceId(), jobId);
        var job = jobs.cancelConfirmedJob(context, jobId);
        if (TERMINAL_STATUSES.contains(job.status())) finishBudget(job);
        return job;
    }

    /**
     * 专用过期恢复先判断原成功回执；本地恢复不会调模型或重新预占。
     * @param workspaceId 持久化原空间
     * @param jobId 原编辑任务
     * @return 是否取得恢复或收尾动作
     */
    @Transactional(propagation = Propagation.NEVER)
    public boolean recoverJob(Long workspaceId, Long jobId) {
        var job = requireJob(workspaceId, jobId);
        var context = contexts.resolveExecution(workspaceId, job.userId(), "job", job.traceId(), WorkspacePermissionEnum.CONTENT_READ);
        var command = command(context, job.commandId());
        var frozen = original(context, command);
        verified(context, command, frozen);
        boolean localResult = frozen.input().usesWorkspaceModel()
                ? recordedWorkspaceImage(context, job, frozen) != null
                : recoverable(recorded(context, command, job), frozen);
        if (!Boolean.TRUE.equals(job.cancelRequested()) && localResult) {
            var lease = jobs.claimImageEditLocalRecovery(workspaceId, jobId, job.commandId());
            if (lease == null) return false;
            run(lease, false);
            return true;
        }
        return Boolean.TRUE.equals(transaction().execute(status -> {
            boolean changed = jobs.recoverConfirmedJob(workspaceId, jobId);
            var current = requireJob(workspaceId, jobId);
            if (TERMINAL_STATUSES.contains(current.status())) finishBudget(current);
            return changed;
        }));
    }

    /** Worker只消费真实租约，网络调用不占内容或账本事务锁。 */
    @Transactional(propagation = Propagation.NEVER)
    public void execute(JobExecutionLeaseDTO lease) {
        run(lease, true);
    }

    private void run(JobExecutionLeaseDTO lease, boolean allowInvoke) {
        if (lease == null || !BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(lease.jobType())) {
            throw new BusinessException(Code.JOB_LEASE_LOST);
        }
        WorkspaceRequestContext context = null;
        Execution original = null;
        try {
            context = contexts.resolveExecution(lease.workspaceId(), lease.operatorUserId(), "job", lease.traceId(), WorkspacePermissionEnum.CONTENT_WRITE);
            var executionContext = context;
            original = transaction().execute(status -> {
                jobs.requireExecutionLease(lease, false);
                var command = command(executionContext, lease.commandId());
                var frozen = original(executionContext, command);
                var prepared = verified(executionContext, command, frozen);
                if (!CommandService.STATUS_APPROVED.equals(command.status()) || command.confirmedTime() == null
                        || (frozen.input().usesWorkspaceModel() ? command.quotaReservationId() != null : command.quotaReservationId() == null)
                        || prepared.job() == null
                        || !Objects.equals(prepared.job().jobId(), lease.jobId()) || lease.accountId() != null) {
                    throw new BusinessException(Code.COMMAND_STATUS_INVALID);
                }
                return new Execution(command, frozen, prepared.policy());
            });
            if (original == null) throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
            ImmutableImageRefDTO asset;
            if (original.frozen().input().usesWorkspaceModel()) {
                asset = workspaceModels.invoke(context, lease, original.frozen().input().workspaceImageInput(), allowInvoke);
            } else {
                var record = quota.imageStep(lease, original.command().quotaReservationId(), ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY);
                if (allowInvoke && (record == null || record.step().status() == QuotaStepStatusEnum.PREPARED)) {
                    var result = models.invoke(lease, original.command().quotaReservationId(), original.policy().scopeHash(),
                            ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY, original.frozen().input().imageInput(), original.frozen().input().imageInputHash());
                    if (result.failure() != null) throw new BusinessException(result.failure());
                    record = quota.imageStep(lease, original.command().quotaReservationId(), ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY);
                }
                if (record != null && record.step().status() == QuotaStepStatusEnum.UNKNOWN && recoverable(record, original.frozen())) {
                    models.settleRecorded(lease, original.command().quotaReservationId(), ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY,
                            original.frozen().input().imageInputHash());
                    record = quota.imageStep(lease, original.command().quotaReservationId(), ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY);
                }
                if (record == null || record.step().status() != QuotaStepStatusEnum.SETTLED || !recoverable(record, original.frozen())) {
                    throw new BusinessException(Code.MODEL_METERING_INVALID);
                }
                asset = asset(context, record, original.frozen());
            }
            var execution = original;
            transaction().executeWithoutResult(status -> {
                jobs.requireExecutionLease(lease, false);
                if (!execution.frozen().input().usesWorkspaceModel()) quota.lockGenerationFinish(lease);
                var candidate = revisions.appendImageEditCandidate(executionContext, lease, execution.frozen(), asset);
                jobs.storeImageEditArtifact(lease, candidate.candidateId(), candidate.generatedAssetId(), candidate.documentHash());
                var output = JsonPayloads.objectNode().put("editInputId", execution.frozen().inputId().toString())
                        .put("candidateId", candidate.candidateId().toString()).put("assetId", asset.assetId().toString());
                commands.completeConfirmedAction(executionContext, lease.commandId(), output);
                jobs.finishLeasedJob(lease, JobCompletionStatusEnum.COMPLETED, output, "单图编辑候选待审阅");
                if (!execution.frozen().input().usesWorkspaceModel()) quota.finishGenerationBudget(lease.workspaceId(), lease.jobId());
            });
        } catch (Exception exception) {
            boolean localRecovery = false;
            try {
                var job = jobs.findJobRef(lease.jobId());
                if (original != null && context != null && job != null && !Boolean.TRUE.equals(job.cancelRequested())) {
                    localRecovery = original.frozen().input().usesWorkspaceModel()
                            ? recordedWorkspaceImage(context, job, original.frozen()) != null
                            : recoverable(recorded(context, original.command(), job), original.frozen());
                }
            } catch (Exception unreadable) {
                // 无法读回原出站事实时不猜免费或重发，保留租约供原Owner核对。
                localRecovery = true;
            }
            if (localRecovery) {
                log.warn("单图候选尚未收敛，jobId={}，保留原图片账本等待本地恢复", lease.jobId());
                return;
            }
            Code reason = exception instanceof BusinessException business ? Code.getCodeByCodeInt(business.getCodeInt()) : Code.IMAGE_MODEL_REQUEST_FAILED;
            Code failure = reason == null ? Code.IMAGE_MODEL_REQUEST_FAILED : reason;
            try {
                var failedCommand = commands.requireCommandRef(lease.workspaceId(), lease.commandId());
                boolean workspaceModel = commands.workspaceCreationPolicy(failedCommand) != null;
                transaction().executeWithoutResult(status -> {
                    if (!workspaceModel) quota.lockGenerationFinish(lease);
                    jobs.failLeasedAction(lease, failure);
                    if (!workspaceModel) quota.finishGenerationBudget(lease.workspaceId(), lease.jobId());
                });
            } catch (Exception unfinished) {
                log.warn("单图编辑任务未收尾，jobId={}，等待原租约核对", lease.jobId());
            }
        }
    }

    private ContentImageEditPreparationDTO verified(WorkspaceRequestContext context, CommandRefDTO command,
            ContentImageEditInputSnapshotDTO frozen) {
        var reference = ContentImageEditReferenceDTO.from(frozen);
        var workspacePolicy = commands.workspaceCreationPolicy(command);
        var policy = workspacePolicy == null ? parse(command.policySnapshotJson(), CreationBudgetPolicyDTO.class) : null;
        if (!Objects.equals(frozen.commandId(), command.commandId()) || !Objects.equals(frozen.requestId(), command.idempotencyKey())
                || !Objects.equals(reference, parse(command.requestJson(), ContentImageEditReferenceDTO.class))
                || frozen.input().usesWorkspaceModel() != (workspacePolicy != null)
                || !Objects.equals(workspacePolicy == null ? policy.scopeHash() : workspacePolicy.scopeHash(),
                    DigestUtil.sha256Hex(JsonPayloads.toJsonString(reference)))
                || (workspacePolicy == null
                    ? policy.maximumUnits() == null || policy.maximumUnits().compareTo(frozen.input().maximumQuotaUnits()) != 0
                    : command.quotaReservationId() != null || frozen.input().maximumQuotaUnits() != null)) {
            throw new BusinessException(Code.CONTENT_REVISION_REQUEST_CONFLICT);
        }
        var job = jobs.findConfirmedJobRef(context, command.commandId());
        if (job != null && (!BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(job.type()) || job.accountId() != null
                || !Objects.equals(job.workspaceId(), context.getWorkspaceId()) || !Objects.equals(job.userId(), context.getOperatorUserId()))) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        var budget = command.quotaReservationId() == null || command.quotaReservationId() <= 0
                ? null : quota.detail(context, command.quotaReservationId());
        var row = job != null && JobCompletionStatusEnum.COMPLETED.getValue().equals(job.status())
                && CommandService.STATUS_SUCCEEDED.equals(command.status()) ? candidates.findInput(context.getWorkspaceId(), frozen.inputId()) : null;
        if (job != null && JobCompletionStatusEnum.COMPLETED.getValue().equals(job.status()) && row == null) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
        var candidate = row == null ? null : revisions.imageEditCandidate(context, row.getId(), frozen);
        Long generatedAssetId = null;
        if (workspacePolicy != null) {
            if (candidate != null) generatedAssetId = candidate.generatedAssetId();
            else if (job != null) {
                var image = recordedWorkspaceImage(context, job, frozen);
                if (image != null) generatedAssetId = image.assetId();
            }
        } else {
            var record = job == null || command.quotaReservationId() == null || command.quotaReservationId() <= 0
                    ? null : recorded(context, command, job);
            if (recoverable(record, frozen)) generatedAssetId = asset(context, record, frozen).assetId();
        }
        return new ContentImageEditPreparationDTO(command, frozen, policy, job, budget, candidate, generatedAssetId, workspacePolicy);
    }

    private ImmutableImageRefDTO recordedWorkspaceImage(WorkspaceRequestContext context, JobRefDTO job,
            ContentImageEditInputSnapshotDTO frozen) {
        try {
            return workspaceModels.recorded(context, job, frozen.input().workspaceImageInput());
        } catch (BusinessException invalid) {
            // 确定无效的归档不能成为候选，也不能让任务永远等待本地恢复。
            if (invalid.getCodeInt() == Code.MATERIAL_IMAGE_DATA_INVALID.getCode()
                    || invalid.getCodeInt() == Code.JOB_ARTIFACT_INVALID.getCode()) return null;
            throw invalid;
        }
    }

    private ContentImageEditInputSnapshotDTO original(WorkspaceRequestContext context, CommandRefDTO command) {
        var frozen = inputs.findByRequest(context, command.idempotencyKey());
        if (frozen == null) throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        return frozen;
    }

    private CommandRefDTO command(WorkspaceRequestContext context, Long commandId) {
        permission(context, WorkspacePermissionEnum.CONTENT_READ);
        if (commandId == null || commandId <= 0) throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        var command = commands.requireCommandRef(context.getWorkspaceId(), commandId);
        if (!BudgetedGenerationTypeEnum.IMAGE_EDIT.getCommandType().equals(command.commandType())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !Boolean.TRUE.equals(command.requiresConfirmation()) || command.activePlatformAccountId() != null) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return command;
    }

    private JobRefDTO requireJob(Long workspaceId, Long jobId) {
        var job = jobs.findJobRef(jobId);
        if (job == null || !Objects.equals(job.workspaceId(), workspaceId)
                || !BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue().equals(job.type())) throw new BusinessException(Code.TASK_NOT_FOUND);
        return job;
    }

    private QuotaImageStepRecordDTO recorded(WorkspaceRequestContext context, CommandRefDTO command, JobRefDTO job) {
        if (command.quotaReservationId() == null) return null;
        var steps = quota.imageSteps(context, command.quotaReservationId(), job.jobId(), List.of(ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY));
        if (steps.size() != 1) throw new BusinessException(Code.QUOTA_DATA_INVALID);
        return steps.get(0);
    }

    private boolean recoverable(QuotaImageStepRecordDTO record, ContentImageEditInputSnapshotDTO frozen) {
        if (record == null || record.receipt() == null || record.receipt().assetId() == null
                || record.step().status() != QuotaStepStatusEnum.SETTLED && record.step().status() != QuotaStepStatusEnum.UNKNOWN) return false;
        var receipt = record.receipt();
        var step = frozen.input().imageInput();
        var evidence = receipt.evidence();
        return Objects.equals(record.inputHash(), frozen.input().imageInputHash())
                && Objects.equals(receipt.inputHash(), frozen.input().imageInputHash())
                && Objects.equals(receipt.policyId(), step.policyId()) && Objects.equals(receipt.configurationHash(), step.configurationHash())
                && evidence != null && evidence.callStatus() == ModelCallObservationStatusEnum.RETURNED
                && evidence.completeResponseObserved() && evidence.imageBytes() != null && evidence.imageBytes() > 0
                && receipt.assetChecksum() != null && Objects.equals(receipt.assetChecksum(), evidence.imageHash());
    }

    private ImmutableImageRefDTO asset(WorkspaceRequestContext context, QuotaImageStepRecordDTO record,
            ContentImageEditInputSnapshotDTO frozen) {
        var asset = images.reference(context, record.receipt().assetId());
        if (!Objects.equals(asset.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(asset.checksum(), record.receipt().assetChecksum())
                || asset.sizeBytes() != record.receipt().evidence().imageBytes()
                || !Objects.equals(asset.width() + "x" + asset.height(), frozen.input().imageInput().size())
                || !"image/png".equals(asset.contentType())) throw new BusinessException(Code.MATERIAL_IMAGE_DATA_INVALID);
        return asset;
    }

    private <T> T parse(String json, Class<T> type) {
        try {
            if (json == null || json.length() > MAX_REFERENCE_CHARS) throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
            return objectMapper.readerFor(type).with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(json);
        } catch (Exception exception) {
            throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        }
    }

    private void finishBudget(JobRefDTO job) {
        var command = commands.requireCommandRef(job.workspaceId(), job.commandId());
        if (commands.workspaceCreationPolicy(command) == null) quota.finishGenerationBudget(job.workspaceId(), job.jobId());
    }

    private TransactionTemplate transaction() {
        var template = new TransactionTemplate(transactionManager);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return template;
    }

    private void available(WorkspaceRequestContext context) {
        if (!inputs.available(context)) throw new BusinessException(Code.CONTENT_EDIT_UNAVAILABLE);
    }

    private void permission(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null) throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
    }

    private record Execution(CommandRefDTO command, ContentImageEditInputSnapshotDTO frozen, CreationBudgetPolicyDTO policy) {
    }
}
