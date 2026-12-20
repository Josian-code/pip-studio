package com.pip.studio.module.account.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformEvidenceTypeEnum;
import com.pip.studio.common.enums.PlatformRuleStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformEvidence;
import com.pip.studio.module.account.entity.TbPlatformRuleReview;
import com.pip.studio.module.account.entity.TbPlatformValidationRun;
import com.pip.studio.module.account.mapper.TbPlatformEvidenceMapper;
import com.pip.studio.module.account.mapper.TbPlatformIntegrationAssessmentMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleBundleMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleReviewMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbPlatformValidationRunMapper;
import com.pip.studio.module.account.model.dto.PlatformRuleOfflineCheckDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleGateSnapshotDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleReviewAssessmentDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleReviewDTO;
import com.pip.studio.module.account.model.form.PlatformRuleReviewForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.publish.model.dto.PublishDeliveryEvidenceDTO;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW;

/** 独立评审人的追加式意见台账；任何决定都不直接修改规则状态或开启投递。 */
@Service
@RequiredArgsConstructor
public class PlatformRuleReviewService {
    /** 材料不足，须补证据或修改规则后重新评审。 */
    private static final String NEEDS_EVIDENCE = "needsEvidence";
    /** 建议后续独立审批，不能替代正式验证记录或批准动作。 */
    private static final String RECOMMEND_APPROVAL = "recommendApproval";
    /** 离线合成检查记录类型。 */
    private static final String OFFLINE = "offline";
    /** 草稿场景的受控成功回执。 */
    private static final String CONTROLLED_DRAFT = "controlledDraftReceipt";
    /** 投稿场景的受控受理回执；不等于审核通过。 */
    private static final String CONTROLLED_SUBMISSION = "controlledSubmissionReceipt";
    /** 草稿保存动作。 */
    private static final String SAVE_DRAFT = "saveDraft";
    /** 投稿受理动作。 */
    private static final String SUBMIT = "submit";
    /** 草稿回执类型。 */
    private static final String DRAFT_SAVED = "draftSaved";
    /** 投稿受理回执类型。 */
    private static final String ACCEPTED = "accepted";
    /** 只读恢复保留标准 UUID 和历史少一段原键；新写入由Form严格校验标准UUID。 */
    private static final Pattern REQUEST_ID = Pattern.compile(
            "[a-f0-9]{8}(?:-[a-f0-9]{4}){2,3}-[a-f0-9]{12}");
    /** 评审记录单页上限。 */
    private static final int MAX_PAGE_SIZE = 50;
    /** 短事务超时，单位秒。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;
    /** 单规则只读取最后一条意见，旧推荐不能覆盖后来的补证据意见。 */
    private static final int LATEST_REVIEW_LIMIT = 1;
    /** 不可由人工评审说明自动证明的生产联调范围。 */
    private static final List<String> UNVERIFIED_SCOPES = List.of(
            "applicationAuthorization", "accountIdentity", "realMediaAndFields",
            "failureAndUnknownResult", "workerDeploymentCoverage", "independentFinalApproval",
            "canaryAndCompatibleRollback");

    private final AdminPermissionService permissions;
    private final WorkspaceService workspaces;
    private final TbPlatformSceneMapper scenes;
    private final PlatformRuleService rules;
    private final TbPlatformRuleBundleMapper ruleRows;
    private final TbPlatformEvidenceMapper evidenceRows;
    private final TbPlatformIntegrationAssessmentMapper integrationAssessments;
    private final TbPlatformValidationRunMapper validationRows;
    private final TbPlatformRuleReviewMapper reviews;
    private final SocialPlatformCatalogService catalog;
    private final PlatformConfigDependencyQueryService dependencies;
    private final AuditLogService audit;
    private final Validator validator;
    private final ObjectMapper mapper;

