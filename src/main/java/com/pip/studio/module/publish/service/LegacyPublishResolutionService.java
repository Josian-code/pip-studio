package com.pip.studio.module.publish.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.LegacyPublishOutcomeEnum;
import com.pip.studio.common.enums.PublishCommandTypeEnum;
import com.pip.studio.common.enums.PublishManualEvidenceSourceEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.ConfirmedActionIntentDTO;
import com.pip.studio.module.execution.model.dto.LegacyPublishJobSnapshotDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.execution.service.LegacyPublishJobService;
import com.pip.studio.module.publish.entity.TbLegacyPublishResolution;
import com.pip.studio.module.publish.mapper.TbLegacyPublishResolutionMapper;
import com.pip.studio.module.publish.mapper.TbPublishTargetClaimMapper;
import com.pip.studio.module.publish.model.dto.LegacyPublishSourceDTO;
import com.pip.studio.module.publish.model.form.LegacyPublishResolvePrepareForm;
import com.pip.studio.module.publish.model.vo.LegacyPublishResolutionVO;
import com.pip.studio.module.publish.model.vo.LegacyPublishResolveConfirmationVO;
import com.pip.studio.module.publish.model.vo.LegacyPublishSourceVO;
import com.pip.studio.module.publish.model.vo.LegacyPublishClaimVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 追加式历史证据核对；封存原包后才允许解除从未投递包的屏障，不调用平台。 */
@Service
@RequiredArgsConstructor
public class LegacyPublishResolutionService {
    /** 人工准备确认的期限，单位分钟。 */
    private static final int CONFIRMATION_MINUTES = 15;
    private static final String COMMAND_TYPE = PublishCommandTypeEnum.LEGACY_RECORD_RESOLVE.getValue();
    private final TbLegacyPublishResolutionMapper resolutions;
    private final TbPublishTargetClaimMapper claims;
    private final LegacyPublishClaimService legacyClaims;
    private final ContentService content;
    private final LegacyPublishJobService legacyJobs;
    private final CommandService commands;
    private final JobService jobs;
    private final WorkspaceService workspaces;
    private final AuditLogService audit;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    /** 只读精确原行及最近人工作业结论；原 published 从不自动变成公开状态。 */
    public LegacyPublishSourceVO detail(WorkspaceRequestContext context, String kind, Long recordId) {
        requirePermission(context, false);
        arguments(kind, recordId);
        var source = requireSource(context, kind, recordId, false);
        boolean noEffect = noEffectAvailable(context, kind, source, false);
        return new LegacyPublishSourceVO(kind, id(recordId), id(source.getContentItemId()),
                id(source.getAccountId()), source.getPlatformKey(), source.getOriginalStatus(),
                !Objects.equals(source.getDeleted(), 0), source.getSourceHash(), noEffect,
                view(resolutions.latest(context.getWorkspaceId(), kind, recordId)));
    }

    /** 冻结实际审阅摘要、上一核对代次与证据；只准备、不写结论、不解除屏障。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public LegacyPublishResolveConfirmationVO prepare(WorkspaceRequestContext context, LegacyPublishResolvePrepareForm form) {
        requirePermission(context, true);
        if (form == null || !validator.validate(form).isEmpty()
                || !Objects.equals(form.workspaceId(), context.getWorkspaceId())
                || clean(form.evidenceReference()).isBlank() && clean(form.note()).isBlank()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED, "请填写核对证据或说明");
        }
        var existing = commands.lockConfirmedActionRequest(context, COMMAND_TYPE, form.requestId());
        if (existing != null) {
            var original = input(existing);
            if (!Objects.equals(original.recordKind(), form.recordKind())
                    || !Objects.equals(original.recordId(), form.recordId())
                    || !Objects.equals(original.sourceHash(), form.expectedSourceHash())
                    || !Objects.equals(original.previousResolutionId(), form.expectedResolutionId())
                    || original.outcome() != form.outcome() || original.evidenceSource() != form.evidenceSource()
                    || !Objects.equals(original.evidenceReference(), clean(form.evidenceReference()))
                    || !Objects.equals(original.note(), clean(form.note()))) {
                throw new BusinessException(Code.COMMAND_STATUS_INVALID);
            }
            return confirmation(existing, original);
        }
        var source = lockSource(context, form.recordKind(), form.recordId());
        requireExpected(context, source, form.recordKind(), form.expectedSourceHash(), form.expectedResolutionId());
        if (form.outcome() == LegacyPublishOutcomeEnum.NO_EFFECT_CONFIRMED
                && !noEffectAvailable(context, form.recordKind(), source, true)) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED,
                    "只有无投递标记、无任何结果且原任务已受控停用的旧包可确认从未投递");
        }
        var original = new ResolutionInput(form.recordKind(), form.recordId(), source.getContentItemId(),
                source.getAccountId(), source.getPlatformKey(), source.getSourceHash(), form.expectedResolutionId(),
                form.outcome(), form.evidenceSource(), clean(form.evidenceReference()), clean(form.note()));
        var command = commands.createConfirmedActionRef(context, new ConfirmedActionIntentDTO(
                COMMAND_TYPE, source.getAccountId(), form.requestId(), JsonPayloads.toJsonString(original)));
        return confirmation(command, original);
    }

    /** 仅恢复同一操作者的原请求；不存在不代建或自动提交。 */
    public LegacyPublishResolveConfirmationVO recover(WorkspaceRequestContext context, String requestId) {
        requirePermission(context, true);
        var command = commands.findConfirmedActionRequest(context, COMMAND_TYPE, requestId);
        return command == null ? null : confirmation(command, input(command));
    }

