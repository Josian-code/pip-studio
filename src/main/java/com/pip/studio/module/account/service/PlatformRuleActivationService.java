package com.pip.studio.module.account.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformRuleStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformRuleBundle;
import com.pip.studio.module.account.entity.TbPlatformRuleCanary;
import com.pip.studio.module.account.entity.TbPlatformRuleTransition;
import com.pip.studio.module.account.entity.TbPlatformRuleVerification;
import com.pip.studio.module.account.entity.TbPlatformScene;
import com.pip.studio.module.account.mapper.TbPlatformRuleBundleMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleCanaryMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleReviewMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleTransitionMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleVerificationMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbPlatformValidationRunMapper;
import com.pip.studio.module.account.model.dto.PlatformRuleGovernanceResultDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleTransitionDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.form.PlatformRuleActivateForm;
import com.pip.studio.module.account.model.form.PlatformRuleRollbackForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.publish.service.PublishDeliveryEvidenceQueryService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RULE_ACTIVATE;
import static com.pip.studio.common.enums.PlatformRuleStatusEnum.ACTIVE;
import static com.pip.studio.common.enums.PlatformRuleStatusEnum.CANARY;
import static com.pip.studio.common.enums.PlatformRuleStatusEnum.RETIRED;
import static com.pip.studio.common.enums.PlatformRuleStatusEnum.VALIDATED;

/** 平台规则正式生效与兼容回滚 Owner；所有指针变更均在 CAS 事务中完成。 */
@Service
@RequiredArgsConstructor
public class PlatformRuleActivationService {
    /** 规则治理同步事务超时，单位秒。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;
    /** 单账号签署只能支撑测试平台的全局规则验证，不能开放真实平台全部账号。 */
    private static final String TEST_PLATFORM_PREFIX = "test_";

    private final AdminPermissionService permissions;
    private final WorkspaceService workspaces;
    private final TbPlatformSceneMapper scenes;
    private final TbPlatformRuleBundleMapper rules;
    private final TbPlatformRuleCanaryMapper canaries;
    private final TbPlatformRuleTransitionMapper transitions;
    private final TbPlatformRuleVerificationMapper verifications;
    private final TbPlatformRuleReviewMapper reviewRows;
    private final TbPlatformValidationRunMapper validationRows;
    private final PlatformRuleService ruleService;
    private final SocialPlatformCatalogService catalog;
    private final PlatformConfigDependencyQueryService dependencies;
    private final PlatformProductionApprovalService productionApprovals;
    private final PublishDeliveryEvidenceQueryService publishEvidence;
    private final Environment environment;
    private final AuditLogService audit;
    private final Validator validator;

