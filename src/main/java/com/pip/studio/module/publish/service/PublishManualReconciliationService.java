package com.pip.studio.module.publish.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishCommandTypeEnum;
import com.pip.studio.common.enums.PublishManualOutcomeEnum;
import com.pip.studio.common.enums.PublishTargetClaimStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.model.dto.ConfirmedActionIntentDTO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.publish.entity.TbPublishAttempt;
import com.pip.studio.module.publish.entity.TbPublishPackageVersion;
import com.pip.studio.module.publish.entity.TbPublishPlan;
import com.pip.studio.module.publish.entity.TbPublishPlanTarget;
import com.pip.studio.module.publish.entity.TbPublishReceipt;
import com.pip.studio.module.publish.entity.TbPublishTargetClaim;
import com.pip.studio.module.publish.mapper.TbPublishAttemptMapper;
import com.pip.studio.module.publish.mapper.TbPublishPackageVersionMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanTargetMapper;
import com.pip.studio.module.publish.mapper.TbPublishReceiptMapper;
import com.pip.studio.module.publish.mapper.TbPublishTargetClaimMapper;
import com.pip.studio.module.publish.model.dto.PublishManualReconciliationSnapshotDTO;
import com.pip.studio.module.publish.model.form.PublishManualReconciliationPrepareForm;
import com.pip.studio.module.publish.model.vo.PublishManualReconciliationConfirmationVO;
import com.pip.studio.module.publish.model.vo.PublishManualReconciliationResultVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;

/** 人工核对 unknown 发布结果的 Owner；不调用平台、不重发、不冒充供应商验证。 */
@Service
@RequiredArgsConstructor
public class PublishManualReconciliationService {
    private static final int CONFIRMATION_MINUTES = 15;
    private static final String RECEIPT_TYPE = "manualReconciliation";
    private static final String AUDIT_RESOURCE = "publishAttempt";
    private static final String AUDIT_ACTION = "publish.attempt.manualReconcile";

    private final WorkspaceService workspaceService;
    private final CommandService commandService;
    private final TbPublishAttemptMapper attemptMapper;
    private final TbPublishPackageVersionMapper versionMapper;
    private final TbPublishPlanTargetMapper targetMapper;
    private final TbPublishPlanMapper planMapper;
    private final TbPublishTargetClaimMapper claimMapper;
    private final TbPublishReceiptMapper receiptMapper;
    private final PublishPlanStatusService planStatusService;
    private final AuditLogService auditService;
    private final ObjectMapper objectMapper;
    /** 人工回执与正式审核回执使用相同 UTC 时间口径，不受实例时区影响。 */
    private final Clock clock;

