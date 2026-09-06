package com.pip.studio.module.execution.service;

import com.pip.studio.module.execution.model.dto.CommandDetail;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.billing.model.dto.QuotaReservationRefDTO;
import com.pip.studio.module.execution.model.form.CommandConfirmForm;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.model.vo.CommandConfirmationVO;
import com.pip.studio.module.execution.model.vo.CommandDetailVO;
import com.pip.studio.module.execution.model.vo.CommandVO;
import com.pip.studio.module.execution.entity.TbCommandConfirmation;
import com.pip.studio.module.execution.mapper.TbCommandConfirmationMapper;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.execution.mapper.TbCommandRequestMapper;
import com.pip.studio.module.execution.model.vo.JobVO;
import com.pip.studio.module.operation.service.OperatingBriefService;
import com.pip.studio.module.operation.model.dto.OperatingBriefSnapshotRefDTO;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Command 统一入口用例服务。
 */
@Service
@RequiredArgsConstructor
public class CommandService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    public static final String STATUS_APPROVED = "approved";
    public static final String STATUS_AWAITING_CONFIRMATION = "awaitingConfirmation";
    public static final String STATUS_CANCELED = "canceled";
    private static final String LEGACY_STATUS_PENDING_CONFIRMATION = "pendingConfirmation";
    public static final String CONFIRMATION_PENDING = "pending";
    public static final String CONFIRMATION_CONFIRMED = "confirmed";
    public static final String CONFIRMATION_REJECTED = "rejected";

    private final TbCommandRequestMapper commandRequestMapper;
    private final TbCommandConfirmationMapper commandConfirmationMapper;
    private final TbJobMapper jobMapper;
    private final WorkspaceService workspaceApplicationService;
    private final AuditLogService auditLogApplicationService;
    private final OperatingBriefService operatingBriefApplicationService;
    private final BillingService billingApplicationService;

    /**
     * 创建 Command。存在相同幂等键时返回已有记录。
     *
     * @param context 工作空间上下文
     * @param request 创建请求
     * @return Command 请求记录
     */
    @Transactional(rollbackFor = Exception.class)
    public TbCommandRequest createCommand(WorkspaceRequestContext context, CommandCreateForm request) {
        requireWorkspaceMember(context);
        String idempotencyKey = blankDefault(request.getIdempotencyKey(), "");
        if (!idempotencyKey.isBlank()) {
            TbCommandRequest existing = findByIdempotencyKey(context.getWorkspaceId(), idempotencyKey);
            if (existing != null) {
                ensureQuotaReservation(context, existing);
                return existing;
            }
        }

        String commandType = request.getCommandType().trim();
        String commandSource = blankDefault(request.getCommandSource(), context.getRequestSource());
        String riskLevel = resolveRiskLevel(commandType, request.getRiskLevel());
        boolean requiresConfirmation = Boolean.TRUE.equals(request.getRequiresConfirmation())
                || requiresConfirmationByPolicy(commandType, riskLevel, commandSource);
        String status = requiresConfirmation ? STATUS_AWAITING_CONFIRMATION : STATUS_APPROVED;
        Long operatingBriefSnapshotId = resolveOperatingBriefSnapshotId(context, request);
        TbCommandRequest command = new TbCommandRequest();
        command.setWorkspaceId(context.getWorkspaceId());
        command.setOperatorUserId(context.getOperatorUserId());
        command.setActivePlatformAccountId(request.getActivePlatformAccountId() == null
                ? context.getActivePlatformAccountId()
                : request.getActivePlatformAccountId());
        command.setCommandType(commandType);
        command.setCommandSource(commandSource);
        command.setIdempotencyKey(idempotencyKey);
        command.setStatus(status);
        command.setRiskLevel(riskLevel);
        command.setRequiresConfirmation(requiresConfirmation);
        command.setRequestJson(normalizeJson(request.getRequestJson(), "requestJson"));
        command.setOperatingBriefSnapshotId(operatingBriefSnapshotId);
        command.setPolicySnapshotJson(normalizeJson(request.getPolicySnapshotJson(), "policySnapshotJson"));
        command.setQuotaReservationId(0L);
        command.setResultJson("{}");
        command.setErrorCode("");
        command.setErrorMessage("");
        command.setTraceId(blankDefault(context.getTraceId(), ""));
        command.setMetaJson(normalizeJson(request.getMetaJson(), "metaJson"));
        command.setCreateUserId(context.getOperatorUserId());
        command.setUpdateUserId(context.getOperatorUserId());
        commandRequestMapper.insert(command);

        ensureQuotaReservation(context, command);

        if (requiresConfirmation) {
            createPendingConfirmation(context, command);
        }
        recordAudit(context, command, null, status, "command.create");
        return command;
    }

    /**
     * 创建 Command 并返回 HTTP 展示对象。
     *
     * @param context 工作空间上下文
     * @param request 创建请求
     * @return Command 响应
     */
    @Transactional(rollbackFor = Exception.class)
    public CommandVO createCommandResponse(WorkspaceRequestContext context, CommandCreateForm request) {
        return toCommandVO(createCommand(context, request));
    }

    /**
     * 创建 Command 并返回 Command ID，供跨模块业务服务避免依赖 execution 实体。
     *
     * @param context 工作空间上下文
     * @param request 创建请求
     * @return Command ID
     */
    @Transactional(rollbackFor = Exception.class)
    public Long createCommandId(WorkspaceRequestContext context, CommandCreateForm request) {
        TbCommandRequest command = createCommand(context, request);
        return command == null ? null : command.getId();
    }

    /**
     * 创建 Command 并返回跨模块引用快照，供业务服务避免依赖 execution 实体。
     *
     * @param context 工作空间上下文
     * @param request 创建请求
     * @return Command 引用快照
     */
    @Transactional(rollbackFor = Exception.class)
    public CommandRefDTO createCommandRef(WorkspaceRequestContext context, CommandCreateForm request) {
        return ExecutionRefs.toCommandRef(createCommand(context, request));
    }

    private void ensureQuotaReservation(WorkspaceRequestContext context, TbCommandRequest command) {
        if (command.getQuotaReservationId() != null && command.getQuotaReservationId() > 0) {
            return;
        }
        QuotaReservationRefDTO quotaReservation = billingApplicationService.reserveForCommand(context, ExecutionRefs.toCommandRef(command));
        if (quotaReservation != null && quotaReservation.quotaReservationId() != null) {
            command.setQuotaReservationId(quotaReservation.quotaReservationId());
            commandRequestMapper.updateById(command);
        }
    }

    /**
     * 查询 Command 详情。
     *
     * @param workspaceId    工作空间 ID
     * @param commandId      Command ID
     * @param operatorUserId 操作者用户 ID
     * @return Command 详情
     */
    public CommandDetail getCommandDetail(Long workspaceId, Long commandId, Long operatorUserId) {
        requireWorkspaceMember(workspaceId, operatorUserId);
        TbCommandRequest command = requireCommand(workspaceId, commandId);
        List<TbCommandConfirmation> confirmations = commandConfirmationMapper.selectList(new LambdaQueryWrapper<TbCommandConfirmation>()
                .eq(TbCommandConfirmation::getWorkspaceId, workspaceId)
                .eq(TbCommandConfirmation::getCommandId, commandId)
                .orderByAsc(TbCommandConfirmation::getCreateTime)
                .orderByAsc(TbCommandConfirmation::getId));
        List<TbJob> jobs = jobMapper.selectList(new LambdaQueryWrapper<TbJob>()
                .eq(TbJob::getWorkspaceId, workspaceId)
                .eq(TbJob::getCommandId, commandId)
                .orderByDesc(TbJob::getCreateTime)
                .orderByDesc(TbJob::getId));
        return CommandDetail.builder()
                .command(toCommandVO(command))
                .confirmations(confirmations.stream().map(this::toCommandConfirmationVO).toList())
                .jobs(jobs.stream().map(this::toJobVO).toList())
                .build();
    }

    /**
     * 查询 Command 详情并返回 HTTP 展示对象。
     *
     * @param workspaceId    工作空间 ID
     * @param commandId      Command ID
     * @param operatorUserId 操作者用户 ID
     * @return Command 详情响应
     */
    public CommandDetailVO getCommandDetailResponse(Long workspaceId, Long commandId, Long operatorUserId) {
        return toCommandDetailVO(getCommandDetail(workspaceId, commandId, operatorUserId));
    }

    /**
     * 确认或拒绝 Command。
     *
     * @param context 工作空间上下文
     * @param request 确认请求
     * @return 更新后的 Command 详情
     */
    @Transactional(rollbackFor = Exception.class)
    public CommandDetail confirmCommand(WorkspaceRequestContext context, CommandConfirmForm request) {
        requireWorkspaceMember(context);
        TbCommandRequest command = requireCommand(context.getWorkspaceId(), request.getCommandId());
        if (!isAwaitingConfirmationStatus(command.getStatus())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        String decision = normalizeDecision(request.getDecision());
        String commandStatus = CONFIRMATION_CONFIRMED.equals(decision) ? STATUS_APPROVED : STATUS_CANCELED;
        LocalDateTime now = LocalDateTime.now();
        commandConfirmationMapper.update(null, new LambdaUpdateWrapper<TbCommandConfirmation>()
                .eq(TbCommandConfirmation::getWorkspaceId, context.getWorkspaceId())
                .eq(TbCommandConfirmation::getCommandId, command.getId())
                .eq(TbCommandConfirmation::getStatus, CONFIRMATION_PENDING)
                .set(TbCommandConfirmation::getStatus, decision)
                .set(TbCommandConfirmation::getDecisionJson, normalizeJson(request.getDecisionJson(), "decisionJson"))
                .set(TbCommandConfirmation::getConfirmUserId, context.getOperatorUserId())
                .set(TbCommandConfirmation::getConfirmTime, now)
                .set(TbCommandConfirmation::getUpdateUserId, context.getOperatorUserId())
                .set(TbCommandConfirmation::getUpdateTime, now));
        commandRequestMapper.update(null, new LambdaUpdateWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getId, command.getId())
                .eq(TbCommandRequest::getWorkspaceId, context.getWorkspaceId())
                .set(TbCommandRequest::getStatus, commandStatus)
                .set(TbCommandRequest::getConfirmedTime, CONFIRMATION_CONFIRMED.equals(decision) ? now : null)
                .set(TbCommandRequest::getUpdateUserId, context.getOperatorUserId())
                .set(TbCommandRequest::getUpdateTime, now));
        TbCommandRequest updated = requireCommand(context.getWorkspaceId(), command.getId());
        recordAudit(context, updated, command.getStatus(), updated.getStatus(), "command.confirm");
        return getCommandDetail(context.getWorkspaceId(), command.getId(), context.getOperatorUserId());
    }

    /**
     * 确认或拒绝 Command 并返回 HTTP 展示对象。
     *
     * @param context 工作空间上下文
     * @param request 确认请求
     * @return Command 详情响应
     */
    @Transactional(rollbackFor = Exception.class)
    public CommandDetailVO confirmCommandResponse(WorkspaceRequestContext context, CommandConfirmForm request) {
        return toCommandDetailVO(confirmCommand(context, request));
    }

    /**
     * 校验 Command 是否属于当前工作空间。
     *
     * @param workspaceId 工作空间 ID
     * @param commandId   Command ID
     * @return Command 请求记录
     */
    public TbCommandRequest requireCommand(Long workspaceId, Long commandId) {
        TbCommandRequest command = commandRequestMapper.selectOne(new LambdaQueryWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, workspaceId)
                .eq(TbCommandRequest::getId, commandId)
                .last("limit 1"));
        if (command == null) {
            throw new BusinessException(Code.COMMAND_NOT_FOUND);
        }
        return command;
    }

    /**
     * 校验 Command 属于指定工作空间并返回跨模块引用快照。
     *
     * @param workspaceId 工作空间 ID
     * @param commandId   Command ID
     * @return Command 引用快照
     */
    public CommandRefDTO requireCommandRef(Long workspaceId, Long commandId) {
        return ExecutionRefs.toCommandRef(requireCommand(workspaceId, commandId));
    }

    /**
     * 校验 Command 已经可以执行业务副作用。
     *
     * @param workspaceId 工作空间 ID
     * @param commandId   Command ID
     * @return Command 请求记录
     */
    public TbCommandRequest requireApprovedCommand(Long workspaceId, Long commandId) {
        TbCommandRequest command = requireCommand(workspaceId, commandId);
        if (!STATUS_APPROVED.equals(command.getStatus())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return command;
    }

    /**
     * 校验 Command 已经可以执行业务副作用并返回跨模块引用快照。
     *
     * @param workspaceId 工作空间 ID
     * @param commandId   Command ID
     * @return Command 引用快照
     */
    public CommandRefDTO requireApprovedCommandRef(Long workspaceId, Long commandId) {
        return ExecutionRefs.toCommandRef(requireApprovedCommand(workspaceId, commandId));
    }

    /**
     * 判断 Command 是否处于待确认状态。
     *
     * @param command Command 请求记录
     * @return 待确认时返回 true
     */
    public boolean isAwaitingConfirmation(TbCommandRequest command) {
        return command != null && isAwaitingConfirmationStatus(command.getStatus());
    }

    /**
     * 判断 Command 引用快照是否处于待确认状态。
     *
     * @param command Command 引用快照
     * @return 待确认时返回 true
     */
    public boolean isAwaitingConfirmation(CommandRefDTO command) {
        return command != null && isAwaitingConfirmationStatus(command.status());
    }

    private TbCommandRequest findByIdempotencyKey(Long workspaceId, String idempotencyKey) {
        return commandRequestMapper.selectOne(new LambdaQueryWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, workspaceId)
                .eq(TbCommandRequest::getIdempotencyKey, idempotencyKey)
                .last("limit 1"));
    }

    private CommandDetailVO toCommandDetailVO(CommandDetail detail) {
        return CommandDetailVO.builder()
                .command(detail.getCommand())
                .confirmations(detail.getConfirmations())
                .jobs(detail.getJobs())
                .build();
    }

    private CommandVO toCommandVO(TbCommandRequest command) {
        return CommandVO.builder()
                .commandId(command.getId())
                .workspaceId(command.getWorkspaceId())
                .operatorUserId(command.getOperatorUserId())
                .activePlatformAccountId(command.getActivePlatformAccountId())
                .commandType(command.getCommandType())
                .commandSource(command.getCommandSource())
                .idempotencyKey(command.getIdempotencyKey())
                .status(command.getStatus())
                .riskLevel(command.getRiskLevel())
                .requiresConfirmation(command.getRequiresConfirmation())
                .confirmedTime(command.getConfirmedTime())
                .requestJson(command.getRequestJson())
                .operatingBriefSnapshotId(command.getOperatingBriefSnapshotId())
                .policySnapshotJson(command.getPolicySnapshotJson())
                .quotaReservationId(command.getQuotaReservationId())
                .resultJson(command.getResultJson())
                .errorCode(command.getErrorCode())
                .errorMessage(command.getErrorMessage())
                .traceId(command.getTraceId())
                .createTime(command.getCreateTime())
                .updateTime(command.getUpdateTime())
                .build();
    }

    private CommandConfirmationVO toCommandConfirmationVO(TbCommandConfirmation confirmation) {
        return CommandConfirmationVO.builder()
                .confirmationId(confirmation.getId())
                .commandId(confirmation.getCommandId())
                .confirmationType(confirmation.getConfirmationType())
                .status(confirmation.getStatus())
                .promptJson(confirmation.getPromptJson())
                .decisionJson(confirmation.getDecisionJson())
                .confirmUserId(confirmation.getConfirmUserId())
                .confirmTime(confirmation.getConfirmTime())
                .build();
    }

    private JobVO toJobVO(TbJob job) {
        return JobVO.builder()
                .jobId(job.getId())
                .workspaceId(job.getWorkspaceId())
                .commandId(job.getCommandId())
                .parentJobId(job.getParentJobId())
                .jobKey(job.getJobKey())
                .traceId(job.getTraceId())
                .userId(job.getUserId())
                .accountId(job.getAccountId())
                .articleId(job.getArticleId())
                .jobType(job.getType())
                .status(job.getStatus())
                .inputJson(job.getInputJson())
                .outputJson(job.getOutputJson())
                .message(job.getMessage())
                .attempts(job.getAttempts())
                .maxAttempts(job.getMaxAttempts())
                .timeoutSeconds(job.getTimeoutSeconds())
                .createTime(job.getCreateTime())
                .updateTime(job.getUpdateTime())
                .build();
    }

    private void createPendingConfirmation(WorkspaceRequestContext context, TbCommandRequest command) {
        TbCommandConfirmation confirmation = new TbCommandConfirmation();
        confirmation.setWorkspaceId(context.getWorkspaceId());
        confirmation.setCommandId(command.getId());
        confirmation.setConfirmationType("manual");
        confirmation.setStatus(CONFIRMATION_PENDING);
        confirmation.setPromptJson("{}");
        confirmation.setDecisionJson("{}");
        confirmation.setConfirmUserId(0L);
        confirmation.setRecordStatus("active");
        confirmation.setMetaJson("{}");
        confirmation.setCreateUserId(context.getOperatorUserId());
        confirmation.setUpdateUserId(context.getOperatorUserId());
        commandConfirmationMapper.insert(confirmation);
    }

    private Long resolveOperatingBriefSnapshotId(WorkspaceRequestContext context, CommandCreateForm request) {
        if (request.getOperatingBriefSnapshotId() != null) {
            operatingBriefApplicationService.requireSnapshot(context.getWorkspaceId(), request.getOperatingBriefSnapshotId());
            return request.getOperatingBriefSnapshotId();
        }
        OperatingBriefSnapshotRefDTO snapshot = operatingBriefApplicationService.createSnapshotRefForContext(context, "command:" + blankDefault(request.getCommandType(), "unknown"));
        return snapshot == null ? null : snapshot.operatingBriefSnapshotId();
    }

    private String resolveRiskLevel(String commandType, String requestedRiskLevel) {
        String requested = blankDefault(requestedRiskLevel, "");
        if (isHighRiskCommand(commandType) && (requested.isBlank() || "normal".equals(requested))) {
            return "high";
        }
        return requested.isBlank() ? "normal" : requested;
    }

    private boolean requiresConfirmationByPolicy(String commandType, String riskLevel, String commandSource) {
        if (isPreAuthorizedScheduleCommand(commandType, commandSource)) {
            return false;
        }
        String risk = blankDefault(riskLevel, "normal");
        return isHighRiskCommand(commandType) || "high".equals(risk) || "critical".equals(risk);
    }

    private boolean isPreAuthorizedScheduleCommand(String commandType, String commandSource) {
        if (!"schedule".equals(blankDefault(commandSource, ""))) {
            return false;
        }
        return switch (blankDefault(commandType, "")) {
            case "content.generate_article", "content.generate_sticker_post" -> true;
            default -> false;
        };
    }

    private boolean isHighRiskCommand(String commandType) {
        return switch (blankDefault(commandType, "")) {
            case "publish.create_wechat_draft", "publish.create_draft", "publish.execute", "publish.auto_execute",
                 "content.delete_draft", "content.delete_all_drafts", "content.delete_sticker_draft",
                 "content.delete_all_sticker_drafts", "publish.delete_record", "publish.delete_records_by_kind",
                 "account.update_credential", "billing.change_plan", "skill.install" -> true;
            default -> false;
        };
    }

    private boolean isAwaitingConfirmationStatus(String status) {
        return STATUS_AWAITING_CONFIRMATION.equals(status) || LEGACY_STATUS_PENDING_CONFIRMATION.equals(status);
    }

    private void requireWorkspaceMember(WorkspaceRequestContext context) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        requireWorkspaceMember(context.getWorkspaceId(), context.getOperatorUserId());
    }

    private void requireWorkspaceMember(Long workspaceId, Long operatorUserId) {
        if (!workspaceApplicationService.isActiveMember(workspaceId, operatorUserId)
                && !workspaceApplicationService.isSystemWorkspaceOperator(workspaceId, operatorUserId)) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
    }

    private String normalizeDecision(String decision) {
        String value = blankDefault(decision, "").trim();
        if (CONFIRMATION_CONFIRMED.equals(value) || CONFIRMATION_REJECTED.equals(value)) {
            return value;
        }
        throw new BusinessException(Code.PARAM_VERIFY_FAILED);
    }

    private String normalizeJson(String value, String fieldName) {
        String text = blankDefault(value, "{}");
        try {
            OBJECT_MAPPER.readTree(text);
            return text;
        } catch (Exception ex) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private String blankDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    private void recordAudit(WorkspaceRequestContext context, TbCommandRequest command, String beforeStatus, String afterStatus, String action) {
        ObjectNode summary = JsonNodeFactory.instance.objectNode();
        summary.put("commandId", command.getId());
        summary.put("commandType", command.getCommandType());
        summary.put("idempotencyKey", command.getIdempotencyKey());
        auditLogApplicationService.recordWorkspaceAction(
                context,
                "command",
                command.getId(),
                action,
                beforeStatus,
                afterStatus,
                summary
        );
    }
}