    /**
     * 将独立验证通过的规则提升为当前生效规则；validated 可直接生效，canary 必须先有当前灰度指针。
     *
     * @param actor 具有平台读取和规则激活职责的管理员
     * @param form 当前场景、规则、验证记录与 CAS
     * @return 生效后的场景和追加式转移记录
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformRuleGovernanceResultDTO activate(CurrentUserIdentity actor, PlatformRuleActivateForm form) {
        requirePermission(actor);
        requireForm(form);
        String inputHash = DigestUtil.sha256Hex(JsonPayloads.toJsonString(form));
        var previous = request(actor.userId(), form.requestId());
        if (previous != null) {
            return replay(previous, inputHash, "activate");
        }

        TbPlatformScene scene = scenes.lockBySceneKey(form.sceneKey());
        previous = request(actor.userId(), form.requestId());
        if (previous != null) {
            return replay(previous, inputHash, "activate");
        }
        TbPlatformRuleBundle target = rules.lockForGovernance(form.ruleBundleId());
        checkTargetSnapshot(scene, target, form.expectedSceneVersion(), form.expectedRuleVersion(),
                form.expectedRuleHash());
        if (!VALIDATED.getValue().equals(target.getStatus()) && !CANARY.getValue().equals(target.getStatus())) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID, "只有 validated 或当前 canary 规则可以正式生效");
        }
        TbPlatformRuleVerification verification = validVerification(form.verificationId(), form.sceneKey(),
                form.ruleBundleId(), form.expectedRuleHash(), scene, target, actor, true);
        requireRelease(actor, form.productionApprovalId(), scene, target, verification);
        workspaces.requirePermission(verification.getWorkspaceId(), actor.userId(),
                WorkspacePermissionEnum.PUBLISH_READ);
        long targetVersionBefore = target.getVersion();
        Long targetEditorId = target.getUpdateUserId();
        String beforeStatus = target.getStatus();
        TbPlatformRuleCanary canary = canaries.activeForScene(form.sceneKey());
        Long expectedCanary = null;
        if (CANARY.getValue().equals(target.getStatus())) {
            if (canary == null || !Objects.equals(scene.getCanaryRuleBundleId(), target.getId())
                    || !Objects.equals(canary.getRuleBundleId(), target.getId())
                    || !Objects.equals(canary.getVerificationId(), verification.getId())
                    || !Objects.equals(canary.getSceneVersion(), verification.getSceneVersion())
                    || !Objects.equals(scene.getVersion(), canary.getSceneVersion())) {
                throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT, "灰度规则或灰度受众已变化，请刷新");
            }
            expectedCanary = target.getId();
        } else if (scene.getCanaryRuleBundleId() != null || canary != null) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT, "场景存在未收口的灰度规则，请先处理灰度");
        }

        TbPlatformRuleBundle previousCurrent = lockCurrent(scene, target.getId());
        if (previousCurrent != null) {
            transitionRule(previousCurrent, ACTIVE.getValue(), RETIRED, actor.userId());
        }
        transitionRule(target, beforeStatus, ACTIVE, actor.userId());
        if (scenes.switchCurrentRule(form.sceneKey(), form.expectedSceneVersion(),
                previousCurrent == null ? null : previousCurrent.getId(), expectedCanary, target.getId(),
                actor.userId()) != 1) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        if (canary != null) {
            if (!Objects.equals(canary.getRuleBundleId(), target.getId())
                    || canaries.markPromoted(canary.getId(), canary.getSceneKey(), canary.getRuleBundleId(),
                    canary.getVersion(), actor.userId()) != 1) {
                throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
            }
        }
        TbPlatformRuleTransition event = transition(actor, verification, target, form.requestId(), inputHash,
                beforeStatus, ACTIVE.getValue(), form.expectedSceneVersion(), targetVersionBefore,
                targetEditorId, form.reason());
        event.setProductionApprovalId(form.productionApprovalId());
        insertTransition(event);
        audit.recordSystemAction(actor.userId(), "platform_rule_bundle", target.getId(),
                "socialPlatform.rule.activate", beforeStatus, ACTIVE.getValue(), "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("sceneKey", form.sceneKey()).put("ruleBundleId", target.getId())
                        .put("previousRuleBundleId", previousCurrent == null ? 0L : previousCurrent.getId())
                        .put("verificationId", verification.getId()).put("requestId", form.requestId())
                        .put("reason", form.reason().strip()));
        return result("activate", event, catalog.scene(form.sceneKey()));
    }

    /**
     * 将明确指定的历史规则恢复为当前生效版本；目标必须是曾经完成验证且当前为 retired。
     *
     * @param actor 具有平台读取和规则激活职责的管理员
     * @param form 目标规则、当前指针、验证记录与 CAS
     * @return 回滚后的场景和追加式转移记录
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformRuleGovernanceResultDTO rollback(CurrentUserIdentity actor, PlatformRuleRollbackForm form) {
        requirePermission(actor);
        requireForm(form);
        String inputHash = DigestUtil.sha256Hex(JsonPayloads.toJsonString(form));
        var previous = request(actor.userId(), form.requestId());
        if (previous != null) {
            return replay(previous, inputHash, "rollback");
        }

        TbPlatformScene scene = scenes.lockBySceneKey(form.sceneKey());
        previous = request(actor.userId(), form.requestId());
        if (previous != null) {
            return replay(previous, inputHash, "rollback");
        }
        if (scene == null || !Objects.equals(scene.getVersion(), form.expectedSceneVersion())
                || !Objects.equals(scene.getCurrentRuleBundleId(), form.expectedCurrentRuleBundleId())
                || scene.getCurrentRuleBundleId().equals(form.targetRuleBundleId())
                || scene.getCanaryRuleBundleId() != null) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        TbPlatformRuleBundle target = rules.lockForGovernance(form.targetRuleBundleId());
        checkTargetSnapshot(scene, target, form.expectedSceneVersion(), form.expectedTargetRuleVersion(),
                form.expectedTargetRuleHash());
        if (!RETIRED.getValue().equals(target.getStatus())) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID, "回滚目标必须是已退役的历史规则");
        }
        TbPlatformRuleVerification verification = validVerification(form.verificationId(), form.sceneKey(),
                form.targetRuleBundleId(), form.expectedTargetRuleHash(), scene, target, actor, false);
        requireRelease(actor, form.productionApprovalId(), scene, target, verification);
        workspaces.requirePermission(verification.getWorkspaceId(), actor.userId(),
                WorkspacePermissionEnum.PUBLISH_READ);
        if (canaries.activeForScene(form.sceneKey()) != null) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT, "请先收口当前灰度");
        }
        TbPlatformRuleBundle current = rules.lockForGovernance(form.expectedCurrentRuleBundleId());
        if (current == null || !Objects.equals(current.getSceneKey(), form.sceneKey())
                || !ACTIVE.getValue().equals(current.getStatus())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT, "当前生效规则已变化，请刷新");
        }
        long targetVersionBefore = target.getVersion();
        Long targetEditorId = target.getUpdateUserId();
        transitionRule(current, ACTIVE.getValue(), RETIRED, actor.userId());
        transitionRule(target, RETIRED.getValue(), ACTIVE, actor.userId());
        if (scenes.switchCurrentRule(form.sceneKey(), form.expectedSceneVersion(), current.getId(), null,
                target.getId(), actor.userId()) != 1) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        TbPlatformRuleTransition event = transition(actor, verification, target, form.requestId(), inputHash,
                RETIRED.getValue(), ACTIVE.getValue(), form.expectedSceneVersion(), targetVersionBefore,
                targetEditorId, form.reason());
        event.setProductionApprovalId(form.productionApprovalId());
        insertTransition(event);
        audit.recordSystemAction(actor.userId(), "platform_rule_bundle", target.getId(),
                "socialPlatform.rule.rollback", RETIRED.getValue(), ACTIVE.getValue(), "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("sceneKey", form.sceneKey()).put("ruleBundleId", target.getId())
                        .put("previousRuleBundleId", current.getId()).put("verificationId", verification.getId())
                        .put("requestId", form.requestId()).put("reason", form.reason().strip()));
        return result("rollback", event, catalog.scene(form.sceneKey()));
    }

    /**
     * 原操作者按请求键回查治理结果，网络未知时不更换键重新提交。
     *
     * @param actor 原操作者
     * @param requestId 原治理请求 UUID
     * @return 当次转移和场景当前快照，场景可能已被后续操作改变
     */
    public PlatformRuleGovernanceResultDTO byRequest(CurrentUserIdentity actor, String requestId) {
        requirePermission(actor);
        if (requestId == null
                || !requestId.matches("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var event = request(actor.userId(), requestId);
        if (event == null || !ACTIVE.getValue().equals(event.getAfterStatus())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        return result(RETIRED.getValue().equals(event.getBeforeStatus()) ? "rollback" : "activate",
                event, catalog.scene(event.getSceneKey()));
    }

    private void requirePermission(CurrentUserIdentity actor) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_ACTIVATE);
    }

    private void requireForm(Object form) {
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private void checkTargetSnapshot(TbPlatformScene scene, TbPlatformRuleBundle target, Long sceneVersion,
            Long ruleVersion, String ruleHash) {
        if (scene == null || target == null || !Objects.equals(scene.getSceneKey(), target.getSceneKey())
                || !Objects.equals(scene.getVersion(), sceneVersion) || !Objects.equals(target.getVersion(), ruleVersion)
                || !Objects.equals(target.getRuleHash(), ruleHash) || ruleVersion == Long.MAX_VALUE) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        var checked = ruleService.rule(target.getId());
        if (!Objects.equals(checked.version(), ruleVersion) || !Objects.equals(checked.ruleHash(), ruleHash)) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID);
        }
        if (Boolean.TRUE.equals(scene.getEmergencyDisabled())) {
            throw new BusinessException(Code.PLATFORM_SCENE_EMERGENCY_DISABLED);
        }
    }