    /** 追加核对、原确认结果与审计同事务；原事实保留，旧包被永久禁止重新领取。 */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public LegacyPublishResolutionVO execute(WorkspaceRequestContext context, Long commandId) {
        requirePermission(context, true);
        if (commandId == null || commandId <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        jobs.lockJobCreation("legacy-resolution-command", context.getWorkspaceId() + ":" + commandId);
        var command = commands.requireCommandRef(context.getWorkspaceId(), commandId);
        var original = input(command);
        if (!Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !Boolean.TRUE.equals(command.requiresConfirmation()) || command.confirmedTime() == null) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        if (CommandService.STATUS_SUCCEEDED.equals(command.status())) {
            var persisted = resolutions.byCommand(context.getWorkspaceId(), commandId);
            if (persisted == null || !Objects.equals(persisted.getRecordKind(), original.recordKind())
                    || !Objects.equals(persisted.getRecordId(), original.recordId())
                    || !Objects.equals(persisted.getSourceHash(), original.sourceHash())
                    || !Objects.equals(persisted.getOutcome(), original.outcome().getValue())) {
                throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
            }
            legacyClaims.protect(context, persisted);
            return view(persisted);
        }
        if (!CommandService.STATUS_APPROVED.equals(command.status()) || command.createTime() == null
                || command.createTime().plusMinutes(CONFIRMATION_MINUTES).isBefore(LocalDateTime.now())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        var source = lockSource(context, original.recordKind(), original.recordId());
        requireExpected(context, source, original.recordKind(), original.sourceHash(), original.previousResolutionId());
        if (!Objects.equals(source.getContentItemId(), original.contentItemId())
                || !Objects.equals(source.getAccountId(), original.accountId())
                || !Objects.equals(source.getPlatformKey(), original.platformKey())
                || original.outcome() == LegacyPublishOutcomeEnum.NO_EFFECT_CONFIRMED
                    && !noEffectAvailable(context, original.recordKind(), source, true)) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        var previous = resolutions.latest(context.getWorkspaceId(), original.recordKind(), original.recordId());
        var row = new TbLegacyPublishResolution();
        row.setId(IdWorker.getId());
        row.setWorkspaceId(context.getWorkspaceId());
        row.setRecordKind(original.recordKind());
        row.setRecordId(original.recordId());
        row.setSourceHash(original.sourceHash());
        row.setContentItemId(source.getContentItemId());
        row.setPlatformAccountId(source.getAccountId());
        row.setPlatformKey(source.getPlatformKey());
        row.setRevisionNo(previous == null ? 1 : Math.addExact(previous.getRevisionNo(), 1));
        row.setPreviousResolutionId(original.previousResolutionId());
        row.setCommandId(commandId);
        row.setOutcome(original.outcome().getValue());
        row.setEvidenceSource(original.evidenceSource().getValue());
        row.setEvidenceReference(original.evidenceReference());
        row.setNote(original.note());
        var snapshot = objectMapper.valueToTree(source);
        row.setSourceSnapshotJson(snapshot.toString());
        row.setCreateUserId(context.getOperatorUserId());
        row.setUpdateUserId(context.getOperatorUserId());
        if (resolutions.insert(row) != 1) throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        var protectedClaim = legacyClaims.protect(context, row);
        commands.completeConfirmedAction(context, commandId, JsonPayloads.objectNode()
                .put("resolutionId", id(row.getId())).put("recordKind", row.getRecordKind())
                .put("recordId", id(row.getRecordId())).put("outcome", row.getOutcome())
                .put("providerVerified", false).put("distributionClaimId",
                        protectedClaim == null ? null : id(protectedClaim.getId())));
        audit.recordWorkspaceExecutionAction(context, "legacyPublishRecord", row.getRecordId(), COMMAND_TYPE,
                previous == null ? "unreviewed" : previous.getOutcome(), row.getOutcome(),
                JsonPayloads.objectNode().put("resolutionId", id(row.getId())).put("recordKind", row.getRecordKind())
                        .put("sourceHash", row.getSourceHash()).put("providerVerified", false), commandId, 0L);
        return view(row);
    }

    private LegacyPublishSourceDTO lockSource(WorkspaceRequestContext context, String kind, Long recordId) {
        arguments(kind, recordId);
        var hint = requireSource(context, kind, recordId, false);
        if (hint.getContentItemId() == null || hint.getAccountId() == null || hint.getAccountId() <= 0
                || hint.getPlatformKey() == null || hint.getPlatformKey().isBlank()) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID, "原记录缺失作品、账号或平台，暂只能查看");
        }
        Long identity = content.requireLegacyDistributionIdentity(context.getWorkspaceId(), hint.getContentItemId());
        claims.lockIdentity(context.getWorkspaceId(), identity, hint.getPlatformKey());
        var source = requireSource(context, kind, recordId, true);
        if (!Objects.equals(source.getContentItemId(), identity)
                || !Objects.equals(source.getPlatformKey(), hint.getPlatformKey())) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        return source;
    }

