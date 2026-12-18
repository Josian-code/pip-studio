package com.pip.studio.module.content.service;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentCommandTypeEnum;
import com.pip.studio.common.enums.JobCompletionStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.content.model.dto.CreativeBriefVersionDTO;
import com.pip.studio.module.content.model.dto.ContentProductionExecutionContextDTO;
import com.pip.studio.module.content.service.production.ContentProductionRegistry;
import com.pip.studio.module.content.service.production.ImageProductionRetryService;
import com.pip.studio.module.content.model.dto.CreativeGenerationRequestDTO;
import com.pip.studio.module.content.model.dto.CreativeGenerationOutcomeDTO;
import com.pip.studio.module.content.model.dto.CreativeGenerationSnapshotDTO;
import com.pip.studio.module.content.model.form.CreativeGenerationPrepareForm;
import com.pip.studio.module.content.model.form.CreativeGenerationStartForm;
import com.pip.studio.module.content.model.form.CreativeImageRetryPrepareForm;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedCreationIntentDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedJobIntentDTO;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.dto.WorkspaceCreationPolicyDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Arrays;
import java.util.Objects;
import java.util.Set;

/** 平台中立生成 Owner；普通准备/启动与异步调用分开，不依赖旧 article 或激活账号。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CreativeGenerationService {
    /** 图文任务超时及图片多步执行额外收尾时间，单位秒。 */
    public static final int JOB_TIMEOUT_SECONDS = 900;
    /** 原确认/结果定位载荷的字符上限。 */
    private static final int MAX_REQUEST_CHARS = 8192;
    /** 原任务终态范围，取消/租约恢复只收尾原预算。 */
    private static final Set<String> TERMINAL_JOB_STATUSES = Set.of("completed", "failed", "canceled");
    private final CreativeBriefVersionService versionService;
    private final CreativeGenerationInputService inputService;
    private final ContentProductionRegistry productionRegistry;
    private final ImageProductionRetryService imageRetryService;
    private final ContentGenerationCandidateService candidateService;
    private final ContentRevisionService revisionService;
    private final ContentDocumentService documentService;
    private final CommandService commandService;
    private final JobService jobService;
    private final CreationQuotaService quotaService;
    private final WorkspaceService workspaceService;
    private final WorkspaceContextService contextService;
    private final PlatformTransactionManager transactionManager;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    /**
     * 创建必须人工确认的生成意图；同请求先查原账本，不以更晚工作稿替换原条件。
     *
     * @param context 当前明确空间与原始操作者
     * @param form 原输入版本、编辑基线和永久请求键，价格由服务端读取
     * @return 原或新确认及最高额度；不预占、不创建 Job、不调用模型
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CreativeGenerationSnapshotDTO prepare(WorkspaceRequestContext context, CreativeGenerationPrepareForm form) {
        requireForm(context, form, form == null ? null : form.workspaceId());
        var request = CreativeGenerationRequestDTO.from(form);
        var existing = commandService.lockCreationRequest(context, form.requestId());
        if (existing != null) {
            if (!Objects.equals(request(existing), request)) {
                throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
            }
            return snapshot(context, existing);
        }
        var version = requireInput(context, request);
        inputService.verifyFrozenControls(context, version.preparation().input());
        productionRegistry.resolveFrozen(version.preparation().input()).verifyExecutionBase(context, version, request, null);
        revisionService.requireGenerationBase(context, request, version.preparation().input());
        String json = documentService.encode(request);
        if (version.preparation().input().usesWorkspaceModel()) {
            var command = commandService.createConfirmedWorkspaceCreationRef(context,
                    version.preparation().input().input().accountId(), form.requestId(), json,
                    new WorkspaceCreationPolicyDTO(1, CreationModelSourceEnum.WORKSPACE, documentService.hash(json)));
            return snapshot(context, command);
        }
        var policy = quotaService.quotePolicy(context, version.preparation().input().maximumQuotaUnits(), documentService.hash(json));
        var command = commandService.createConfirmedCreationRef(context,
                new ConfirmedCreationIntentDTO(version.preparation().input().input().accountId(), form.requestId(), json, policy));
        return snapshot(context, command);
    }

    /**
     * 只为明确未发送的下一张图片创建新确认；旧步骤结果未知时绝不换键重发。
     * @param context 当前原操作者与明确 Workspace
     * @param form 父任务、冻结单图位置和当前工作稿双 CAS
     * @return 新意图及单张最高额度，不预占或调用模型；父任务同位置只能有一个后继
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CreativeGenerationSnapshotDTO prepareImageRetry(WorkspaceRequestContext context, CreativeImageRetryPrepareForm form) {
        requireForm(context, form, form == null ? null : form.workspaceId());
        var parent = requireCommand(context, form.parentCommandId());
        if (!Objects.equals(policy(parent).scopeHash(), form.expectedParentScopeHash())) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
        var request = CreativeGenerationRequestDTO.retry(request(parent), form);
        var existing = commandService.lockCreationRequest(context, form.requestId());
        if (existing != null) {
            if (!Objects.equals(request(existing), request)) throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
            return snapshot(context, existing);
        }
        jobService.lockJobCreation("image-retry-parent", context.getWorkspaceId() + ":" + parent.commandId());
        imageRetryService.requireAvailableClaim(context, parent.commandId(), form.stepKey());
        var version = requireInput(context, request);
        inputService.verifyFrozenControls(context, version.preparation().input());
        productionRegistry.resolveFrozen(version.preparation().input()).verifyExecutionBase(context, version, request, null);
        revisionService.requireGenerationBase(context, request, version.preparation().input());
        String json = documentService.encode(request);
        var frozen = imageRetryService.retryStep(request, version.preparation().input());
        var policy = quotaService.quotePolicy(context, frozen.quote().maximumQuotaUnits(), documentService.hash(json));
        var command = commandService.createConfirmedCreationRef(context,
                new ConfirmedCreationIntentDTO(version.preparation().input().input().accountId(), form.requestId(), json, policy));
        imageRetryService.registerClaim(context, request, command.commandId());
        return snapshot(context, command);
    }

    /**
     * 用户接受原生成条件后原子确认、预占和创建唯一任务；请求线程不调用模型。
     *
     * @param context 原始操作者，复查内容读写权限
     * @param form 原 Command 与用户查看的条件摘要
     * @return 当前生成事实；重复 start 返回原 Job，不充值、不重开终态
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public CreativeGenerationSnapshotDTO start(WorkspaceRequestContext context, CreativeGenerationStartForm form) {
        requireForm(context, form, form == null ? null : form.workspaceId());
        jobService.lockJobCreation("confirmed-command", context.getWorkspaceId() + ":" + form.commandId());
        var command = requireCommand(context, form.commandId());
        if (!Objects.equals(scopeHash(command), form.expectedScopeHash())) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
        if (jobService.findConfirmedJobRef(context, command.commandId()) != null) {
            return snapshot(context, command);
        }
        var request = request(command);
        var version = requireInput(context, request);
        verifyPolicy(command, version);
        inputService.verifyFrozenControls(context, version.preparation().input());
        productionRegistry.resolveFrozen(version.preparation().input()).verifyExecutionBase(context, version, request, command.commandId());
        commandService.approveCreation(context, command.commandId(), scopeHash(command));
        // 启动与收尾都先锁预算钱包再锁作品，避免同一作品/钱包并发形成反向等待。
        if (!version.preparation().input().usesWorkspaceModel()) {
            var budget = quotaService.reserve(context, command.commandId());
            commandService.attachCreationBudget(context, command.commandId(), budget);
        }
        revisionService.requireGenerationBase(context, request, version.preparation().input());
        var spec = productionRegistry.resolveFrozen(version.preparation().input()).jobSpec(version.preparation().input(), request);
        jobService.createConfirmedJobRef(context, new ConfirmedJobIntentDTO(command.commandId(),
                spec.jobType(), spec.timeoutSeconds(), spec.maxAttempts(), spec.displayName()));
        return snapshot(context, requireCommand(context, command.commandId()));
    }

    /**
     * 只读恢复生成条件与任务，不从当前 Brief、账号偏好或模型默认重建。
     *
     * @param context 当前原始操作者
     * @param commandId 原生成确认
     * @return 当前 Job 与独立预算，可能有成功候选但用量仍待核对
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CreativeGenerationSnapshotDTO detail(WorkspaceRequestContext context, Long commandId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        return snapshot(context, requireCommand(context, commandId));
    }

    /**
     * 取消明确生成 Job；排队任务立即与预算一起收尾，运行任务等已开始调用返回或租约恢复。
     *
     * @param context 当前原操作者
     * @param jobId 真实生成任务 ID
     * @return 当前任务，不撤销已发生费用或重复发送模型
     */
    @Transactional(rollbackFor = Exception.class)
    public JobRefDTO cancelJob(WorkspaceRequestContext context, Long jobId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        var ref = jobService.findJobRef(jobId);
        if (ref == null || !productionRegistry.jobTypes().contains(ref.type()) || !Objects.equals(ref.workspaceId(), context.getWorkspaceId())) {
            throw new BusinessException(Code.TASK_NOT_FOUND);
        }
        var job = jobService.cancelConfirmedJob(context, jobId);
        if (TERMINAL_JOB_STATUSES.contains(job.status())) {
            finishBudget(context.getWorkspaceId(), jobId);
        }
        return job;
    }

    /**
     * 后台扫描恢复过期生成任务，终态预算收尾与 Job 变更同事务提交。
     *
     * @param workspaceId 数据库扫描定位的空间
     * @param jobId 数据库扫描定位的任务
     * @return 是否发生恢复；不读取秘密或重新调用模型
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean recover(Long workspaceId, Long jobId) {
        var ref = jobService.findJobRef(jobId);
        if (ref == null || !productionRegistry.jobTypes().contains(ref.type()) || !Objects.equals(ref.workspaceId(), workspaceId)) {
            return false;
        }
        boolean changed = jobService.recoverConfirmedJob(workspaceId, jobId);
        var current = jobService.findJobRef(jobId);
        if (changed && TERMINAL_JOB_STATUSES.contains(current.status())) {
            finishBudget(workspaceId, jobId);
        }
        return changed;
    }

    /**
     * 真实 Worker 读取冻结输入、调用托管文本并保存独立候选；模型调用不在数据库事务中。
     *
     * @param lease 数据库领取的真实执行身份，HTTP 请求不能构造或提交
     */
    @Transactional(propagation = Propagation.NEVER)
    public void execute(JobExecutionLeaseDTO lease) {
        if (lease == null || !productionRegistry.jobTypes().contains(lease.jobType()) || lease.commandId() == null) {
            throw new BusinessException(Code.JOB_LEASE_LOST);
        }
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        try {
            var context = contextService.resolveExecution(lease.workspaceId(), lease.operatorUserId(), "job",
                    lease.traceId(), WorkspacePermissionEnum.CONTENT_WRITE);
            var original = transaction.execute(status -> {
                jobService.requireExecutionLease(lease, false);
                var command = requireCommand(context, lease.commandId());
                var version = requireInput(context, request(command));
                verifyPolicy(command, version);
                if (!CommandService.STATUS_APPROVED.equals(command.status()) || command.confirmedTime() == null
                        || !version.preparation().input().usesWorkspaceModel()
                            && (command.quotaReservationId() == null || command.quotaReservationId() <= 0)
                        || !Objects.equals(command.activePlatformAccountId(), lease.accountId())) {
                    throw new BusinessException(Code.COMMAND_STATUS_INVALID);
                }
                inputService.verifyFrozenControls(context, version.preparation().input());
                productionRegistry.resolveFrozen(version.preparation().input())
                        .verifyExecutionBase(context, version, request(command), command.commandId());
                return new ExecutionInput(command, version);
            });
            if (original == null) {
                throw new BusinessException(Code.CREATIVE_GENERATION_INTERRUPTED);
            }
            var input = original.version().preparation().input();
            var request = request(original.command());
            var strategy = productionRegistry.resolveFrozen(input);
            if (!Objects.equals(strategy.jobSpec(input, request).jobType(), lease.jobType())) {
                throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
            }
            var budgetPolicy = input.usesWorkspaceModel() ? null : policy(original.command());
            var result = strategy.execute(new ContentProductionExecutionContextDTO(context, lease, original.command(),
                    request, original.version(), budgetPolicy));
            transaction.executeWithoutResult(status -> {
                jobService.requireExecutionLease(lease, false);
                if (!input.usesWorkspaceModel()) quotaService.lockGenerationFinish(lease);
                requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
                var current = requireInput(context, request);
                strategy.verifyExecutionBase(context, current, request, original.command().commandId());
                candidateService.persist(context, lease, current, request, budgetPolicy, result);
            });
        } catch (Exception exception) {
            Code reason = safeFailure(exception);
            try {
                transaction.executeWithoutResult(status -> {
                    if (commandService.workspaceCreationPolicy(commandService.requireCommandRef(lease.workspaceId(), lease.commandId())) == null)
                        quotaService.lockGenerationFinish(lease);
                    jobService.failLeasedAction(lease, reason);
                    finishBudget(lease.workspaceId(), lease.jobId());
                });
            } catch (Exception ignored) {
                log.warn("生成任务未收敛，jobId={}，等待租约恢复，不自动重发已开始步骤", lease.jobId());
            }
        }
    }

    private CreativeGenerationSnapshotDTO snapshot(WorkspaceRequestContext context, CommandRefDTO command) {
        var request = request(command);
        var input = requireInput(context, request);
        verifyPolicy(command, input);
        var budget = command.quotaReservationId() == null || command.quotaReservationId() <= 0 ? null
                : quotaService.detail(context, command.quotaReservationId());
        var job = jobService.findConfirmedJobRef(context, command.commandId());
        CreativeGenerationOutcomeDTO outcome = null;
        if (job != null) {
            String expectedType = productionRegistry.resolveFrozen(input.preparation().input())
                    .jobSpec(input.preparation().input(), request).jobType();
            if (!expectedType.equals(job.type())
                    || !Objects.equals(job.accountId(), command.activePlatformAccountId())) {
                throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
            }
            if (JobCompletionStatusEnum.COMPLETED.getValue().equals(job.status())) {
                boolean workspaceModel = input.preparation().input().usesWorkspaceModel();
                outcome = parse(workspaceModel ? workspaceOutcome(job.outputJson()) : job.outputJson(),
                        CreativeGenerationOutcomeDTO.class);
                if (!Objects.equals(outcome.contentItemId(), request.contentItemId())) {
                    throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
                }
                if (workspaceModel != (outcome.meteringStatus() == null))
                    throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
            }
        }
        var imageSteps = productionRegistry.resolveFrozen(input.preparation().input())
                .imageSteps(context, command, input, request, job);
        var workspacePolicy = commandService.workspaceCreationPolicy(command);
        return new CreativeGenerationSnapshotDTO(command, request, input, workspacePolicy == null ? policy(command) : null,
                job, budget, outcome, imageSteps, workspacePolicy);
    }

    private CommandRefDTO requireCommand(WorkspaceRequestContext context, Long id) {
        var command = commandService.requireCommandRef(context.getWorkspaceId(), id);
        if (!ContentCommandTypeEnum.isOwnerAction(command.commandType())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId()) || !Boolean.TRUE.equals(command.requiresConfirmation())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return command;
    }

    private CreativeBriefVersionDTO requireInput(WorkspaceRequestContext context, CreativeGenerationRequestDTO request) {
        var version = versionService.detail(context, request.briefVersionId());
        var input = version.preparation().input();
        if (!Objects.equals(version.preparation().inputHash(), request.inputHash())) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
        productionRegistry.resolveFrozen(input).maximumUnits(input, request);
        return version;
    }

    private void verifyPolicy(CommandRefDTO command, CreativeBriefVersionDTO version) {
        var workspacePolicy = commandService.workspaceCreationPolicy(command);
        if (version.preparation().input().usesWorkspaceModel()) {
            if (workspacePolicy == null || command.quotaReservationId() != null
                    || version.preparation().input().maximumQuotaUnits() != null
                    || !Objects.equals(workspacePolicy.scopeHash(), documentService.hash(command.requestJson()))
                    || !Objects.equals(command.activePlatformAccountId(), version.preparation().input().input().accountId()))
                throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
            return;
        }
        if (workspacePolicy != null) throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        var policy = policy(command);
        if (!Objects.equals(policy.scopeHash(), documentService.hash(command.requestJson()))
                || policy.maximumUnits().compareTo(productionRegistry.resolveFrozen(version.preparation().input())
                    .maximumUnits(version.preparation().input(), request(command))) != 0
                || !Objects.equals(command.activePlatformAccountId(), version.preparation().input().input().accountId())) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
    }

    private CreativeGenerationRequestDTO request(CommandRefDTO command) {
        if (command.requestJson() == null || command.requestJson().length() > MAX_REQUEST_CHARS) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
        return documentService.readGenerationRequest(command.requestJson());
    }

    private CreationBudgetPolicyDTO policy(CommandRefDTO command) {
        return parse(command.policySnapshotJson(), CreationBudgetPolicyDTO.class);
    }

    private String scopeHash(CommandRefDTO command) {
        var workspace = commandService.workspaceCreationPolicy(command);
        return workspace == null ? policy(command).scopeHash() : workspace.scopeHash();
    }

    private void finishBudget(Long workspaceId, Long jobId) {
        var job = jobService.findJobRef(jobId);
        var command = commandService.requireCommandRef(workspaceId, job.commandId());
        if (commandService.workspaceCreationPolicy(command) == null) quotaService.finishGenerationBudget(workspaceId, jobId);
    }

    /** Job 终态保留模型调用记录。只分离这份证据，候选索引仍按原有大小和字段严格校验。 */
    private String workspaceOutcome(String json) {
        if (json == null || json.length() > MAX_REQUEST_CHARS) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
        try {
            ObjectNode output = objectMapper.readerFor(ObjectNode.class)
                    .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(json);
            if (output == null || output.has("workspaceCalls") && !output.get("workspaceCalls").isObject()) {
                throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
            }
            output.remove("workspaceCalls");
            return objectMapper.writeValueAsString(output);
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
    }

    private <T> T parse(String json, Class<T> type) {
        if (json == null || json.length() > MAX_REQUEST_CHARS) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
        try {
            T value = objectMapper.readerFor(type).with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                    .with(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT).readValue(json);
            if (value == null || !validator.validate(value).isEmpty()) {
                throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
            }
            return value;
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
    }

    private void requireForm(WorkspaceRequestContext context, Object form, Long workspaceId) {
        requirePermission(context, WorkspacePermissionEnum.CONTENT_READ);
        requirePermission(context, WorkspacePermissionEnum.CONTENT_WRITE);
        if (form == null || !validator.validate(form).isEmpty() || !Objects.equals(context.getWorkspaceId(), workspaceId)) {
            throw new BusinessException(Code.CREATIVE_GENERATION_INVALID);
        }
    }

    private void requirePermission(WorkspaceRequestContext context, WorkspacePermissionEnum permission) {
        if (context == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), permission);
    }

    private Code safeFailure(Exception exception) {
        if (exception instanceof BusinessException business) {
            return Arrays.stream(Code.values()).filter(code -> Objects.equals(code.getCode(), business.getCodeInt()))
                    .findFirst().orElse(Code.CREATIVE_GENERATION_INTERRUPTED);
        }
        return Code.CREATIVE_GENERATION_INTERRUPTED;
    }

    private record ExecutionInput(CommandRefDTO command, CreativeBriefVersionDTO version) {
    }
}