    private TbPlatformRuleVerification validVerification(Long verificationId, String sceneKey, Long ruleBundleId,
            String ruleHash, TbPlatformScene scene, TbPlatformRuleBundle target, CurrentUserIdentity actor,
            boolean requireCurrentSceneVersion) {
        TbPlatformRuleVerification row = verifications.selectById(verificationId);
        if (row == null || !Objects.equals(row.getSceneKey(), sceneKey)
                || !Objects.equals(row.getRuleBundleId(), ruleBundleId)
                || !Objects.equals(row.getRuleHash(), ruleHash)
                || requireCurrentSceneVersion && !Objects.equals(row.getSceneVersion(), scene.getVersion())
                || !Objects.equals(row.getAdapterKey(), target.getAdapterKey())
                || Objects.equals(row.getCreateUserId(), actor.userId())
                || Objects.equals(target.getCreateUserId(), actor.userId())
                || row.getValidUntilUtc() == null
                || !row.getValidUntilUtc().isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "验证记录不存在、已过期或不匹配");
        }
        var source = transitions.selectById(row.getTransitionId());
        var review = reviewRows.selectById(row.getReviewId());
        if (source == null || review == null
                || !Objects.equals(source.getWorkspaceId(), row.getWorkspaceId())
                || !Objects.equals(source.getSceneKey(), sceneKey)
                || !Objects.equals(source.getRuleBundleId(), ruleBundleId)
                || !Objects.equals(source.getRuleHash(), ruleHash)
                || !Objects.equals(source.getRuleVersionBefore(), row.getSourceRuleVersion())
                || !Objects.equals(source.getReviewId(), review.getId())
                || !Objects.equals(source.getSceneVersion(), row.getSceneVersion())
                || !Objects.equals(review.getWorkspaceId(), row.getWorkspaceId())
                || !Objects.equals(review.getSceneKey(), sceneKey)
                || !Objects.equals(review.getRuleBundleId(), ruleBundleId)
                || !Objects.equals(review.getRuleHash(), ruleHash)
                || !Objects.equals(review.getRuleVersion(), row.getSourceRuleVersion())
                || Objects.equals(source.getEditorUserId(), actor.userId())
                || Objects.equals(source.getCreateUserId(), actor.userId())
                || Objects.equals(review.getCreateUserId(), actor.userId())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "原验证、审核转移或评审身份不匹配");
        }
        var checked = ruleService.rule(ruleBundleId);
        var dependency = dependencies.inspect(catalog.scene(sceneKey), checked.ruleBundleId(), checked.spec());
        if (!dependency.platformIdentitySupported() || !dependency.missingCapabilities().isEmpty()
                || !Objects.equals(dependency.adapterVersion(), row.getAdapterVersion())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "规则适配器与原验证版本不兼容");
        }
        if ("submit".equals(scene.getDeliveryAction()) && ControlledDelivery.telegram(scene.getPlatformKey(), row.getAdapterKey())
                || "handoff".equals(scene.getDeliveryAction()) && ControlledDelivery.localHandoff(scene.getPlatformKey(), row.getAdapterKey())) {
            if (row.getProviderStatusReceiptId() != null) throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
            var receipt = validationRows.selectById(review.getControlledReceiptRunId());
            if (receipt == null || receipt.getAttemptId() == null || receipt.getReceiptId() == null
                    || !Objects.equals(row.getWorkspaceId(), receipt.getWorkspaceId())
                    || !ControlledDelivery.runType(scene.getDeliveryAction()).equals(receipt.getRunType())) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
            }
            var original = "handoff".equals(scene.getDeliveryAction())
                    ? publishEvidence.inspectHandoff(actor, row.getWorkspaceId(), receipt.getAttemptId(),
                        row.getRuleBundleId(), row.getRuleHash())
                    : publishEvidence.inspectSubmission(actor, row.getWorkspaceId(), receipt.getAttemptId(),
                        row.getRuleBundleId(), row.getRuleHash());
            if (!Objects.equals(original.receiptId(), receipt.getReceiptId())
                    || !Objects.equals(original.platformAccountId(), row.getPlatformAccountId())
                    || !Objects.equals(original.adapterVersion(), row.getAdapterVersion())) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
            }
        } else if ("submit".equals(scene.getDeliveryAction())) {
            // 投稿审核的最新 provider 事实必须由 publish Owner 再次核对。
            requireCurrentSubmissionStatus(actor, row);
        } else if (!"saveDraft".equals(scene.getDeliveryAction()) || row.getProviderStatusReceiptId() != null) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "交付动作不在原验证范围");
        }
        return row;
    }

    private void requireCurrentSubmissionStatus(CurrentUserIdentity actor, TbPlatformRuleVerification row) {
        if (row.getProviderStatusReceiptId() == null) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        // 原 Attempt 只通过原评审引用的受控回执读取，不接受客户端提供的审核状态。
        var review = reviewRows.selectById(row.getReviewId());
        var receipt = review == null ? null : validationRows.selectById(review.getControlledReceiptRunId());
        if (receipt == null || receipt.getAttemptId() == null || receipt.getReceiptId() == null
                || !Objects.equals(receipt.getWorkspaceId(), row.getWorkspaceId())
                || !Objects.equals(receipt.getRuleBundleId(), row.getRuleBundleId())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        var status = publishEvidence.inspectSubmissionStatus(actor, row.getWorkspaceId(),
                receipt.getAttemptId(), row.getRuleBundleId(), row.getRuleHash());
        if (!Objects.equals(status.acceptedReceiptId(), receipt.getReceiptId())
                || !Objects.equals(status.providerReceiptId(), row.getProviderStatusReceiptId())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "投稿审核状态已变化");
        }
    }

    private void requireRelease(CurrentUserIdentity actor, Long approvalId, TbPlatformScene scene,
            TbPlatformRuleBundle target, TbPlatformRuleVerification verification) {
        if (scene != null && !scene.getPlatformKey().startsWith(TEST_PLATFORM_PREFIX)) {
            productionApprovals.requireActivation(actor, approvalId, scene, target, verification);
            return;
        }
        if (scene == null || approvalId != null || !environment.acceptsProfiles(Profiles.of("test & !prod"))) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID,
                    "测试平台仅在独立测试环境激活；真实平台必须具有正式上线批准");
        }
    }

    private TbPlatformRuleBundle lockCurrent(TbPlatformScene scene, Long targetId) {
        if (scene.getCurrentRuleBundleId() == null) {
            return null;
        }
        if (Objects.equals(scene.getCurrentRuleBundleId(), targetId)) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT, "目标规则已经是当前生效版本");
        }
        TbPlatformRuleBundle row = rules.lockForGovernance(scene.getCurrentRuleBundleId());
        if (row == null || !Objects.equals(row.getSceneKey(), scene.getSceneKey())
                || !ACTIVE.getValue().equals(row.getStatus())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT, "当前生效规则事实不一致");
        }
        return row;
    }

    private void transitionRule(TbPlatformRuleBundle row, String before, PlatformRuleStatusEnum after,
            Long operatorId) {
        if (row.getVersion() == null || row.getVersion() == Long.MAX_VALUE
                || !Objects.equals(row.getStatus(), before)
                || rules.advanceGovernance(row.getId(), row.getSceneKey(), row.getRuleHash(), row.getVersion(),
                operatorId, before, after.getValue()) != 1) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        row.setStatus(after.getValue());
        row.setVersion(row.getVersion() + 1);
        row.setUpdateUserId(operatorId);
    }

    private TbPlatformRuleTransition transition(CurrentUserIdentity actor, TbPlatformRuleVerification verification,
            TbPlatformRuleBundle target, String requestId, String inputHash, String before, String after,
            long sceneVersion, long versionBefore, Long editorUserId, String reason) {
        TbPlatformRuleTransition event = new TbPlatformRuleTransition();
        event.setWorkspaceId(verification.getWorkspaceId());
        event.setSceneKey(target.getSceneKey());
        event.setRuleBundleId(target.getId());
        event.setRuleHash(target.getRuleHash());
        event.setSceneVersion(sceneVersion);
        event.setRuleVersionBefore(versionBefore);
        event.setRuleVersionAfter(versionBefore + 1);
        event.setBeforeStatus(before);
        event.setAfterStatus(after);
        event.setReviewId(verification.getReviewId());
        event.setEditorUserId(editorUserId);
        event.setRequestId(requestId);
        event.setInputHash(inputHash);
        event.setReason(reason.strip());
        event.setCreateUserId(actor.userId());
        return event;
    }

    private void insertTransition(TbPlatformRuleTransition event) {
        try {
            if (transitions.insert(event) != 1) {
                throw new BusinessException(Code.DB_EXCEPTION);
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT, "治理请求可能已完成，请按原请求键回查");
        }
    }

    private TbPlatformRuleTransition request(Long userId, String requestId) {
        return transitions.selectOne(Wrappers.<TbPlatformRuleTransition>lambdaQuery()
                .eq(TbPlatformRuleTransition::getCreateUserId, userId)
                .eq(TbPlatformRuleTransition::getRequestId, requestId));
    }

    private PlatformRuleGovernanceResultDTO replay(TbPlatformRuleTransition event, String inputHash, String action) {
        if (!Objects.equals(event.getInputHash(), inputHash)
                || !ACTIVE.getValue().equals(event.getAfterStatus())
                || ("rollback".equals(action) != RETIRED.getValue().equals(event.getBeforeStatus()))) {
            throw new BusinessException(Code.PLATFORM_REVIEW_CONFLICT);
        }
        return result(action, event, catalog.scene(event.getSceneKey()));
    }

    private PlatformRuleGovernanceResultDTO result(String action, TbPlatformRuleTransition event,
            PlatformSceneRefDTO scene) {
        return new PlatformRuleGovernanceResultDTO(action, new PlatformRuleTransitionDTO(event.getId(),
                event.getRequestId(), event.getWorkspaceId(), event.getSceneKey(), event.getRuleBundleId(),
                event.getRuleHash(), event.getSceneVersion(), event.getRuleVersionBefore(),
                event.getRuleVersionAfter(), event.getBeforeStatus(), event.getAfterStatus(), event.getReviewId(),
                event.getCreateUserId(), event.getCreateTime(), event.getProductionApprovalId()), scene);
    }
}
