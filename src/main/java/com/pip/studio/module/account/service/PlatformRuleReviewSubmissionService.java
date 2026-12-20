package com.pip.studio.module.account.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformRuleTransition;
import com.pip.studio.module.account.entity.TbPlatformScene;
import com.pip.studio.module.account.mapper.TbPlatformRuleBundleMapper;
import com.pip.studio.module.account.mapper.TbPlatformIntegrationAssessmentMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleReviewMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleTransitionMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.model.dto.PlatformIntegrationOpinionCountDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleGateSnapshotDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleReviewDossierDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleTransitionDTO;
import com.pip.studio.module.account.model.form.PlatformRuleReviewSubmissionForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_CONFIG_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.PlatformRuleStatusEnum.DRAFT;
import static com.pip.studio.common.enums.PlatformRuleStatusEnum.IN_REVIEW;

/** 冻结草稿并提交审核，保留原 CAS 证据关联；不批准验证、灰度或生产交付。 */
@Service
@RequiredArgsConstructor
public class PlatformRuleReviewSubmissionService {
    /** 进入审核前须有人独立核对的五个材料范围；意见不是平台事实。 */
    private static final Set<String> MATERIAL_SCOPES = Set.of(
            "accountIdentity", "applicationAuthorization", "fieldsAndMedia",
            "failureOrUnknown", "workerDeployment");
    /** 支持某份材料对单一范围申报的独立意见。 */
    private static final String CORROBORATED = "corroborated";
    /** 规则评审建议进入后续审批；该建议本身不授予生效资格。 */
    private static final String RECOMMEND_APPROVAL = "recommendApproval";
    /** 原请求 UUID 格式。 */
    private static final Pattern REQUEST_ID = Pattern.compile(
            "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");
    /** 同步规则治理事务超时，单位秒。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;

    private final AdminPermissionService permissions;
    private final WorkspaceService workspaces;
    private final TbPlatformSceneMapper scenes;
    private final TbPlatformRuleBundleMapper ruleRows;
    private final TbPlatformRuleReviewMapper reviewRows;
    private final TbPlatformIntegrationAssessmentMapper assessmentRows;
    private final TbPlatformRuleTransitionMapper transitions;
    private final PlatformRuleService rules;
    private final PlatformRuleReviewService reviews;
    private final AuditLogService audit;
    private final Validator validator;

    /**
     * 只有同空间、同规则 CAS 的独立建议及无矛盾的单范围材料意见可提交审核；
     * 更新规则 CAS 与追加原请求事件同事务，不修改场景指针或发布开关。
     *
     * @param actor 具有配置维护职责、原测试空间发布读取权的实际发起人
     * @param form 冻结身份、CAS、独立评审引用及原请求键
     * @return 进入审核中的追加式转移记录，不代表已验证
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformRuleTransitionDTO submit(CurrentUserIdentity actor, PlatformRuleReviewSubmissionForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT);
        if (form == null || !validator.validate(form).isEmpty()
                || form.expectedRuleVersion() == Long.MAX_VALUE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(form.workspaceId(), actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        String inputHash = DigestUtil.sha256Hex(JsonPayloads.toJsonString(form));
        var previous = find(actor.userId(), form.requestId());
        if (previous != null) {
            return sameRequest(previous, form.workspaceId(), inputHash);
        }
        var scene = scenes.lockBySceneKey(form.sceneKey());
        var locked = ruleRows.lockForGovernance(form.ruleBundleId());
        // 另一实例持锁期间可能已用相同原请求完成转移，先恢复而非当成版本冲突。
        previous = find(actor.userId(), form.requestId());
        if (previous != null) {
            return sameRequest(previous, form.workspaceId(), inputHash);
        }
        if (scene == null || locked == null
                || !Objects.equals(scene.getVersion(), form.expectedSceneVersion())
                || !Objects.equals(locked.getSceneKey(), form.sceneKey())
                || !Objects.equals(locked.getVersion(), form.expectedRuleVersion())
                || !Objects.equals(locked.getRuleHash(), form.expectedRuleHash())
                || !DRAFT.getValue().equals(locked.getStatus())
                || Boolean.TRUE.equals(scene.getEmergencyDisabled())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        var rule = rules.rule(form.ruleBundleId());
        if (!Objects.equals(rule.ruleHash(), form.expectedRuleHash())
                || !Objects.equals(rule.version(), form.expectedRuleVersion())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        var review = reviewRows.selectById(form.reviewId());
        if (review == null || !Objects.equals(review.getWorkspaceId(), form.workspaceId())
                || !Objects.equals(review.getSceneKey(), form.sceneKey())
                || !Objects.equals(review.getRuleBundleId(), form.ruleBundleId())
                || !Objects.equals(review.getSceneVersion(), form.expectedSceneVersion())
                || !Objects.equals(review.getRuleVersion(), form.expectedRuleVersion())
                || !Objects.equals(review.getRuleHash(), form.expectedRuleHash())
                || !RECOMMEND_APPROVAL.equals(review.getDecision())
                || Objects.equals(review.getCreateUserId(), actor.userId())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        PlatformRuleGateSnapshotDTO gate = reviews.gateSnapshot(actor, form.workspaceId(),
                form.sceneKey(), form.ruleBundleId());
        if (!Objects.equals(gate.latestReviewId(), form.reviewId())
                || !gate.reviewCurrent() || !gate.officialReferenceLinked()
                || !gate.offlineRunLinked()
                || !("saveDraft".equals(scene.getDeliveryAction()) && gate.controlledDraftReceiptLinked()
                    || "submit".equals(scene.getDeliveryAction()) && gate.controlledSubmissionReceiptLinked()
                    || "handoff".equals(scene.getDeliveryAction()) && gate.controlledHandoffReceiptLinked())
                || !gate.localAdapterDeclared() || !hasUncontestedMaterialOpinions(gate)) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "审核提交需要当前独立建议与无矛盾的逐范围材料意见");
        }
        if (ruleRows.submitForReview(form.ruleBundleId(), form.sceneKey(), form.expectedRuleHash(),
                form.expectedRuleVersion(), actor.userId(), DRAFT.getValue(), IN_REVIEW.getValue()) != 1) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        var event = new TbPlatformRuleTransition();
        event.setWorkspaceId(form.workspaceId());
        event.setSceneKey(form.sceneKey());
        event.setRuleBundleId(form.ruleBundleId());
        event.setRuleHash(form.expectedRuleHash());
        event.setSceneVersion(form.expectedSceneVersion());
        event.setRuleVersionBefore(form.expectedRuleVersion());
        event.setRuleVersionAfter(form.expectedRuleVersion() + 1);
        event.setBeforeStatus(DRAFT.getValue());
        event.setAfterStatus(IN_REVIEW.getValue());
        event.setReviewId(form.reviewId());
        event.setEditorUserId(locked.getUpdateUserId() == null
                ? locked.getCreateUserId() : locked.getUpdateUserId());
        event.setRequestId(form.requestId());
        event.setInputHash(inputHash);
        event.setReason(form.reason().strip());
        event.setCreateUserId(actor.userId());
        try {
            if (transitions.insert(event) != 1) {
                throw new BusinessException(Code.DB_EXCEPTION);
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.PLATFORM_REVIEW_CONFLICT,
                    "规则审核原请求可能已提交，请按原请求键回查");
        }
        audit.recordSystemAction(actor.userId(), "platform_rule_transition", event.getId(),
                "socialPlatform.rule.submitForReview", DRAFT.getValue(), IN_REVIEW.getValue(),
                "succeeded", String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("workspaceId", form.workspaceId()).put("sceneKey", form.sceneKey())
                        .put("ruleBundleId", form.ruleBundleId()).put("ruleHash", form.expectedRuleHash())
                        .put("reviewId", form.reviewId()).put("requestId", form.requestId())
                        .put("beforeVersion", form.expectedRuleVersion())
                        .put("afterVersion", event.getRuleVersionAfter()));
        return ref(transitions.selectById(event.getId()), form.workspaceId());
    }

    /**
     * 发起人按永久原请求键只读恢复审核中转移，不重新改变规则状态。
     *
     * @param actor 原发起人
     * @param workspaceId 原测试空间
     * @param requestId 原请求 UUID
     * @return 原转移记录
     */
    public PlatformRuleTransitionDTO byRequest(CurrentUserIdentity actor, Long workspaceId, String requestId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || requestId == null || !REQUEST_ID.matcher(requestId).matches()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        return ref(find(actor.userId(), requestId), workspaceId);
    }

