package com.pip.studio.module.publish.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import cn.hutool.crypto.digest.DigestUtil;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishCommandTypeEnum;
import com.pip.studio.common.enums.PublishJobTypeEnum;
import com.pip.studio.common.enums.PublishTargetClaimStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.service.PlatformRuleService;
import com.pip.studio.module.account.service.PlatformRuleTestGrantService;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.publish.entity.TbPublishAttempt;
import com.pip.studio.module.publish.entity.TbPublishReceipt;
import com.pip.studio.module.publish.mapper.TbPublishAttemptMapper;
import com.pip.studio.module.publish.mapper.TbPublishPackageVersionMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanTargetMapper;
import com.pip.studio.module.publish.mapper.TbPublishReceiptMapper;
import com.pip.studio.module.publish.mapper.TbPublishTargetClaimMapper;
import com.pip.studio.module.publish.model.dto.PublishDeliveryEvidenceDTO;
import com.pip.studio.module.publish.model.dto.PublishControlledAttemptOutcomeDTO;
import com.pip.studio.module.publish.model.dto.PublishSubmissionReviewEvidenceDTO;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.PublishProviderStatusEnum.PUBLIC;

/** publish Owner 核对已有草稿或受控投稿事实，不创建验证记录，也不执行或授权平台动作。 */
@Service
@RequiredArgsConstructor
public class PublishDeliveryEvidenceQueryService {
    /** 当前只认正式回执已落实 Claim 的草稿动作。 */
    private static final String SAVE_DRAFT = "saveDraft";
    /** 投稿同步成功仅证明平台受理，不表示通过审核。 */
    private static final String SUBMIT = "submit";
    /** 迟到观测、人工核对和结果未知都不构成此处的正向证据。 */
    private static final String DRAFT_SAVED = "draftSaved";
    /** 投稿受理成功回执类型。 */
    private static final String ACCEPTED = "accepted";
    /** 已成功尝试与回执必须各自为终态。 */
    private static final String SUCCEEDED = "succeeded";
    /** 仅内部 Attempt 的终态观察，不将其解释为供应商拒绝。 */
    private static final String FAILED = "failed";
    /** 结果未知必须另行核对，不能自动重试或当作失败。 */
    private static final String UNKNOWN = "unknown";
    /** 失败与未知的内部回执仅是执行观察，不是平台最终结果。 */
    private static final String DELIVERY_OBSERVATION = "deliveryObservation";
    /** 独立审核事件回执；同步受理不能代替。 */
    private static final String PROVIDER_STATUS = "providerStatus";

    private final AdminPermissionService adminPermissions;
    private final WorkspaceService workspaces;
    private final PlatformRuleService rules;
    private final PlatformRuleTestGrantService testGrants;
    private final CommandService commands;
    private final JobService jobs;
    private final TbPublishAttemptMapper attempts;
    private final TbPublishReceiptMapper receipts;
    private final TbPublishPackageVersionMapper versions;
    private final TbPublishPlanTargetMapper targets;
    private final TbPublishPlanMapper plans;
    private final TbPublishTargetClaimMapper claims;