    /**
     * 追加规则版本的独立评审意见；推荐结论需要同版本材料和人工核验说明，但不授予生效资格。
     *
     * @param actor 显式拥有规则评审职责的非编辑者
     * @param form 原请求和各类独立证据引用
     * @return 可按原请求恢复的评审快照
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformRuleReviewDTO record(CurrentUserIdentity actor, PlatformRuleReviewForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_REVIEW);
        if (form == null || !validator.validate(form).isEmpty()
                || form.decision() == null
                || !List.of(NEEDS_EVIDENCE, RECOMMEND_APPROVAL).contains(form.decision())
                || form.evidenceIds() != null && (form.evidenceIds().size() != form.evidenceIds().stream().distinct().count())
                || form.offlineRunId() != null && form.offlineRunId() <= 0
                || form.controlledReceiptRunId() != null && form.controlledReceiptRunId() <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(form.workspaceId(), actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        String inputHash = DigestUtil.sha256Hex(JsonPayloads.toJsonString(form));
        var existing = find(actor.userId(), form.requestId());
        if (existing != null) {
            if (!Objects.equals(existing.getInputHash(), inputHash)) {
                throw new BusinessException(Code.PLATFORM_REVIEW_CONFLICT);
            }
            return ref(existing, form.workspaceId());
        }
        var scene = scenes.lockBySceneKey(form.sceneKey());
        var rule = rules.lockEvidenceRule(form.ruleBundleId());
        var author = ruleRows.selectById(form.ruleBundleId());
        if (scene == null || !Objects.equals(scene.getVersion(), form.expectedSceneVersion())
                || !Objects.equals(rule.sceneKey(), form.sceneKey())
                || !Objects.equals(rule.version(), form.expectedRuleVersion())
                || !Objects.equals(rule.ruleHash(), form.expectedRuleHash())
                || !PlatformRuleStatusEnum.DRAFT.getValue().equals(rule.status())
                || author == null || Objects.equals(author.getCreateUserId(), actor.userId())
                || Objects.equals(author.getUpdateUserId(), actor.userId())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        List<Long> evidenceIds = form.evidenceIds() == null ? List.of() : form.evidenceIds();
        boolean official = false;
        for (Long id : evidenceIds) {
            TbPlatformEvidence evidence = evidenceRows.selectById(id);
            if (evidence == null || !Objects.equals(evidence.getSceneKey(), rule.sceneKey())
                    || !Objects.equals(evidence.getRuleBundleId(), rule.ruleBundleId())
                    || !Objects.equals(evidence.getRuleHash(), rule.ruleHash())) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
            }
            official |= PlatformEvidenceTypeEnum.OFFICIAL_DOCUMENT.getValue().equals(evidence.getSourceType())
                    && evidence.getConflicts() != null && evidence.getConflicts().isBlank();
        }
        TbPlatformValidationRun offline = validation(form.offlineRunId(), rule.sceneKey(), rule.ruleBundleId(),
                rule.ruleHash(), rule.version(), scene.getVersion(), rule.spec().adapterKey(), OFFLINE, null);
        TbPlatformValidationRun receipt = form.controlledReceiptRunId() == null ? null
                : validation(form.controlledReceiptRunId(), rule.sceneKey(), rule.ruleBundleId(),
                        rule.ruleHash(), rule.version(), scene.getVersion(), rule.spec().adapterKey(),
                        receiptRunType(scene.getDeliveryAction()), form.workspaceId());
        if (RECOMMEND_APPROVAL.equals(form.decision())) {
            if (!official || offline == null || receipt == null || form.assessment() == null
                    || blank(form.assessment().applicationScope()) || blank(form.assessment().mediaBoundary())
                    || blank(form.assessment().failureCases()) || blank(form.assessment().deploymentCoverage())
                    || !blank(form.assessment().openGaps())
                    || Objects.equals(offline.getCreateUserId(), actor.userId())
                    || Objects.equals(receipt.getCreateUserId(), actor.userId())) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "推荐审批需要独立的同版本证据与完整人工核验");
            }
            verifyOffline(offline, rule.spec().adapterKey(),
                    rule.spec().minAdapterVersion(), rule.spec().maxAdapterVersion());
            verifyReceipt(receipt, scene.getPlatformKey(), rule.spec().adapterKey(),
                    rule.spec().minAdapterVersion(), rule.spec().maxAdapterVersion(), actor.userId(),
                    scene.getDeliveryAction());
        }
        TbPlatformRuleReview row = new TbPlatformRuleReview();
        row.setWorkspaceId(form.workspaceId());
        row.setSceneKey(rule.sceneKey());
        row.setRuleBundleId(rule.ruleBundleId());
        row.setRuleHash(rule.ruleHash());
        row.setRuleVersion(rule.version());
        row.setSceneVersion(scene.getVersion());
        row.setDecision(form.decision());
        row.setOfflineRunId(form.offlineRunId());
        row.setControlledReceiptRunId(form.controlledReceiptRunId());
        row.setEvidenceIdsJson(JsonPayloads.toJsonString(evidenceIds));
        row.setAssessmentJson(JsonPayloads.toJsonString(form.assessment()));
        row.setReason(form.reason().strip());
        row.setRequestId(form.requestId());
        row.setInputHash(inputHash);
        row.setCreateUserId(actor.userId());
        try {
            if (reviews.insert(row) != 1) {
                throw new BusinessException(Code.DB_EXCEPTION);
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.PLATFORM_REVIEW_CONFLICT, "原请求可能已提交，请按请求键回查");
        }
        audit.recordSystemAction(actor.userId(), "platform_rule_review", row.getId(),
                "socialPlatform.rule.recordReview", "missing", row.getDecision(), "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("workspaceId", row.getWorkspaceId()).put("sceneKey", row.getSceneKey())
                        .put("ruleBundleId", row.getRuleBundleId()).put("ruleHash", row.getRuleHash())
                        .put("requestId", row.getRequestId()).put("offlineRunId", row.getOfflineRunId())
                        .put("controlledReceiptRunId", row.getControlledReceiptRunId()));
        return ref(reviews.selectById(row.getId()), form.workspaceId());
    }

    /**
     * 原评审人按原请求键恢复记录，须同时拥有目标空间读取权。
     *
     * @param actor 当前认证管理员
     * @param workspaceId 原评审空间
     * @param requestId 原请求键
     * @return 已记录的评审意见
     */
    public PlatformRuleReviewDTO byRequest(CurrentUserIdentity actor, Long workspaceId, String requestId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || requestId == null || !REQUEST_ID.matcher(requestId).matches()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        return ref(find(actor.userId(), requestId), workspaceId);
    }