    /**
     * 只读追溯提交审核时冻结的原评审和原 CAS 材料数量；不把新 CAS 当作已验证事实。
     *
     * @param actor 具有平台读取与原测试空间发布读取权的管理员
     * @param workspaceId 受控联调空间
     * @param sceneKey 原场景键
     * @param ruleBundleId 原规则 ID
     * @return 原证据索引及当前版本对照，不授予审批或发送资格
     */
    public PlatformRuleReviewDossierDTO dossier(CurrentUserIdentity actor, Long workspaceId,
            String sceneKey, Long ruleBundleId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || sceneKey == null || sceneKey.isBlank()
                || ruleBundleId == null || ruleBundleId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        var event = transitions.selectOne(Wrappers.<TbPlatformRuleTransition>lambdaQuery()
                .eq(TbPlatformRuleTransition::getWorkspaceId, workspaceId)
                .eq(TbPlatformRuleTransition::getSceneKey, sceneKey)
                .eq(TbPlatformRuleTransition::getRuleBundleId, ruleBundleId)
                .eq(TbPlatformRuleTransition::getAfterStatus, IN_REVIEW.getValue()));
        var frozen = ref(event, workspaceId);
        var review = reviewRows.selectById(frozen.reviewId());
        boolean linked = review != null
                && Objects.equals(review.getWorkspaceId(), workspaceId)
                && Objects.equals(review.getSceneKey(), sceneKey)
                && Objects.equals(review.getRuleBundleId(), ruleBundleId)
                && Objects.equals(review.getRuleHash(), frozen.ruleHash())
                && Objects.equals(review.getRuleVersion(), frozen.ruleVersionBefore())
                && Objects.equals(review.getSceneVersion(), frozen.sceneVersion())
                && RECOMMEND_APPROVAL.equals(review.getDecision())
                && !Objects.equals(review.getCreateUserId(), frozen.operatorUserId());
        var scene = scenes.selectOne(Wrappers.<TbPlatformScene>lambdaQuery()
                .eq(TbPlatformScene::getSceneKey, sceneKey));
        var rule = ruleRows.selectById(ruleBundleId);
        boolean matches = scene != null && rule != null
                && Objects.equals(scene.getVersion(), frozen.sceneVersion())
                && Objects.equals(rule.getSceneKey(), sceneKey)
                && Objects.equals(rule.getRuleHash(), frozen.ruleHash())
                && Objects.equals(rule.getVersion(), frozen.ruleVersionAfter())
                && IN_REVIEW.getValue().equals(rule.getStatus());
        return new PlatformRuleReviewDossierDTO(frozen, rule == null ? null : rule.getStatus(),
                rule == null ? null : rule.getVersion(), scene == null ? null : scene.getVersion(),
                linked, matches, assessmentRows.countCurrentOpinions(workspaceId, sceneKey,
                        ruleBundleId, frozen.ruleHash(), frozen.ruleVersionBefore(), frozen.sceneVersion()));
    }