    /**
     * 核对指定空间内的一次草稿提交与原最终确认、冻结版本和当前 Claim 回执一致性。
     * 仅返回最小标识与摘要；不读取账号凭据、正文、原始回执或任意其他租户事实。
     *
     * @param actor 当前认证操作者，必须也拥有目标 Workspace 的发布读取权限
     * @param workspaceId 原始发布空间
     * @param attemptId 要核对的正式 Attempt
     * @param ruleBundleId 管理员当前查看的规则版本
     * @param expectedRuleHash 管理员查看时的规则摘要
     * @return 可用于后续受控验证流程的核对快照，不自动构成验证通过
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PublishDeliveryEvidenceDTO inspect(CurrentUserIdentity actor, Long workspaceId, Long attemptId,
            Long ruleBundleId, String expectedRuleHash) {
        return inspectSuccess(actor, workspaceId, attemptId, ruleBundleId, expectedRuleHash,
                SAVE_DRAFT, DRAFT_SAVED);
    }

    /**
     * 核对已有受控投稿的原确认、资格与受理回执；只证明 accepted，不证明审核或公开。
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PublishDeliveryEvidenceDTO inspectSubmission(CurrentUserIdentity actor, Long workspaceId, Long attemptId,
            Long ruleBundleId, String expectedRuleHash) {
        return inspectSuccess(actor, workspaceId, attemptId, ruleBundleId, expectedRuleHash,
                SUBMIT, ACCEPTED);
    }

    /**
     * 锁定原投稿 Attempt，核对同步受理及最新已认证审核回执；只供独立验证的数据库事务使用。
     * 回调追加也锁定相同 Attempt，保证签署读取的审核序号不会被并发回调抢先覆盖。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PublishSubmissionReviewEvidenceDTO inspectSubmissionStatus(CurrentUserIdentity actor, Long workspaceId,
            Long attemptId, Long ruleBundleId, String expectedRuleHash) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || attemptId == null || attemptId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        var locked = attempts.lockById(workspaceId, attemptId);
        if (locked == null) {
            throw invalid();
        }
        var accepted = inspectSubmission(actor, workspaceId, attemptId, ruleBundleId, expectedRuleHash);
        var acceptedRow = receipts.selectById(accepted.receiptId());
        var latest = receipts.selectList(Wrappers.<TbPublishReceipt>lambdaQuery()
                .eq(TbPublishReceipt::getWorkspaceId, workspaceId)
                .eq(TbPublishReceipt::getPublishAttemptId, attemptId)
                .eq(TbPublishReceipt::getReceiptType, PROVIDER_STATUS)
                .orderByDesc(TbPublishReceipt::getProviderSequence)
                .orderByDesc(TbPublishReceipt::getId)
                .last("LIMIT 1")).stream().findFirst().orElse(null);
        if (acceptedRow == null || latest == null || !Objects.equals(latest.getDeleted(), 0)
                || !PUBLIC.getValue().equals(latest.getStatus())
                || !Objects.equals(latest.getPublishPackageId(), locked.getPublishPackageId())
                || !Objects.equals(latest.getPlatformAccountId(), accepted.platformAccountId())
                || !Objects.equals(latest.getPlatformKey(), accepted.platformKey())
                || !Objects.equals(latest.getExternalRefId(), acceptedRow.getExternalRefId())
                || latest.getProviderEventId() == null || latest.getProviderEventId().isBlank()
                || latest.getProviderSequence() == null || latest.getProviderSequence() <= 0
                || latest.getProviderOccurredAtUtc() == null || latest.getReceivedTime() == null
                || latest.getReceivedTime().isBefore(accepted.receivedTime())
                || latest.getMetaJson() == null) {
            throw invalid();
        }
        var metadata = JsonPayloads.parseJson(latest.getMetaJson());
        if (metadata == null || !("callback".equals(metadata.path("source").asText())
                || "query".equals(metadata.path("source").asText()))) {
            throw invalid();
        }
        return new PublishSubmissionReviewEvidenceDTO(attemptId, accepted.receiptId(), latest.getId(),
                latest.getProviderSequence(), latest.getStatus(), latest.getReceivedTime());
    }

    /** 只验证本地材料和原账号的交接报告，不作为平台发布凭证。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PublishDeliveryEvidenceDTO inspectHandoff(CurrentUserIdentity actor, Long workspaceId, Long attemptId,
            Long ruleBundleId, String expectedRuleHash) {
        return inspectSuccess(actor, workspaceId, attemptId, ruleBundleId, expectedRuleHash, "handoff", "handedOff");
    }

    private java.time.LocalDateTime handoffCheckedAt(TbPublishReceipt receipt, Long workspaceId, Long attemptId,
            Long operatorId) {
        var metadata = JsonPayloads.parseJson(receipt.getMetaJson());
        if (metadata == null || !"userReported".equals(metadata.path("source").textValue())
                || !metadata.path("providerVerified").isBoolean() || metadata.path("providerVerified").booleanValue()
                || !Objects.equals(receipt.getCreateUserId(), operatorId) || receipt.getExternalRefId() != null
                || !metadata.path("readyReceiptId").asText("").matches("[1-9][0-9]{0,18}")) throw invalid();
        try {
            var ready = receipts.selectById(Long.valueOf(metadata.path("readyReceiptId").asText()));
            if (ready == null || !Objects.equals(ready.getDeleted(), 0)
                    || !Objects.equals(workspaceId, ready.getWorkspaceId())
                    || !Objects.equals(attemptId, ready.getPublishAttemptId())
                    || !Objects.equals(ready.getPlatformKey(), receipt.getPlatformKey())
                    || !Objects.equals(ready.getPlatformAccountId(), receipt.getPlatformAccountId())
                    || !Objects.equals(ready.getPublishPackageId(), receipt.getPublishPackageId())
                    || !"handoffReady".equals(ready.getReceiptType()) || !SUCCEEDED.equals(ready.getStatus())
                    || ready.getExternalRefId() != null) throw invalid();
            var artifact = JsonPayloads.parseJson(ready.getReceiptJson());
            if (artifact == null || !artifact.path("providerVerified").isBoolean()
                    || artifact.path("providerVerified").booleanValue()
                    || !artifact.path("artifactId").asText("").matches("[1-9][0-9]{0,18}")
                    || !artifact.path("artifactHash").asText("").matches("[a-f0-9]{64}")) throw invalid();
            return java.time.LocalDateTime.parse(metadata.path("handoffCheckedAtUtc").asText(""));
        } catch (NumberFormatException | java.time.format.DateTimeParseException ex) {
            throw invalid();
        }
    }

    private PublishDeliveryEvidenceDTO inspectSuccess(CurrentUserIdentity actor, Long workspaceId, Long attemptId,
            Long ruleBundleId, String expectedRuleHash, String action, String meaning) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || attemptId == null || attemptId <= 0
                || ruleBundleId == null || ruleBundleId <= 0
                || expectedRuleHash == null || !expectedRuleHash.matches("[a-f0-9]{64}")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        var attempt = attempts.selectById(attemptId);
        if (attempt == null || !Objects.equals(attempt.getWorkspaceId(), workspaceId)
                || !Objects.equals(attempt.getDeleted(), 0)
                || !SUCCEEDED.equals(attempt.getStatus())
                || !action.equals(attempt.getActionType())
                || attempt.getPackageVersionId() == null || attempt.getClaimId() == null
                || attempt.getClaimVersion() == null || attempt.getCommandId() == null
                || attempt.getJobId() == null || attempt.getStartedTime() == null
                || attempt.getFinishedTime() == null) {
            throw invalid();
        }
        var version = versions.selectById(attempt.getPackageVersionId());
        var target = version == null ? null : targets.selectById(version.getPlanTargetId());
        var plan = target == null ? null : plans.selectById(target.getPlanId());
        var claim = claims.findById(workspaceId, attempt.getClaimId());
        var receipt = claim == null || claim.getEvidenceReceiptId() == null
                ? null : receipts.selectById(claim.getEvidenceReceiptId());
        var rule = rules.rule(ruleBundleId);
        if (version == null || target == null || plan == null || claim == null || receipt == null
                || !Objects.equals(version.getDeleted(), 0) || !Objects.equals(target.getDeleted(), 0)
                || !Objects.equals(plan.getDeleted(), 0) || !Objects.equals(claim.getDeleted(), 0)
                || !Objects.equals(receipt.getDeleted(), 0)
                || !Objects.equals(version.getWorkspaceId(), workspaceId)
                || !Objects.equals(target.getWorkspaceId(), workspaceId)
                || !Objects.equals(plan.getWorkspaceId(), workspaceId)
                || !Objects.equals(claim.getWorkspaceId(), workspaceId)
                || !Objects.equals(receipt.getWorkspaceId(), workspaceId)
                || !Objects.equals(version.getPlanTargetId(), target.getId())
                || !Objects.equals(target.getPlanId(), plan.getId())
                || !Objects.equals(target.getClaimId(), claim.getId())
                || !Objects.equals(target.getPublishPackageId(), version.getPublishPackageId())
                || !Objects.equals(target.getDeliveryAction(), action)
                || !SAVE_DRAFT.equals(action) && target.getTestGrantId() == null
                || !Objects.equals(attempt.getPublishPackageId(), version.getPublishPackageId())
                || !Objects.equals(attempt.getPlatformAccountId(), version.getPlatformAccountId())
                || !Objects.equals(attempt.getPlatformAccountId(), target.getPlatformAccountId())
                || !Objects.equals(attempt.getPlatformAccountId(), claim.getPlatformAccountId())
                || !Objects.equals(plan.getCreateUserId(), attempt.getCreateUserId())
                || !Objects.equals(claim.getOwnerPlanTargetId(), target.getId())
                || !Objects.equals(claim.getClaimVersion(), attempt.getClaimVersion())
                || !PublishTargetClaimStatusEnum.EFFECT_RECORDED.getValue().equals(claim.getStatus())
                || !Objects.equals(claim.getPlatformKey(), target.getPlatformKey())
                || !Objects.equals(version.getPlatformKey(), target.getPlatformKey())
                || !Objects.equals(version.getSceneKey(), target.getSceneKey())
                || !Objects.equals(version.getTestGrantId(), target.getTestGrantId())
                || !Objects.equals(attempt.getTestGrantId(), target.getTestGrantId())
                || ("handoff".equals(action) || target.getTestGrantId() == null)
                    != (attempt.getTestGrantEffectCheckedAtUtc() == null)
                || !Objects.equals(version.getRuleBundleId(), ruleBundleId)
                || !Objects.equals(version.getRuleHash(), expectedRuleHash)
                || !Objects.equals(rule.sceneKey(), target.getSceneKey())
                || !Objects.equals(rule.ruleHash(), expectedRuleHash)
                || !Objects.equals(rule.versionNo(), version.getRuleVersionNo())
                || !Objects.equals(rule.spec().adapterKey(), attempt.getAdapterKey())
                || !Objects.equals(version.getAdapterKey(), attempt.getAdapterKey())
                || (attempt.getAdapterVersion() != null && attempt.getAdapterVersion() <= 0)
                || (attempt.getAdapterVersion() != null && (attempt.getAdapterVersion() < rule.spec().minAdapterVersion()
                    || attempt.getAdapterVersion() > rule.spec().maxAdapterVersion()))
                || version.getPayloadJson() == null || version.getMediaManifestJson() == null
                || !Objects.equals(version.getPayloadHash(), DigestUtil.sha256Hex(
                        version.getPayloadJson() + "\n" + version.getMediaManifestJson()))
                || !Objects.equals(receipt.getPublishAttemptId(), attemptId)
                || !Objects.equals(receipt.getPublishPackageId(), attempt.getPublishPackageId())
                || !Objects.equals(receipt.getPlatformAccountId(), attempt.getPlatformAccountId())
                || !Objects.equals(receipt.getPlatformKey(), target.getPlatformKey())
                || !Objects.equals(receipt.getExternalRefId(), attempt.getExternalRefId())
                || !"handoff".equals(action) && (receipt.getExternalRefId() == null || receipt.getExternalRefId().isBlank())
                || !meaning.equals(receipt.getReceiptType())
                || !SUCCEEDED.equals(receipt.getStatus()) || receipt.getReceivedTime() == null) {
            throw invalid();
        }
        var command = commands.requireCommandRef(workspaceId, attempt.getCommandId());
        var job = jobs.findJobRef(attempt.getJobId());
        var intent = JsonPayloads.parseJson(command.requestJson());
        var input = job == null ? null : JsonPayloads.parseJson(job.inputJson());
        if (!PublishCommandTypeEnum.PLAN_EXECUTE.getValue().equals(command.commandType())
                || !Objects.equals(command.operatorUserId(), attempt.getCreateUserId())
                || !Objects.equals(command.workspaceId(), workspaceId)
                // Command 确认时间为 UTC，旧 Attempt 使用实例本地时间；不能直接比较两个无时区时间戳。
                || !Boolean.TRUE.equals(command.requiresConfirmation()) || command.confirmedTime() == null
                || job == null || !Objects.equals(job.workspaceId(), workspaceId)
                || !Objects.equals(job.commandId(), command.commandId())
                || !Objects.equals(job.userId(), command.operatorUserId())
                || !Objects.equals(job.accountId(), attempt.getPlatformAccountId())
                || !PublishJobTypeEnum.PLAN_TARGET_DELIVER.getValue().equals(job.type())
                || intent == null || input == null || !intent.path("targets").isArray()
                || intent.path("planId").asLong(-1) != plan.getId()
                || input.path("planId").asLong(-1) != plan.getId()
                || input.path("planTargetId").asLong(-1) != target.getId()
                || input.path("packageVersionId").asLong(-1) != version.getId()
                || input.path("claimId").asLong(-1) != claim.getId()
                || input.path("claimVersion").asLong(-1) != claim.getClaimVersion()
                || !Objects.equals(input.path("payloadHash").asText(null), version.getPayloadHash())
                || !Objects.equals(input.path("actionType").asText(null), attempt.getActionType())
                || !Objects.equals(input.path("adapterKey").asText(null), attempt.getAdapterKey())
                || !Objects.equals(input.path("platformKey").asText(null), target.getPlatformKey())
                || !Objects.equals(optionalGrantId(input), target.getTestGrantId())) {
            throw invalid();
        }
        int confirmedTargets = 0;
        for (var selected : intent.path("targets")) {
            if (selected.path("targetId").asLong(-1) == target.getId()
                    && selected.path("packageVersionId").asLong(-1) == version.getId()
                    && Objects.equals(selected.path("payloadHash").asText(null), version.getPayloadHash())
                    && Objects.equals(selected.path("platformKey").asText(null), target.getPlatformKey())
                    && Objects.equals(optionalGrantId(selected), target.getTestGrantId())) {
                confirmedTargets++;
            }
        }
        if (confirmedTargets != 1) {
            throw invalid();
        }
        return new PublishDeliveryEvidenceDTO(workspaceId, command.operatorUserId(),
                attempt.getPlatformAccountId(), target.getPlatformKey(), target.getSceneKey(),
                ruleBundleId, version.getRuleHash(), version.getId(), version.getPayloadHash(),
                command.commandId(), job.jobId(), attemptId, claim.getId(), claim.getClaimVersion(),
                receipt.getId(), attempt.getAdapterKey(), attempt.getAdapterVersion(), attempt.getActionType(),
                receipt.getReceiptType(), target.getTestGrantId(),
                attempt.getTestGrantEffectCheckedAtUtc(), receipt.getReceivedTime(),
                "handoff".equals(action) ? handoffCheckedAt(receipt, workspaceId, attemptId, command.operatorUserId()) : null);
    }

    /**
     * 核对受控联调中已有失败或未知 Attempt 的冻结包、确认链及原资格引用。
     * 只返回内部事实；副作用前复核有记录也不证明发生了外部调用或供应商最终结果。
     *
     * @param actor 同时具有平台读取和原 Workspace 发布读取权的管理员
     * @param workspaceId 原测试空间
     * @param attemptId 指定 Attempt
     * @param ruleBundleId 冻结包规则版本
     * @param expectedRuleHash 规则摘要
     * @return 脱敏的失败/未知观察，不登记验证结论或触发平台动作
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PublishControlledAttemptOutcomeDTO inspectNonSuccess(CurrentUserIdentity actor, Long workspaceId,
            Long attemptId, Long ruleBundleId, String expectedRuleHash) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || attemptId == null || attemptId <= 0
                || ruleBundleId == null || ruleBundleId <= 0
                || expectedRuleHash == null || !expectedRuleHash.matches("[a-f0-9]{64}")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        var attempt = attempts.selectById(attemptId);
        if (attempt == null || !Objects.equals(attempt.getWorkspaceId(), workspaceId)
                || !Objects.equals(attempt.getDeleted(), 0)
                || !(FAILED.equals(attempt.getStatus()) || UNKNOWN.equals(attempt.getStatus()))
                || !(SAVE_DRAFT.equals(attempt.getActionType()) || SUBMIT.equals(attempt.getActionType())
                    || "handoff".equals(attempt.getActionType()))
                || attempt.getTestGrantId() == null || attempt.getPackageVersionId() == null
                || attempt.getClaimId() == null || attempt.getClaimVersion() == null
                || attempt.getCommandId() == null || attempt.getJobId() == null
                || attempt.getStartedTime() == null || attempt.getFinishedTime() == null) {
            throw invalidOutcome();
        }
        var version = versions.selectById(attempt.getPackageVersionId());
        var target = version == null ? null : targets.selectById(version.getPlanTargetId());
        var plan = target == null ? null : plans.selectById(target.getPlanId());
        var claim = claims.findById(workspaceId, attempt.getClaimId());
        var rule = rules.rule(ruleBundleId);
        if (version == null || target == null || plan == null || claim == null
                || !Objects.equals(version.getDeleted(), 0) || !Objects.equals(target.getDeleted(), 0)
                || !Objects.equals(plan.getDeleted(), 0) || !Objects.equals(claim.getDeleted(), 0)
                || !Objects.equals(version.getWorkspaceId(), workspaceId)
                || !Objects.equals(target.getWorkspaceId(), workspaceId)
                || !Objects.equals(plan.getWorkspaceId(), workspaceId)
                || !Objects.equals(claim.getWorkspaceId(), workspaceId)
                || !Objects.equals(version.getPlanTargetId(), target.getId())
                || !Objects.equals(target.getPlanId(), plan.getId())
                || !Objects.equals(target.getClaimId(), claim.getId())
                || !Objects.equals(target.getPublishPackageId(), version.getPublishPackageId())
                || !Objects.equals(attempt.getPublishPackageId(), version.getPublishPackageId())
                || !Objects.equals(attempt.getPlatformAccountId(), version.getPlatformAccountId())
                || !Objects.equals(attempt.getPlatformAccountId(), target.getPlatformAccountId())
                || !Objects.equals(attempt.getPlatformAccountId(), claim.getPlatformAccountId())
                || !Objects.equals(plan.getCreateUserId(), attempt.getCreateUserId())
                || !Objects.equals(claim.getDistributionIdentity(), plan.getDistributionIdentity())
                || !Objects.equals(claim.getOwnerPlanTargetId(), target.getId())
                || !Objects.equals(claim.getPlatformKey(), target.getPlatformKey())
                || !Objects.equals(version.getPlatformKey(), target.getPlatformKey())
                || !Objects.equals(version.getSceneKey(), target.getSceneKey())
                || !Objects.equals(version.getSceneVersion(), target.getSceneVersion())
                || !Objects.equals(target.getDeliveryAction(), attempt.getActionType())
                || !Objects.equals(version.getTestGrantId(), attempt.getTestGrantId())
                || !Objects.equals(target.getTestGrantId(), attempt.getTestGrantId())
                || !Objects.equals(version.getRuleBundleId(), ruleBundleId)
                || !Objects.equals(version.getRuleHash(), expectedRuleHash)
                || !Objects.equals(rule.sceneKey(), target.getSceneKey())
                || !Objects.equals(rule.ruleHash(), expectedRuleHash)
                || !Objects.equals(rule.versionNo(), version.getRuleVersionNo())
                || !Objects.equals(rule.spec().adapterKey(), attempt.getAdapterKey())
                || !Objects.equals(version.getAdapterKey(), attempt.getAdapterKey())
                || (attempt.getAdapterVersion() != null && (attempt.getAdapterVersion() <= 0
                    || attempt.getAdapterVersion() < rule.spec().minAdapterVersion()
                    || attempt.getAdapterVersion() > rule.spec().maxAdapterVersion()))
                || version.getPayloadJson() == null || version.getMediaManifestJson() == null
                || !Objects.equals(version.getPayloadHash(), DigestUtil.sha256Hex(
                        version.getPayloadJson() + "\n" + version.getMediaManifestJson()))) {
            throw invalidOutcome();
        }
        var observations = receipts.selectList(Wrappers.<TbPublishReceipt>lambdaQuery()
                .eq(TbPublishReceipt::getWorkspaceId, workspaceId)
                .eq(TbPublishReceipt::getPublishAttemptId, attemptId)
                .eq(TbPublishReceipt::getReceiptType, DELIVERY_OBSERVATION)
                .last("LIMIT 2"));
        if (observations.size() != 1) {
            throw invalidOutcome();
        }
        var observation = observations.getFirst();
        if (!Objects.equals(observation.getDeleted(), 0)
                || !Objects.equals(observation.getPublishPackageId(), attempt.getPublishPackageId())
                || !Objects.equals(observation.getPlatformAccountId(), attempt.getPlatformAccountId())
                || !Objects.equals(observation.getPlatformKey(), target.getPlatformKey())
                || !Objects.equals(observation.getStatus(), attempt.getStatus())
                || !Objects.equals(observation.getExternalRefId(), attempt.getExternalRefId())
                || observation.getReceivedTime() == null) {
            throw invalidOutcome();
        }
        var command = commands.requireCommandRef(workspaceId, attempt.getCommandId());
        var job = jobs.findJobRef(attempt.getJobId());
        var grant = testGrants.historicalReference(actor, workspaceId, attempt.getTestGrantId());
        var intent = JsonPayloads.parseJson(command.requestJson());
        var input = job == null ? null : JsonPayloads.parseJson(job.inputJson());
        if (!Objects.equals(grant.platformAccountId(), attempt.getPlatformAccountId())
                || !Objects.equals(grant.operatorUserId(), attempt.getCreateUserId())
                || !Objects.equals(grant.platformKey(), target.getPlatformKey())
                || !Objects.equals(grant.sceneKey(), target.getSceneKey())
                || !Objects.equals(grant.sceneVersion(), version.getSceneVersion())
                || !Objects.equals(grant.ruleBundleId(), ruleBundleId)
                // 资格绑定规则的 CAS，冻结包的业务版本号已在上方单独核对。
                || !Objects.equals(grant.ruleVersion(), rule.version())
                || !Objects.equals(grant.ruleHash(), expectedRuleHash)
                || !Objects.equals(grant.adapterKey(), attempt.getAdapterKey())
                || !Objects.equals(grant.deliveryAction(), attempt.getActionType())
                || (attempt.getTestGrantEffectCheckedAtUtc() != null && attempt.getAdapterVersion() == null)
                || (attempt.getTestGrantEffectCheckedAtUtc() != null
                    && !grant.validUntil().isAfter(attempt.getTestGrantEffectCheckedAtUtc()))
                || !PublishCommandTypeEnum.PLAN_EXECUTE.getValue().equals(command.commandType())
                || !Objects.equals(command.operatorUserId(), attempt.getCreateUserId())
                || !Objects.equals(command.workspaceId(), workspaceId)
                || !Boolean.TRUE.equals(command.requiresConfirmation()) || command.confirmedTime() == null
                || job == null || !Objects.equals(job.workspaceId(), workspaceId)
                || !Objects.equals(job.commandId(), command.commandId())
                || !Objects.equals(job.userId(), command.operatorUserId())
                || !Objects.equals(job.accountId(), attempt.getPlatformAccountId())
                || !PublishJobTypeEnum.PLAN_TARGET_DELIVER.getValue().equals(job.type())
                || intent == null || input == null || !intent.path("targets").isArray()
                || intent.path("planId").asLong(-1) != plan.getId()
                || input.path("planId").asLong(-1) != plan.getId()
                || input.path("planTargetId").asLong(-1) != target.getId()
                || input.path("packageVersionId").asLong(-1) != version.getId()
                || input.path("claimId").asLong(-1) != attempt.getClaimId()
                || input.path("claimVersion").asLong(-1) != attempt.getClaimVersion()
                || !Objects.equals(input.path("payloadHash").asText(null), version.getPayloadHash())
                || !Objects.equals(input.path("actionType").asText(null), attempt.getActionType())
                || !Objects.equals(input.path("adapterKey").asText(null), attempt.getAdapterKey())
                || !Objects.equals(input.path("platformKey").asText(null), target.getPlatformKey())
                || !Objects.equals(optionalGrantId(input), attempt.getTestGrantId())) {
            throw invalidOutcome();
        }
        int selectedCount = 0;
        for (var selected : intent.path("targets")) {
            if (selected.path("targetId").asLong(-1) == target.getId()
                    && selected.path("packageVersionId").asLong(-1) == version.getId()
                    && Objects.equals(selected.path("payloadHash").asText(null), version.getPayloadHash())
                    && Objects.equals(selected.path("platformKey").asText(null), target.getPlatformKey())
                    && Objects.equals(optionalGrantId(selected), attempt.getTestGrantId())) {
                selectedCount++;
            }
        }
        if (selectedCount != 1) {
            throw invalidOutcome();
        }
        return new PublishControlledAttemptOutcomeDTO(workspaceId, command.operatorUserId(),
                attempt.getPlatformAccountId(), target.getPlatformKey(), target.getSceneKey(),
                ruleBundleId, version.getRuleHash(), version.getId(), version.getPayloadHash(),
                command.commandId(), job.jobId(), attempt.getId(), observation.getId(), attempt.getClaimId(),
                attempt.getClaimVersion(), attempt.getTestGrantId(), attempt.getAdapterKey(),
                attempt.getAdapterVersion(), attempt.getActionType(), attempt.getStatus(), attempt.getStep(),
                attempt.getTestGrantEffectCheckedAtUtc(), attempt.getStartedTime(), attempt.getFinishedTime());
    }

    private Long optionalGrantId(JsonNode node) {
        var value = node.get("testGrantId");
        return value == null || value.isNull() ? null
                : value.isIntegralNumber() && value.canConvertToLong() && value.longValue() > 0
                    ? value.longValue() : -1L;
    }

    private BusinessException invalid() {
        return new BusinessException(Code.PUBLISH_DELIVERY_EVIDENCE_INVALID,
                "发布事实不能作为当前规则的草稿回执核对依据");
    }

    private BusinessException invalidOutcome() {
        return new BusinessException(Code.PUBLISH_DELIVERY_EVIDENCE_INVALID,
                "该受控 Attempt 的冻结包、最终确认或失败/未知观察不匹配");
    }
}