    /**
     * 冻结当前 unknown Attempt、Claim 代次及人工证据摘要，创建待确认 Command。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public PublishManualReconciliationConfirmationVO prepare(WorkspaceRequestContext context,
            PublishManualReconciliationPrepareForm form) {
        requireWrite(context);
        if (form == null || !Objects.equals(context.getWorkspaceId(), form.workspaceId())
                || form.publishAttemptId() == null || form.publishAttemptId() <= 0
                || form.expectedClaimVersion() == null || form.expectedClaimVersion() <= 0
                || form.outcome() == null || form.evidenceSource() == null
                || form.idempotencyKey() == null || form.idempotencyKey().isBlank()
                || form.idempotencyKey().length() > 100
                || clean(form.evidenceReference()).length() > 256 || clean(form.note()).length() > 500
                || clean(form.evidenceReference()).isBlank() && clean(form.note()).isBlank()) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        var existing = commandService.lockConfirmedActionRequest(context,
                PublishCommandTypeEnum.MANUAL_RECONCILE.getValue(), form.idempotencyKey());
        if (existing != null) {
            return preparedReplay(existing, form);
        }
        LockedFacts facts = lockFacts(context.getWorkspaceId(), form.publishAttemptId());
        if (!Objects.equals(facts.attempt().getClaimVersion(), form.expectedClaimVersion())) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        var snapshot = new PublishManualReconciliationSnapshotDTO(facts.plan().getId(), facts.target().getId(),
                facts.attempt().getId(), facts.claim().getId(), facts.claim().getClaimVersion(),
                facts.attempt().getPlatformAccountId(), facts.target().getPlatformKey(), form.outcome(),
                form.evidenceSource(), clean(form.evidenceReference()), clean(form.note()));
        var command = commandService.createConfirmedActionRef(context, new ConfirmedActionIntentDTO(
                PublishCommandTypeEnum.MANUAL_RECONCILE.getValue(), facts.attempt().getPlatformAccountId(),
                form.idempotencyKey(), JsonPayloads.toJsonString(snapshot)));
        return new PublishManualReconciliationConfirmationVO(command.commandId().toString(),
                facts.attempt().getId().toString(), command.status(), form.outcome().getValue(),
                form.evidenceSource().getValue(), clean(form.evidenceReference()), clean(form.note()),
                command.createTime().plusMinutes(CONFIRMATION_MINUTES));
    }

    /**
     * 原操作者按幂等键恢复待确认或已执行核对，不创建第二个结论。
     *
     * @param context 当前空间和操作者
     * @param idempotencyKey 原准备请求键
     * @return 原确认摘要；请求尚未观察到时为空
     */
    public PublishManualReconciliationConfirmationVO recover(WorkspaceRequestContext context,
            String idempotencyKey) {
        requireWrite(context);
        var command = commandService.findConfirmedActionRequest(context,
                PublishCommandTypeEnum.MANUAL_RECONCILE.getValue(), idempotencyKey);
        if (command == null) return null;
        var original = snapshot(command.requestJson());
        if (command.createTime() == null
                || !Objects.equals(command.activePlatformAccountId(), original.platformAccountId())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return new PublishManualReconciliationConfirmationVO(command.commandId().toString(),
                original.publishAttemptId().toString(), command.status(), original.outcome().getValue(),
                original.evidenceSource().getValue(), original.evidenceReference(), original.note(),
                command.createTime().plusMinutes(CONFIRMATION_MINUTES));
    }

    /**
     * 执行已经人工确认的核对结论；回执、Claim、计划、Command 和审计在同一事务提交。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public PublishManualReconciliationResultVO execute(WorkspaceRequestContext context, Long commandId) {
        requireWrite(context);
        if (commandId == null || commandId <= 0) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        var command = commandService.requireCommandRef(context.getWorkspaceId(), commandId);
        if (!PublishCommandTypeEnum.MANUAL_RECONCILE.getValue().equals(command.commandType())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !Boolean.TRUE.equals(command.requiresConfirmation()) || command.confirmedTime() == null) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        var snapshot = snapshot(command.requestJson());
        if (!Objects.equals(command.activePlatformAccountId(), snapshot.platformAccountId())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        if (CommandService.STATUS_SUCCEEDED.equals(command.status())) {
            return replay(context.getWorkspaceId(), commandId, command.resultJson(), snapshot);
        }
        if (!CommandService.STATUS_APPROVED.equals(command.status()) || command.createTime() == null
                || command.createTime().plusMinutes(CONFIRMATION_MINUTES).isBefore(LocalDateTime.now())) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        LockedFacts facts;
        try {
            facts = lockFacts(context.getWorkspaceId(), snapshot.publishAttemptId());
        } catch (BusinessException exception) {
            // 相同 Command 的并发执行可能在计划行锁后观察到已经完成的 Claim。
            var completed = commandService.requireCommandRef(context.getWorkspaceId(), commandId);
            if (CommandService.STATUS_SUCCEEDED.equals(completed.status())) {
                return replay(context.getWorkspaceId(), commandId, completed.resultJson(), snapshot);
            }
            throw exception;
        }
        requireSnapshot(facts, snapshot);
        if (snapshot.outcome() == PublishManualOutcomeEnum.NO_EFFECT_CONFIRMED
                && receiptMapper.exists(Wrappers.<TbPublishReceipt>lambdaQuery()
                        .eq(TbPublishReceipt::getWorkspaceId, context.getWorkspaceId())
                        .eq(TbPublishReceipt::getPublishAttemptId, snapshot.publishAttemptId())
                        .eq(TbPublishReceipt::getReceiptType, "lateDeliveryObservation")
                        .eq(TbPublishReceipt::getStatus, "succeeded"))) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED,
                    "已有迟到的成功证据，请先核实平台结果");
        }

        TbPublishReceipt receipt = receipt(facts, snapshot, context.getOperatorUserId(), commandId);
        if (receiptMapper.insert(receipt) != 1) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        String claimStatus = snapshot.outcome() == PublishManualOutcomeEnum.EFFECT_CONFIRMED
                ? PublishTargetClaimStatusEnum.EFFECT_RECORDED.getValue()
                : PublishTargetClaimStatusEnum.RELEASED.getValue();
        if (claimMapper.reconcileUnknown(context.getWorkspaceId(), facts.claim().getId(),
                facts.claim().getClaimVersion(), claimStatus, receipt.getId(), context.getOperatorUserId()) != 1) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        var summary = planStatusService.refreshAfterReconciliation(context.getWorkspaceId(), facts.plan().getId(),
                facts.plan().getCreateUserId(), context.getOperatorUserId());
        commandService.completeConfirmedAction(context, commandId, JsonPayloads.objectNode()
                .put("publishAttemptId", facts.attempt().getId().toString())
                .put("receiptId", receipt.getId().toString()).put("claimStatus", claimStatus)
                .put("planStatus", summary.status().getValue()).put("providerVerified", false));
        auditService.recordWorkspaceExecutionAction(context, AUDIT_RESOURCE, facts.attempt().getId(), AUDIT_ACTION,
                PublishTargetClaimStatusEnum.UNKNOWN.getValue(), claimStatus,
                JsonPayloads.objectNode().put("outcome", snapshot.outcome().getValue())
                        .put("evidenceSource", snapshot.evidenceSource().getValue())
                        .put("providerVerified", false), commandId, 0L);
        return new PublishManualReconciliationResultVO(facts.attempt().getId().toString(), receipt.getId().toString(),
                claimStatus, summary.status().getValue(), false);
    }

    private PublishManualReconciliationConfirmationVO preparedReplay(CommandRefDTO command,
            PublishManualReconciliationPrepareForm form) {
        var original = snapshot(command.requestJson());
        if (!Objects.equals(original.publishAttemptId(), form.publishAttemptId())
                || !Objects.equals(original.claimVersion(), form.expectedClaimVersion())
                || original.outcome() != form.outcome()
                || original.evidenceSource() != form.evidenceSource()
                || !Objects.equals(original.evidenceReference(), clean(form.evidenceReference()))
                || !Objects.equals(original.note(), clean(form.note()))
                || !Objects.equals(command.activePlatformAccountId(), original.platformAccountId())
                || command.createTime() == null) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
        return new PublishManualReconciliationConfirmationVO(command.commandId().toString(),
                original.publishAttemptId().toString(), command.status(), original.outcome().getValue(),
                original.evidenceSource().getValue(), original.evidenceReference(), original.note(),
                command.createTime().plusMinutes(CONFIRMATION_MINUTES));
    }

    private LockedFacts lockFacts(Long workspaceId, Long attemptId) {
        TbPublishAttempt hint = attemptId == null ? null : attemptMapper.selectById(attemptId);
        TbPublishPackageVersion versionHint = hint == null ? null : versionMapper.selectById(hint.getPackageVersionId());
        TbPublishPlanTarget targetHint = versionHint == null ? null : targetMapper.selectById(versionHint.getPlanTargetId());
        if (hint == null || versionHint == null || targetHint == null
                || !Objects.equals(hint.getWorkspaceId(), workspaceId)
                || !Objects.equals(versionHint.getWorkspaceId(), workspaceId)
                || !Objects.equals(targetHint.getWorkspaceId(), workspaceId)
                || !Objects.equals(hint.getDeleted(), 0)
                || !Objects.equals(versionHint.getDeleted(), 0)
                || !Objects.equals(targetHint.getDeleted(), 0)) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        TbPublishPlan plan = planMapper.lockById(workspaceId, targetHint.getPlanId());
        TbPublishPlanTarget target = targetMapper.lockById(workspaceId, targetHint.getPlanId(), targetHint.getId());
        TbPublishPackageVersion version = versionMapper.lockByTarget(workspaceId, targetHint.getId(), versionHint.getId());
        TbPublishAttempt attempt = attemptMapper.lockById(workspaceId, attemptId);
        TbPublishTargetClaim claim = attempt == null ? null : claimMapper.lockById(workspaceId, attempt.getClaimId());
        TbPublishReceipt evidence = claim == null || claim.getEvidenceReceiptId() == null ? null
                : receiptMapper.selectById(claim.getEvidenceReceiptId());
        if (plan == null || target == null || version == null || attempt == null || claim == null || evidence == null
                || !Objects.equals(plan.getDeleted(), 0)
                || !"unknown".equals(attempt.getStatus())
                || !PublishTargetClaimStatusEnum.UNKNOWN.getValue().equals(claim.getStatus())
                || !Objects.equals(evidence.getDeleted(), 0)
                || !Objects.equals(evidence.getWorkspaceId(), workspaceId)
                || !Objects.equals(evidence.getPublishAttemptId(), attempt.getId())
                || !Objects.equals(evidence.getPublishPackageId(), attempt.getPublishPackageId())
                || !Objects.equals(evidence.getPlatformAccountId(), attempt.getPlatformAccountId())
                || !Objects.equals(evidence.getPlatformKey(), target.getPlatformKey())
                || !"unknown".equals(evidence.getStatus())
                || !Objects.equals(target.getClaimId(), claim.getId())
                || !Objects.equals(plan.getId(), target.getPlanId())
                || !Objects.equals(plan.getCreateUserId(), attempt.getCreateUserId())
                || attempt.getCommandId() == null || attempt.getJobId() == null
                || !Objects.equals(target.getPublishPackageId(), version.getPublishPackageId())
                || !Objects.equals(version.getPlanTargetId(), target.getId())
                || !Objects.equals(attempt.getPackageVersionId(), version.getId())
                || !Objects.equals(attempt.getPublishPackageId(), version.getPublishPackageId())
                || !Objects.equals(attempt.getPlatformAccountId(), target.getPlatformAccountId())
                || !Objects.equals(attempt.getClaimId(), claim.getId())
                || !Objects.equals(attempt.getClaimVersion(), claim.getClaimVersion())
                || !Objects.equals(claim.getOwnerPlanTargetId(), target.getId())
                || !Objects.equals(claim.getPlatformAccountId(), target.getPlatformAccountId())
                || !Objects.equals(claim.getIdentityVersion(), target.getIdentityVersion())
                || !Objects.equals(claim.getPlatformKey(), target.getPlatformKey())
                || !Objects.equals(version.getPlatformKey(), target.getPlatformKey())) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        return new LockedFacts(plan, target, version, attempt, claim);
    }

    private void requireSnapshot(LockedFacts facts, PublishManualReconciliationSnapshotDTO snapshot) {
        if (!Objects.equals(facts.plan().getId(), snapshot.planId())
                || !Objects.equals(facts.target().getId(), snapshot.targetId())
                || !Objects.equals(facts.attempt().getId(), snapshot.publishAttemptId())
                || !Objects.equals(facts.claim().getId(), snapshot.claimId())
                || !Objects.equals(facts.claim().getClaimVersion(), snapshot.claimVersion())
                || !Objects.equals(facts.attempt().getPlatformAccountId(), snapshot.platformAccountId())
                || !Objects.equals(facts.target().getPlatformKey(), snapshot.platformKey())) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
    }

    private TbPublishReceipt receipt(LockedFacts facts, PublishManualReconciliationSnapshotDTO snapshot,
            Long operatorUserId, Long commandId) {
        var row = new TbPublishReceipt();
        row.setId(IdWorker.getId());
        row.setWorkspaceId(facts.attempt().getWorkspaceId());
        row.setPublishPackageId(facts.attempt().getPublishPackageId());
        row.setPublishAttemptId(facts.attempt().getId());
        row.setPlatformAccountId(facts.attempt().getPlatformAccountId());
        row.setPlatformKey(facts.target().getPlatformKey());
        row.setReceiptType(RECEIPT_TYPE);
        row.setExternalRefId(facts.attempt().getExternalRefId());
        row.setStatus(snapshot.outcome().getValue());
        row.setReceiptJson(JsonPayloads.objectNode().put("evidenceSource", snapshot.evidenceSource().getValue())
                .put("evidenceReference", snapshot.evidenceReference()).put("note", snapshot.note())
                .put("providerVerified", false).toString());
        row.setReceivedTime(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        row.setMetaJson(JsonPayloads.objectNode().put("manualCommandId", commandId.toString()).toString());
        row.setCreateUserId(operatorUserId);
        row.setUpdateUserId(operatorUserId);
        return row;
    }

    private PublishManualReconciliationResultVO replay(Long workspaceId, Long commandId,
            String resultJson, PublishManualReconciliationSnapshotDTO snapshot) {
        JsonNode result = JsonPayloads.parseJson(resultJson);
        Long receiptId = positiveId(result == null ? null : result.path("receiptId").asText());
        TbPublishReceipt receipt = receiptId == null ? null : receiptMapper.selectById(receiptId);
        JsonNode meta = receipt == null ? null : JsonPayloads.parseJson(receipt.getMetaJson());
        String expectedStatus = snapshot.outcome() == PublishManualOutcomeEnum.EFFECT_CONFIRMED
                ? PublishTargetClaimStatusEnum.EFFECT_RECORDED.getValue()
                : PublishTargetClaimStatusEnum.RELEASED.getValue();
        if (result == null || receipt == null || meta == null
                || !Objects.equals(result.path("publishAttemptId").asText(), snapshot.publishAttemptId().toString())
                || !Objects.equals(result.path("claimStatus").asText(), expectedStatus)
                || result.path("planStatus").asText().isBlank()
                || !Objects.equals(receipt.getDeleted(), 0)
                || !Objects.equals(receipt.getWorkspaceId(), workspaceId)
                || !Objects.equals(receipt.getPublishAttemptId(), snapshot.publishAttemptId())
                || !Objects.equals(receipt.getPlatformAccountId(), snapshot.platformAccountId())
                || !Objects.equals(receipt.getPlatformKey(), snapshot.platformKey())
                || !RECEIPT_TYPE.equals(receipt.getReceiptType())
                || !snapshot.outcome().getValue().equals(receipt.getStatus())
                || !Objects.equals(meta.path("manualCommandId").asText(), commandId.toString())) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        return new PublishManualReconciliationResultVO(snapshot.publishAttemptId().toString(),
                receipt.getId().toString(), expectedStatus, result.path("planStatus").asText(), false);
    }

    private Long positiveId(String value) {
        try {
            long id = Long.parseLong(value);
            return id > 0 ? id : null;
        } catch (NumberFormatException | NullPointerException exception) {
            return null;
        }
    }

    private PublishManualReconciliationSnapshotDTO snapshot(String json) {
        try {
            var value = objectMapper.readValue(json, PublishManualReconciliationSnapshotDTO.class);
            if (value == null || value.planId() == null || value.targetId() == null
                    || value.publishAttemptId() == null || value.claimId() == null || value.claimVersion() == null
                    || value.platformAccountId() == null || value.platformKey() == null || value.platformKey().isBlank()
                    || value.outcome() == null || value.evidenceSource() == null) {
                throw new BusinessException(Code.COMMAND_STATUS_INVALID);
            }
            return value;
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        }
    }

    private void requireWrite(WorkspaceRequestContext context) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_WRITE);
    }

    private String clean(String value) {
        return value == null ? "" : value.strip();
    }

    private record LockedFacts(TbPublishPlan plan, TbPublishPlanTarget target,
            TbPublishPackageVersion version, TbPublishAttempt attempt, TbPublishTargetClaim claim) { }
}