    private boolean hasUncontestedMaterialOpinions(PlatformRuleGateSnapshotDTO gate) {
        Set<String> supported = new HashSet<>();
        for (PlatformIntegrationOpinionCountDTO opinion : gate.materialOpinionCounts()) {
            if (!MATERIAL_SCOPES.contains(opinion.getScope()) || opinion.getSubmissionCount() == null
                    || opinion.getSubmissionCount() <= 0 || !CORROBORATED.equals(opinion.getDecision())) {
                return false;
            }
            supported.add(opinion.getScope());
        }
        return supported.containsAll(MATERIAL_SCOPES);
    }

    private TbPlatformRuleTransition find(Long actorId, String requestId) {
        return transitions.selectOne(Wrappers.<TbPlatformRuleTransition>lambdaQuery()
                .eq(TbPlatformRuleTransition::getCreateUserId, actorId)
                .eq(TbPlatformRuleTransition::getRequestId, requestId));
    }

    private PlatformRuleTransitionDTO sameRequest(TbPlatformRuleTransition row, Long workspaceId, String hash) {
        if (!Objects.equals(row.getInputHash(), hash)) {
            throw new BusinessException(Code.PLATFORM_REVIEW_CONFLICT);
        }
        return ref(row, workspaceId);
    }

    private PlatformRuleTransitionDTO ref(TbPlatformRuleTransition row, Long workspaceId) {
        if (row == null || !Objects.equals(row.getWorkspaceId(), workspaceId)
                || !DRAFT.getValue().equals(row.getBeforeStatus())
                || !IN_REVIEW.getValue().equals(row.getAfterStatus())
                || row.getRuleVersionBefore() == null || row.getRuleVersionAfter() == null
                || row.getRuleVersionAfter() != row.getRuleVersionBefore() + 1
                || row.getCreateTime() == null) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        return new PlatformRuleTransitionDTO(row.getId(), row.getRequestId(), row.getWorkspaceId(),
                row.getSceneKey(), row.getRuleBundleId(), row.getRuleHash(), row.getSceneVersion(),
                row.getRuleVersionBefore(), row.getRuleVersionAfter(), row.getBeforeStatus(),
                row.getAfterStatus(), row.getReviewId(), row.getCreateUserId(), row.getCreateTime(),
                row.getProductionApprovalId());
    }
}