    private void requireExpected(WorkspaceRequestContext context, LegacyPublishSourceDTO source, String kind,
            String expectedHash, Long previousId) {
        var previous = resolutions.latest(context.getWorkspaceId(), kind, source.getRecordId());
        if (!Objects.equals(source.getSourceHash(), expectedHash)
                || !Objects.equals(previous == null ? null : previous.getId(), previousId)) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED, "原记录或核对结论已变化，请重新审阅");
        }
    }

    private boolean noEffectAvailable(WorkspaceRequestContext context, String kind, LegacyPublishSourceDTO source, boolean lock) {
        if (!"package".equals(kind) || source.getContentItemId() == null || source.getAccountId() == null
                || source.getAccountId() <= 0 || source.getDispatchStartedAt() != null
                || source.isAttemptPresent() || source.isDraftPresent() || source.isReceiptPresent()
                || resolutions.hasReportedEffect(context.getWorkspaceId(), source.getContentItemId(), source.getPlatformKey())) {
            return false;
        }
        if (source.getJobId() == null) return PublishService.STATUS_PREPARED.equals(source.getOriginalStatus());
        try {
            LegacyPublishJobSnapshotDTO task = lock
                    ? legacyJobs.lockForReconciliation(context, source.getJobId())
                    : legacyJobs.detail(context, source.getJobId());
            if (!"canceled".equals(task.status()) || !Objects.equals(task.attempts(), 0)
                    || task.startedAt() != null && !task.startedAt().isBlank() || task.leasePresent()
                    || !task.referenceValid() || !Objects.equals(task.packageId(), source.getRecordId())
                    || !Objects.equals(task.accountId(), source.getAccountId())
                    || !Objects.equals(task.deleted(), 0)
                    || task.retirementCommandId() == null || !task.retirementCommandId().matches("[1-9][0-9]{0,18}")) return false;
            var retirement = commands.requireCommandRef(context.getWorkspaceId(), Long.valueOf(task.retirementCommandId()));
            var retirementInput = JsonPayloads.parseJson(retirement.requestJson());
            var retirementResult = JsonPayloads.parseJson(retirement.resultJson());
            return PublishCommandTypeEnum.LEGACY_JOB_RETIRE.getValue().equals(retirement.commandType())
                    && CommandService.STATUS_SUCCEEDED.equals(retirement.status())
                    && Boolean.TRUE.equals(retirement.requiresConfirmation()) && retirement.confirmedTime() != null
                    && Objects.equals(retirement.operatorUserId(), task.operatorUserId())
                    && Objects.equals(retirement.activePlatformAccountId(), task.accountId())
                    && retirementInput != null && retirementResult != null
                    && id(task.jobId()).equals(retirementInput.path("jobId").asText())
                    && id(task.accountId()).equals(retirementInput.path("accountId").asText())
                    && id(task.jobId()).equals(retirementResult.path("jobId").asText())
                    && "canceled".equals(retirementResult.path("jobStatus").asText());
        } catch (BusinessException | NumberFormatException invalid) {
            return false;
        }
    }

    private LegacyPublishSourceDTO requireSource(WorkspaceRequestContext context, String kind, Long recordId, boolean lock) {
        var source = resolutions.source(context.getWorkspaceId(), kind, recordId, lock);
        if (source == null) throw new BusinessException(Code.PUBLISH_PACKAGE_NOT_FOUND);
        return source;
    }

    private ResolutionInput input(CommandRefDTO command) {
        if (!COMMAND_TYPE.equals(command.commandType())) throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        try {
            var original = objectMapper.readValue(command.requestJson(), ResolutionInput.class);
            if (original == null || original.recordKind() == null
                    || !List.of("package", "draft", "receipt").contains(original.recordKind())
                    || original.recordId() == null || original.recordId() <= 0
                    || original.contentItemId() == null || original.contentItemId() <= 0
                    || original.accountId() == null || original.accountId() <= 0
                    || !Objects.equals(original.accountId(), command.activePlatformAccountId())
                    || original.sourceHash() == null || !original.sourceHash().matches("[a-f0-9]{64}")
                    || original.outcome() == null || original.evidenceSource() == null
                    || original.outcome() == LegacyPublishOutcomeEnum.NO_EFFECT_CONFIRMED
                        && !"package".equals(original.recordKind())
                    || original.previousResolutionId() != null && original.previousResolutionId() <= 0
                    || original.platformKey() == null || original.platformKey().isBlank()
                    || original.platformKey().length() > 64
                    || original.evidenceReference() == null || original.evidenceReference().length() > 256
                    || original.note() == null || original.note().length() > 500
                    || original.evidenceReference().isBlank() && original.note().isBlank()) {
                throw new BusinessException(Code.COMMAND_STATUS_INVALID);
            }
            return original;
        } catch (BusinessException invalid) {
            throw invalid;
        } catch (Exception invalid) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
    }

    private LegacyPublishResolveConfirmationVO confirmation(CommandRefDTO command, ResolutionInput input) {
        if (command.createTime() == null) throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        return new LegacyPublishResolveConfirmationVO(id(command.commandId()), input.recordKind(), id(input.recordId()),
                id(input.accountId()), input.platformKey(), command.status(), input.sourceHash(),
                id(input.previousResolutionId()), input.outcome().getValue(), input.evidenceSource().getValue(),
                input.evidenceReference(), input.note(), command.createTime().plusMinutes(CONFIRMATION_MINUTES));
    }

    private LegacyPublishResolutionVO view(TbLegacyPublishResolution row) {
        var observed = row == null || row.getContentItemId() == null || row.getPlatformKey() == null ? null
                : claims.findForPlatforms(row.getWorkspaceId(), row.getContentItemId(),
                        List.of(row.getPlatformKey())).stream().findFirst().orElse(null);
        return row == null ? null : new LegacyPublishResolutionVO(id(row.getId()), row.getRevisionNo(), id(row.getCommandId()),
                row.getOutcome(), row.getEvidenceSource(), row.getEvidenceReference(), row.getNote(), row.getSourceHash(),
                false, observed == null ? null : new LegacyPublishClaimVO(id(observed.getId()), observed.getStatus(),
                        id(observed.getPlatformAccountId()), id(observed.getLegacyResolutionId()),
                        id(observed.getOwnerPlanTargetId())));
    }

    private void arguments(String kind, Long recordId) {
        if (kind == null || !List.of("package", "draft", "receipt").contains(kind) || recordId == null || recordId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private void requirePermission(WorkspaceRequestContext context, boolean write) {
        if (context == null) throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.PUBLISH_READ);
        if (write) workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.PUBLISH_WRITE);
    }

    private String id(Long value) { return value == null ? null : value.toString(); }
    private String clean(String value) { return value == null ? "" : value.strip(); }
    private record ResolutionInput(String recordKind, Long recordId, Long contentItemId, Long accountId, String platformKey,
            String sourceHash, Long previousResolutionId, LegacyPublishOutcomeEnum outcome,
            PublishManualEvidenceSourceEnum evidenceSource, String evidenceReference, String note) { }
}