    /**
     * 物理分页读取指定空间和规则版本的评审历史；历史建议不会随当前规则改变而自动生效。
     *
     * @param actor 当前认证管理员
     * @param workspaceId 指定空间
     * @param sceneKey 场景键
     * @param ruleBundleId 规则版本 ID
     * @param page 从一开始的页码
     * @param size 每页记录数
     * @return 追加式记录与总数
     */
    public PageResponseVO<PlatformRuleReviewDTO> page(CurrentUserIdentity actor, Long workspaceId,
            String sceneKey, Long ruleBundleId, int page, int size) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || sceneKey == null || sceneKey.isBlank()
                || ruleBundleId == null || ruleBundleId <= 0 || page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        var result = reviews.selectPage(new Page<>(page, size), Wrappers.<TbPlatformRuleReview>lambdaQuery()
                .eq(TbPlatformRuleReview::getWorkspaceId, workspaceId)
                .eq(TbPlatformRuleReview::getSceneKey, sceneKey)
                .eq(TbPlatformRuleReview::getRuleBundleId, ruleBundleId)
                .orderByDesc(TbPlatformRuleReview::getId));
        return new PageResponseVO<>(result.getRecords().stream().map(row -> ref(row, workspaceId)).toList(),
                result.getTotal());
    }

    /**
     * 只读复核当前规则与最近评审的引用，并列出本实例声明及仍待人工验收范围。
     * 不登记验证、不做平台调用，也绝不生成生效资格。
     *
     * @param actor 有平台读取和目标空间发布读取权的管理员
     * @param workspaceId 明确的测试空间
     * @param sceneKey 场景键
     * @param ruleBundleId 规则版本 ID
     * @return 当前快照；并发编辑可能使响应立即过时，后续写动作仍须另行 CAS
     */
    public PlatformRuleGateSnapshotDTO gateSnapshot(CurrentUserIdentity actor, Long workspaceId,
            String sceneKey, Long ruleBundleId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || sceneKey == null || sceneKey.isBlank()
                || ruleBundleId == null || ruleBundleId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        var scene = catalog.scene(sceneKey);
        var rule = rules.rule(ruleBundleId);
        if (!Objects.equals(rule.sceneKey(), scene.sceneKey())) {
            throw new BusinessException(Code.PLATFORM_RULE_NOT_FOUND);
        }
        var local = dependencies.inspect(scene, rule.ruleBundleId(), rule.spec());
        boolean declared = local.platformIdentitySupported()
                && local.adapterVersion() != null
                && local.adapterVersion() >= rule.spec().minAdapterVersion()
                && local.adapterVersion() <= rule.spec().maxAdapterVersion()
                && local.missingCapabilities().isEmpty();
        var last = reviews.selectPage(new Page<>(1, LATEST_REVIEW_LIMIT),
                Wrappers.<TbPlatformRuleReview>lambdaQuery()
                        .eq(TbPlatformRuleReview::getWorkspaceId, workspaceId)
                        .eq(TbPlatformRuleReview::getSceneKey, sceneKey)
                        .eq(TbPlatformRuleReview::getRuleBundleId, ruleBundleId)
                        .orderByDesc(TbPlatformRuleReview::getId))
                .getRecords().stream().findFirst().orElse(null);
        var author = ruleRows.selectById(ruleBundleId);
        boolean current = last != null && RECOMMEND_APPROVAL.equals(last.getDecision())
                && Objects.equals(last.getSceneVersion(), scene.version())
                && Objects.equals(last.getRuleVersion(), rule.version())
                && Objects.equals(last.getRuleHash(), rule.ruleHash())
                && author != null
                && !Objects.equals(author.getCreateUserId(), last.getCreateUserId())
                && !Objects.equals(author.getUpdateUserId(), last.getCreateUserId())
                && PlatformRuleStatusEnum.DRAFT.getValue().equals(rule.status());
        boolean official = false;
        boolean offline = false;
        boolean draftReceipt = false;
        boolean submissionReceipt = false;
        boolean handoffReceipt = false;
        if (current) {
            var review = ref(last, workspaceId);
            var assessment = review.assessment();
            current = assessment != null && !blank(assessment.applicationScope())
                    && !blank(assessment.mediaBoundary()) && !blank(assessment.failureCases())
                    && !blank(assessment.deploymentCoverage()) && blank(assessment.openGaps());
        }
        if (current) {
            var review = ref(last, workspaceId);
            boolean validReferences = review.evidenceIds().size() <= 16 && !review.evidenceIds().isEmpty();
            for (Long id : review.evidenceIds()) {
                var evidence = id == null ? null : evidenceRows.selectById(id);
                validReferences &= evidence != null
                        && Objects.equals(evidence.getSceneKey(), sceneKey)
                        && Objects.equals(evidence.getRuleBundleId(), ruleBundleId)
                        && Objects.equals(evidence.getRuleHash(), rule.ruleHash());
                official |= evidence != null
                        && PlatformEvidenceTypeEnum.OFFICIAL_DOCUMENT.getValue().equals(evidence.getSourceType())
                        && evidence.getConflicts() != null && evidence.getConflicts().isBlank();
            }
            official &= validReferences;
            try {
                var offlineRow = validation(review.offlineRunId(), sceneKey, ruleBundleId, rule.ruleHash(),
                        rule.version(), scene.version(), rule.spec().adapterKey(), OFFLINE, null);
                if (offlineRow != null) {
                    verifyOffline(offlineRow, rule.spec().adapterKey(),
                            rule.spec().minAdapterVersion(), rule.spec().maxAdapterVersion());
                    offline = !Objects.equals(offlineRow.getCreateUserId(), last.getCreateUserId());
                }
            } catch (BusinessException exception) {
                // 历史引用失效时只返回缺口；GET 不改变或修复证据。
            }
            try {
                var receiptRow = validation(review.controlledReceiptRunId(), sceneKey, ruleBundleId,
                        rule.ruleHash(), rule.version(), scene.version(), rule.spec().adapterKey(),
                        receiptRunType(scene.deliveryAction()), workspaceId);
                if (receiptRow != null) {
                    verifyReceipt(receiptRow, scene.platformKey(), rule.spec().adapterKey(),
                            rule.spec().minAdapterVersion(), rule.spec().maxAdapterVersion(),
                            last.getCreateUserId(), scene.deliveryAction());
                    boolean linked = !Objects.equals(receiptRow.getCreateUserId(), last.getCreateUserId());
                    draftReceipt = linked && SAVE_DRAFT.equals(scene.deliveryAction());
                    submissionReceipt = linked && SUBMIT.equals(scene.deliveryAction());
                    handoffReceipt = linked && "handoff".equals(scene.deliveryAction());
                }
            } catch (BusinessException exception) {
                // 内部回执关联不是正式验证；无效引用不能被展示为通过。
            }
        }
        return new PlatformRuleGateSnapshotDTO(workspaceId, sceneKey, ruleBundleId, scene.version(),
                rule.version(), rule.ruleHash(), rule.status(), scene.currentRuleBundleId(),
                scene.disabled(), scene.emergencyDisabled(), last == null ? null : last.getId(),
                last == null ? null : last.getDecision(), current, official, offline, draftReceipt,
                submissionReceipt, handoffReceipt,
                declared, local.adapterVersion(), local.missingCapabilities().stream()
                        .map(reason -> reason.getValue()).toList(), UNVERIFIED_SCOPES,
                integrationAssessments.countCurrentOpinions(workspaceId, sceneKey, ruleBundleId,
                        rule.ruleHash(), rule.version(), scene.version()));
    }

    private TbPlatformRuleReview find(Long userId, String requestId) {
        return reviews.selectOne(Wrappers.<TbPlatformRuleReview>lambdaQuery()
                .eq(TbPlatformRuleReview::getCreateUserId, userId)
                .eq(TbPlatformRuleReview::getRequestId, requestId));
    }

    private TbPlatformValidationRun validation(Long id, String sceneKey, Long ruleId, String hash,
            Long ruleVersion, Long sceneVersion, String adapterKey, String type, Long workspaceId) {
        if (id == null) {
            return null;
        }
        var row = validationRows.selectById(id);
        if (row == null || !Objects.equals(row.getSceneKey(), sceneKey)
                || !Objects.equals(row.getRuleBundleId(), ruleId)
                || !Objects.equals(row.getRuleHash(), hash)
                || !Objects.equals(row.getRuleVersion(), ruleVersion)
                || !Objects.equals(row.getSceneVersion(), sceneVersion)
                || !Objects.equals(row.getAdapterKey(), adapterKey)
                || !Objects.equals(row.getRunType(), type)
                || !Objects.equals(row.getWorkspaceId(), workspaceId)) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        return row;
    }

    private void verifyOffline(TbPlatformValidationRun row, String adapterKey, int minVersion, int maxVersion) {
        try {
            var result = mapper.readValue(row.getResultJson(), PlatformRuleOfflineCheckDTO.class);
            if (!Boolean.TRUE.equals(row.getPassed()) || !result.passed() || !result.projectionChecked()
                    || !result.mediaChecked() || !result.platformIdentitySupported()
                    || !result.missingCapabilities().isEmpty()
                    || !Objects.equals(result.ruleHash(), row.getRuleHash())
                    || !Objects.equals(result.adapterVersion(), row.getAdapterVersion())
                    || row.getAdapterVersion() == null || row.getAdapterVersion() <= 0
                    || row.getAdapterVersion() < minVersion || row.getAdapterVersion() > maxVersion
                    || !Objects.equals(row.getAdapterKey(), adapterKey)) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
            }
        } catch (JsonProcessingException | NullPointerException exception) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
    }

    private void verifyReceipt(TbPlatformValidationRun row, String platformKey, String adapterKey,
            int minVersion, int maxVersion, Long reviewerId, String deliveryAction) {
        try {
            var result = mapper.readValue(row.getResultJson(), PublishDeliveryEvidenceDTO.class);
            if (!Boolean.FALSE.equals(row.getPassed()) || row.getTestGrantId() == null
                    || !Objects.equals(row.getAdapterKey(), adapterKey)
                    || !Objects.equals(result.platformKey(), platformKey)
                    || !Objects.equals(result.sceneKey(), row.getSceneKey())
                    || !Objects.equals(result.adapterKey(), adapterKey)
                    || !Objects.equals(result.ruleBundleId(), row.getRuleBundleId())
                    || !Objects.equals(result.ruleHash(), row.getRuleHash())
                    || !Objects.equals(result.workspaceId(), row.getWorkspaceId())
                    || Objects.equals(result.operatorUserId(), reviewerId)
                    || !Objects.equals(result.attemptId(), row.getAttemptId())
                    || !Objects.equals(result.receiptId(), row.getReceiptId())
                    || !Objects.equals(result.testGrantId(), row.getTestGrantId())
                    || !Objects.equals(result.adapterVersion(), row.getAdapterVersion())
                    || row.getAdapterVersion() == null || row.getAdapterVersion() <= 0
                    || row.getAdapterVersion() < minVersion || row.getAdapterVersion() > maxVersion
                    || result.grantCheckedAtUtc() == null || result.receivedTime() == null
                    || !deliveryAction.equals(result.deliveryAction())
                    || !receiptType(deliveryAction).equals(result.receiptType())) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
            }
        } catch (JsonProcessingException | NullPointerException exception) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
    }

    private String receiptRunType(String deliveryAction) {
        return switch (deliveryAction) {
            case SAVE_DRAFT -> CONTROLLED_DRAFT;
            case SUBMIT -> CONTROLLED_SUBMISSION;
            case "handoff" -> ControlledDelivery.HANDOFF_RUN;
            default -> throw new BusinessException(Code.PLATFORM_REVIEW_INVALID,
                    "该场景尚无受控回执评审链");
        };
    }

    private String receiptType(String deliveryAction) {
        return switch (deliveryAction) {
            case SAVE_DRAFT -> DRAFT_SAVED;
            case SUBMIT -> ACCEPTED;
            case "handoff" -> "handedOff";
            default -> throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        };
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private PlatformRuleReviewDTO ref(TbPlatformRuleReview row, Long workspaceId) {
        if (row == null || !Objects.equals(row.getWorkspaceId(), workspaceId)
                || row.getDecision() == null
                || !List.of(NEEDS_EVIDENCE, RECOMMEND_APPROVAL).contains(row.getDecision())
                || row.getCreateTime() == null) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        try {
            List<Long> ids = mapper.readValue(row.getEvidenceIdsJson(), new TypeReference<>() {});
            var assessment = mapper.readValue(row.getAssessmentJson(), PlatformRuleReviewAssessmentDTO.class);
            if (ids == null) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
            }
            return new PlatformRuleReviewDTO(row.getId(), row.getRequestId(), row.getWorkspaceId(),
                    row.getSceneKey(), row.getRuleBundleId(), row.getRuleHash(), row.getRuleVersion(),
                    row.getSceneVersion(), row.getDecision(), row.getOfflineRunId(),
                    row.getControlledReceiptRunId(), ids, assessment, row.getReason(),
                    row.getCreateUserId(), row.getCreateTime());
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
    }
}
