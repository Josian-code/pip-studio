package com.pip.studio.module.account.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformEvidenceTypeEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformIntegrationAssessment;
import com.pip.studio.module.account.entity.TbPlatformIntegrationSubmission;
import com.pip.studio.module.account.entity.TbPlatformRuleTransition;
import com.pip.studio.module.account.entity.TbPlatformRuleVerification;
import com.pip.studio.module.account.entity.TbPlatformValidationRun;
import com.pip.studio.module.account.mapper.TbPlatformEvidenceMapper;
import com.pip.studio.module.account.mapper.TbPlatformIntegrationAssessmentMapper;
import com.pip.studio.module.account.mapper.TbPlatformIntegrationSubmissionMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleBundleMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleReviewMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleTransitionMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleVerificationMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbPlatformValidationRunMapper;
import com.pip.studio.module.account.model.dto.PlatformIntegrationOpinionCountDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleVerificationDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleReviewAssessmentDTO;
import com.pip.studio.module.account.model.form.PlatformRuleVerificationForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.publish.model.dto.PublishDeliveryEvidenceDTO;
import com.pip.studio.module.publish.service.PublishDeliveryEvidenceQueryService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RULE_ACTIVATE;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW;
import static com.pip.studio.common.enums.PlatformRuleStatusEnum.DRAFT;
import static com.pip.studio.common.enums.PlatformRuleStatusEnum.IN_REVIEW;
import static com.pip.studio.common.enums.PlatformRuleStatusEnum.VALIDATED;

/** 独立核对原 CAS 证据并冻结验证决议；不修改场景生效指针或开放投递。 */
@Service
@RequiredArgsConstructor
public class PlatformRuleVerificationService {
    /** 正式签署需要逐一引用的材料范围。 */
    private static final Set<String> SCOPES = Set.of(
            "accountIdentity", "applicationAuthorization", "fieldsAndMedia",
            "failureOrUnknown", "workerDeployment");
    /** 原件独立意见仅支持明确确认，仍需签署人判断出处和适用范围。 */
    private static final String CORROBORATED = "corroborated";
    /** 原评审必须是独立建议。 */
    private static final String RECOMMEND_APPROVAL = "recommendApproval";
    /** 异常材料只允许引用受控异常观察。 */
    private static final String OUTCOME = "controlledAttemptOutcome";
    /** 成功草稿材料只允许引用受控成功观察。 */
    private static final String CONTROLLED_DRAFT_RECEIPT = "controlledDraftReceipt";
    /** 投稿受理必须与草稿证据隔离。 */
    private static final String CONTROLLED_SUBMISSION_RECEIPT = "controlledSubmissionReceipt";
    /** 本轮投稿验证仅开放测试协议，不代表真实平台资格。 */
    private static final String REVIEW_PLATFORM = "test_review";
    /** 本轮投稿适配器标识。 */
    private static final String REVIEW_ADAPTER = "test_review_adapter";
    /** 原评审的无副作用样例记录类型。 */
    private static final String OFFLINE = "offline";
    /** 验证时本版材料及官方资料的最大查阅年龄，单位天。 */
    private static final long MAX_EVIDENCE_AGE_DAYS = 30;
    /** 单次验证的最大有效期，单位天。 */
    private static final long MAX_VALIDITY_DAYS = 30;
    /** 短事务上限，单位秒。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;
    /** 原请求 UUID 格式。 */
    private static final Pattern REQUEST_ID = Pattern.compile(
            "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");

    private final AdminPermissionService permissions;
    private final WorkspaceService workspaces;
    private final TbPlatformSceneMapper scenes;
    private final TbPlatformRuleBundleMapper ruleRows;
    private final TbPlatformRuleReviewMapper reviewRows;
    private final TbPlatformRuleTransitionMapper transitions;
    private final TbPlatformRuleVerificationMapper verifications;
    private final TbPlatformEvidenceMapper evidenceRows;
    private final TbPlatformValidationRunMapper validationRows;
    private final TbPlatformIntegrationAssessmentMapper assessmentRows;
    private final TbPlatformIntegrationSubmissionMapper submissionRows;
    private final PlatformEvidenceArtifactService artifacts;
    private final PublishDeliveryEvidenceQueryService publishEvidence;
    private final Environment environment;
    private final PlatformRuleService rules;
    private final AuditLogService audit;
    private final Validator validator;
    private final ObjectMapper mapper;
    private final PlatformTransactionManager transactionManager;

    /**
     * 验证人复核五类材料的原件与原规则 CAS，签署带期限的验证事实并转入 validated；
     * 原件网络读回在数据库事务外，事务内重读其元数据与全部业务引用。
     *
     * @param actor 具有规则评审和批准职责、且独立于原参与者的管理员
     * @param form 原请求及五类逐项选择的受控材料
     * @return 永久可恢复的验证事实，不授予灰度或生产发送
     */
    public PlatformRuleVerificationDTO verify(CurrentUserIdentity actor, PlatformRuleVerificationForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_REVIEW, SOCIAL_PLATFORM_RULE_ACTIVATE);
        if (form == null || !validator.validate(form).isEmpty()
                || !SCOPES.equals(form.assessmentIds().keySet())
                || form.assessmentIds().values().stream().anyMatch(id -> id == null || id <= 0)
                || new HashSet<>(form.assessmentIds().values()).size() != SCOPES.size()
                || form.expectedRuleVersion() == Long.MAX_VALUE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(form.workspaceId(), actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        String inputHash = DigestUtil.sha256Hex(JsonPayloads.toJsonString(form));
        var previous = find(actor.userId(), form.requestId());
        if (previous != null) {
            return sameRequest(previous, form.workspaceId(), inputHash);
        }
        // 独立签署前再次读回原件并核对字节摘要，不在规则锁/数据库事务内等待 MinIO。
        for (Long assessmentId : form.assessmentIds().values()) {
            var assessment = assessmentRows.selectById(assessmentId);
            if (assessment == null || !Objects.equals(assessment.getWorkspaceId(), form.workspaceId())
                    || Objects.equals(assessment.getCreateUserId(), actor.userId())) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
            }
            byte[] bytes = artifacts.readVerified(actor, form.workspaceId(), assessment.getArtifactId());
            if (!DigestUtil.sha256Hex(bytes).equals(assessment.getArtifactSha256())) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
            }
        }
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setTimeout(TRANSACTION_TIMEOUT_SECONDS);
        return transaction.execute(status -> sign(actor, form, inputHash));
    }

    /**
     * 原签署人按请求键只读恢复永久验证记录；不能以重试延长有效期。
     *
     * @param actor 原签署人
     * @param workspaceId 原受控空间
     * @param requestId 原请求 UUID
     * @return 原验证记录
     */
    public PlatformRuleVerificationDTO byRequest(CurrentUserIdentity actor, Long workspaceId, String requestId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || requestId == null || !REQUEST_ID.matcher(requestId).matches()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        return ref(find(actor.userId(), requestId), workspaceId);
    }

    /**
     * 独立批准人按明确验证 ID 查阅有限期签署范围；不要求成为原签署人。
     *
     * @param actor 具有平台读取与原 Workspace 发布读取权的管理员
     * @param workspaceId 原受控空间
     * @param verificationId 原验证记录 ID
     * @return 原范围只读摘要，不能单凭读取结果激活
     */
    public PlatformRuleVerificationDTO byId(CurrentUserIdentity actor, Long workspaceId, Long verificationId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || verificationId == null || verificationId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        return ref(verifications.selectById(verificationId), workspaceId);
    }

    private PlatformRuleVerificationDTO sign(CurrentUserIdentity actor, PlatformRuleVerificationForm form,
            String inputHash) {
        var previous = find(actor.userId(), form.requestId());
        if (previous != null) {
            return sameRequest(previous, form.workspaceId(), inputHash);
        }
        var scene = scenes.lockBySceneKey(form.sceneKey());
        var locked = ruleRows.lockForGovernance(form.ruleBundleId());
        previous = find(actor.userId(), form.requestId());
        if (previous != null) {
            return sameRequest(previous, form.workspaceId(), inputHash);
        }
        if (scene == null || locked == null
                || !Objects.equals(scene.getVersion(), form.expectedSceneVersion())
                || !Objects.equals(locked.getSceneKey(), form.sceneKey())
                || !Objects.equals(locked.getVersion(), form.expectedRuleVersion())
                || !Objects.equals(locked.getRuleHash(), form.expectedRuleHash())
                || !IN_REVIEW.getValue().equals(locked.getStatus())
                || Boolean.TRUE.equals(scene.getEmergencyDisabled())
                || Objects.equals(locked.getCreateUserId(), actor.userId())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        var source = transitions.selectById(form.transitionId());
        if (source == null || !Objects.equals(source.getWorkspaceId(), form.workspaceId())
                || !Objects.equals(source.getSceneKey(), form.sceneKey())
                || !Objects.equals(source.getRuleBundleId(), form.ruleBundleId())
                || !Objects.equals(source.getSceneVersion(), scene.getVersion())
                || !Objects.equals(source.getRuleHash(), locked.getRuleHash())
                || !Objects.equals(source.getRuleVersionAfter(), locked.getVersion())
                || source.getRuleVersionBefore() == null
                || source.getRuleVersionAfter() != source.getRuleVersionBefore() + 1
                || !DRAFT.getValue().equals(source.getBeforeStatus())
                || !IN_REVIEW.getValue().equals(source.getAfterStatus())
                || source.getEditorUserId() == null
                || Objects.equals(source.getEditorUserId(), actor.userId())
                || Objects.equals(source.getCreateUserId(), actor.userId())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        var review = reviewRows.selectById(source.getReviewId());
        if (review == null || !Objects.equals(review.getWorkspaceId(), form.workspaceId())
                || !Objects.equals(review.getSceneKey(), form.sceneKey())
                || !Objects.equals(review.getRuleBundleId(), form.ruleBundleId())
                || !Objects.equals(review.getRuleHash(), locked.getRuleHash())
                || !Objects.equals(review.getRuleVersion(), source.getRuleVersionBefore())
                || !Objects.equals(review.getSceneVersion(), scene.getVersion())
                || !RECOMMEND_APPROVAL.equals(review.getDecision())
                || Objects.equals(review.getCreateUserId(), actor.userId())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        if (!completeReviewAssessment(review.getAssessmentJson())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "原评审仍有未解决的验证范围");
        }
        var rule = rules.rule(form.ruleBundleId());
        if (!Objects.equals(rule.version(), locked.getVersion())
                || !Objects.equals(rule.ruleHash(), locked.getRuleHash())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        String action = scene.getDeliveryAction();
        if (!"saveDraft".equals(action)
                && (!"submit".equals(action)
                    || !environment.acceptsProfiles(Profiles.of("test & !prod"))
                    || !REVIEW_PLATFORM.equals(scene.getPlatformKey())
                    || !REVIEW_ADAPTER.equals(rule.spec().adapterKey()))) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "该场景尚无正式验证链");
        }
        if ("saveDraft".equals(action) && form.providerStatusReceiptId() != null
                || "submit".equals(action)
                    && (form.providerStatusReceiptId() == null || form.providerStatusReceiptId() <= 0)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (!form.validUntilUtc().isAfter(now)
                || form.validUntilUtc().isAfter(now.plusDays(MAX_VALIDITY_DAYS))) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "验证截止时间必须在未来且不得超过有效期上限");
        }
        var official = evidenceRows.selectById(form.officialEvidenceId());
        if (official == null || !Objects.equals(official.getSceneKey(), form.sceneKey())
                || !Objects.equals(official.getRuleBundleId(), form.ruleBundleId())
                || !Objects.equals(official.getRuleHash(), locked.getRuleHash())
                || !PlatformEvidenceTypeEnum.OFFICIAL_DOCUMENT.getValue().equals(official.getSourceType())
                || official.getSourceReference() == null || official.getSourceReference().isBlank()
                || official.getConflicts() == null || !official.getConflicts().isBlank()
                || !fresh(official.getObservedAt(), now)
                || form.validUntilUtc().isAfter(official.getObservedAt().plusDays(MAX_EVIDENCE_AGE_DAYS))
                || !referencedEvidence(review.getEvidenceIdsJson(), form.officialEvidenceId())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "官方资料未被原评审引用或已过期");
        }
        TbPlatformValidationRun originalReceipt = validateOriginalRuns(
                review.getOfflineRunId(), review.getControlledReceiptRunId(),
                source, rule.spec().adapterKey(), rule.spec().minAdapterVersion(),
                rule.spec().maxAdapterVersion(), action, scene.getPlatformKey());
        var counts = assessmentRows.countCurrentOpinions(form.workspaceId(), form.sceneKey(),
                form.ruleBundleId(), locked.getRuleHash(), source.getRuleVersionBefore(), scene.getVersion());
        if (!uncontested(counts)) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "原 CAS 的材料范围存在缺口或相反意见");
        }
        Long accountId = null;
        String applicationHash = null;
        Integer adapterVersion = null;
        for (String scope : SCOPES) {
            var assessment = assessmentRows.selectById(form.assessmentIds().get(scope));
            var submission = assessment == null ? null : submissionRows.selectById(assessment.getSubmissionId());
            verifyMaterial(actor, form, source, rule.spec().adapterKey(),
                    rule.spec().minAdapterVersion(), rule.spec().maxAdapterVersion(),
                    scope, now, assessment, submission, action);
            if (accountId != null && (!Objects.equals(accountId, submission.getPlatformAccountId())
                    || !Objects.equals(applicationHash, submission.getApplicationHash())
                    || !Objects.equals(adapterVersion, submission.getAdapterVersion()))) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "材料不属于同一账号、应用和适配器版本");
            }
            accountId = submission.getPlatformAccountId();
            applicationHash = submission.getApplicationHash();
            adapterVersion = submission.getAdapterVersion();
            if (form.validUntilUtc().isAfter(submission.getObservedAtUtc().plusDays(MAX_EVIDENCE_AGE_DAYS))) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "联调材料有效期不足");
            }
        }
        if (!Objects.equals(originalReceipt.getPlatformAccountId(), accountId)
                || !Objects.equals(originalReceipt.getAdapterVersion(), adapterVersion)) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "原评审受控回执不属于本次验证账号或执行器");
        }
        if ("submit".equals(action)) {
            var status = publishEvidence.inspectSubmissionStatus(actor, form.workspaceId(),
                    originalReceipt.getAttemptId(), form.ruleBundleId(), form.expectedRuleHash());
            if (!Objects.equals(status.acceptedReceiptId(), originalReceipt.getReceiptId())
                    || !Objects.equals(status.providerReceiptId(), form.providerStatusReceiptId())
                    || !fresh(status.receivedTime(), now)
                    || form.validUntilUtc().isAfter(status.receivedTime().plusDays(MAX_EVIDENCE_AGE_DAYS))) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "投稿审核回执不是原受理的最新已认证公开结果");
            }
        }
        var saved = new TbPlatformRuleVerification();
        saved.setWorkspaceId(form.workspaceId());
        saved.setSceneKey(form.sceneKey());
        saved.setRuleBundleId(form.ruleBundleId());
        saved.setRuleHash(locked.getRuleHash());
        saved.setSourceRuleVersion(source.getRuleVersionBefore());
        saved.setSceneVersion(scene.getVersion());
        saved.setTransitionId(source.getId());
        saved.setReviewId(review.getId());
        saved.setOfficialEvidenceId(official.getId());
        saved.setAssessmentIdsJson(JsonPayloads.toJsonString(form.assessmentIds()));
        saved.setPlatformAccountId(accountId);
        saved.setApplicationHash(applicationHash);
        saved.setAdapterKey(rule.spec().adapterKey());
        saved.setAdapterVersion(adapterVersion);
        saved.setProviderStatusReceiptId(form.providerStatusReceiptId());
        saved.setVerifiedAtUtc(now);
        saved.setValidUntilUtc(form.validUntilUtc());
        saved.setScopeNote(form.scopeNote().strip());
        saved.setReason(form.reason().strip());
        saved.setRequestId(form.requestId());
        saved.setInputHash(inputHash);
        saved.setCreateUserId(actor.userId());
        try {
            if (verifications.insert(saved) != 1) {
                throw new BusinessException(Code.DB_EXCEPTION);
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.PLATFORM_REVIEW_CONFLICT, "验证请求或规则已有决议，请按原请求核对");
        }
        if (ruleRows.advanceGovernance(form.ruleBundleId(), form.sceneKey(), form.expectedRuleHash(),
                form.expectedRuleVersion(), actor.userId(), IN_REVIEW.getValue(), VALIDATED.getValue()) != 1) {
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
        event.setBeforeStatus(IN_REVIEW.getValue());
        event.setAfterStatus(VALIDATED.getValue());
        event.setReviewId(review.getId());
        event.setEditorUserId(source.getEditorUserId());
        event.setRequestId(form.requestId());
        event.setInputHash(inputHash);
        event.setReason(form.reason().strip());
        event.setCreateUserId(actor.userId());
        if (transitions.insert(event) != 1) {
            throw new BusinessException(Code.DB_EXCEPTION);
        }
        audit.recordSystemAction(actor.userId(), "platform_rule_verification", saved.getId(),
                "socialPlatform.rule.verify", IN_REVIEW.getValue(), VALIDATED.getValue(),
                "succeeded", String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("workspaceId", form.workspaceId()).put("sceneKey", form.sceneKey())
                        .put("ruleBundleId", form.ruleBundleId()).put("sourceTransitionId", source.getId())
                        .put("verificationId", saved.getId()).put("ruleHash", locked.getRuleHash())
                        .put("providerStatusReceiptId",
                                form.providerStatusReceiptId() == null ? 0L : form.providerStatusReceiptId())
                        .put("beforeVersion", form.expectedRuleVersion())
                        .put("afterVersion", event.getRuleVersionAfter())
                        .put("validUntilUtc", form.validUntilUtc().toString()));
        return ref(verifications.selectById(saved.getId()), form.workspaceId());
    }

    private TbPlatformValidationRun validateOriginalRuns(Long offlineId, Long receiptId, TbPlatformRuleTransition source,
            String adapterKey, int minVersion, int maxVersion, String action, String platformKey) {
        TbPlatformValidationRun offline = offlineId == null ? null : validationRows.selectById(offlineId);
        TbPlatformValidationRun receipt = receiptId == null ? null : validationRows.selectById(receiptId);
        if (!originalRun(offline, source, adapterKey, OFFLINE, null)
                || !Boolean.TRUE.equals(offline.getPassed())
                || offline.getAdapterVersion() == null
                || offline.getAdapterVersion() < minVersion || offline.getAdapterVersion() > maxVersion
                || !originalRun(receipt, source, adapterKey,
                        "submit".equals(action) ? CONTROLLED_SUBMISSION_RECEIPT : CONTROLLED_DRAFT_RECEIPT,
                        source.getWorkspaceId())
                || !Boolean.FALSE.equals(receipt.getPassed())
                || receipt.getTestGrantId() == null || receipt.getAttemptId() == null
                || receipt.getReceiptId() == null || receipt.getAdapterVersion() == null
                || receipt.getAdapterVersion() < minVersion || receipt.getAdapterVersion() > maxVersion) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "原离线检查或受控回执引用已失效");
        }
        try {
            var evidence = mapper.readValue(receipt.getResultJson(), PublishDeliveryEvidenceDTO.class);
            if (!Objects.equals(evidence.workspaceId(), source.getWorkspaceId())
                    || !Objects.equals(evidence.platformKey(), platformKey)
                    || !Objects.equals(evidence.sceneKey(), source.getSceneKey())
                    || !Objects.equals(evidence.ruleBundleId(), source.getRuleBundleId())
                    || !Objects.equals(evidence.ruleHash(), source.getRuleHash())
                    || !Objects.equals(evidence.packageVersionId(), receipt.getPackageVersionId())
                    || !Objects.equals(evidence.attemptId(), receipt.getAttemptId())
                    || !Objects.equals(evidence.receiptId(), receipt.getReceiptId())
                    || !Objects.equals(evidence.platformAccountId(), receipt.getPlatformAccountId())
                    || !Objects.equals(evidence.testGrantId(), receipt.getTestGrantId())
                    || !Objects.equals(evidence.adapterKey(), receipt.getAdapterKey())
                    || !Objects.equals(evidence.adapterVersion(), receipt.getAdapterVersion())
                    || !"submit".equals(action) && !"saveDraft".equals(action)
                    || !action.equals(evidence.deliveryAction())
                    || !("submit".equals(action) ? "accepted" : "draftSaved").equals(evidence.receiptType())
                    || evidence.receivedTime() == null || evidence.testGrantEffectCheckedAtUtc() == null) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
            }
        } catch (JsonProcessingException | NullPointerException exception) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        return receipt;
    }

    private boolean originalRun(TbPlatformValidationRun row, TbPlatformRuleTransition source,
            String adapterKey, String runType, Long workspaceId) {
        return row != null && Objects.equals(row.getWorkspaceId(), workspaceId)
                && Objects.equals(row.getSceneKey(), source.getSceneKey())
                && Objects.equals(row.getRuleBundleId(), source.getRuleBundleId())
                && Objects.equals(row.getRuleHash(), source.getRuleHash())
                && Objects.equals(row.getRuleVersion(), source.getRuleVersionBefore())
                && Objects.equals(row.getSceneVersion(), source.getSceneVersion())
                && Objects.equals(row.getAdapterKey(), adapterKey)
                && Objects.equals(row.getRunType(), runType);
    }

    private void verifyMaterial(CurrentUserIdentity actor, PlatformRuleVerificationForm form,
            TbPlatformRuleTransition source, String adapterKey, int minVersion, int maxVersion,
            String scope, LocalDateTime now, TbPlatformIntegrationAssessment assessment,
            TbPlatformIntegrationSubmission submission, String action) {
        if (assessment == null || submission == null
                || !Objects.equals(assessment.getWorkspaceId(), form.workspaceId())
                || !Objects.equals(assessment.getSceneKey(), form.sceneKey())
                || !Objects.equals(assessment.getRuleBundleId(), form.ruleBundleId())
                || !Objects.equals(assessment.getRuleHash(), form.expectedRuleHash())
                || !Objects.equals(assessment.getRuleVersion(), source.getRuleVersionBefore())
                || !Objects.equals(assessment.getSceneVersion(), form.expectedSceneVersion())
                || !Objects.equals(assessment.getScope(), scope)
                || !CORROBORATED.equals(assessment.getDecision())
                || Objects.equals(assessment.getCreateUserId(), actor.userId())
                || !Objects.equals(submission.getWorkspaceId(), form.workspaceId())
                || !Objects.equals(submission.getSceneKey(), form.sceneKey())
                || !Objects.equals(submission.getRuleBundleId(), form.ruleBundleId())
                || !Objects.equals(submission.getRuleHash(), form.expectedRuleHash())
                || !Objects.equals(submission.getRuleVersion(), source.getRuleVersionBefore())
                || !Objects.equals(submission.getSceneVersion(), form.expectedSceneVersion())
                || !Objects.equals(submission.getId(), assessment.getSubmissionId())
                || !Objects.equals(submission.getObservationRunId(), assessment.getObservationRunId())
                || !Objects.equals(submission.getAttemptId(), assessment.getAttemptId())
                || !Objects.equals(submission.getArtifactReference(), String.valueOf(assessment.getArtifactId()))
                || !Objects.equals(submission.getArtifactSha256(), assessment.getArtifactSha256())
                || !Objects.equals(submission.getAdapterKey(), adapterKey)
                || submission.getAdapterVersion() == null
                || submission.getAdapterVersion() < minVersion || submission.getAdapterVersion() > maxVersion
                || submission.getPlatformAccountId() == null
                || submission.getApplicationHash() == null
                || !submission.getApplicationHash().matches("[a-f0-9]{64}")
                || Objects.equals(submission.getCreateUserId(), actor.userId())
                || !fresh(submission.getObservedAtUtc(), now)
                || "failureOrUnknown".equals(scope) && !OUTCOME.equals(submission.getObservationType())
                || !"failureOrUnknown".equals(scope)
                        && !("submit".equals(action) ? CONTROLLED_SUBMISSION_RECEIPT : CONTROLLED_DRAFT_RECEIPT)
                            .equals(submission.getObservationType())
                || "workerDeployment".equals(scope) && !"serverWorker".equals(submission.getDeviceScope())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "材料范围与原受控账号/原件不一致");
        }
        var observed = validationRows.selectById(submission.getObservationRunId());
        if (!originalRun(observed, source, adapterKey, submission.getObservationType(), form.workspaceId())
                || !Objects.equals(observed.getAttemptId(), submission.getAttemptId())
                || !Objects.equals(observed.getPlatformAccountId(), submission.getPlatformAccountId())
                || !Objects.equals(observed.getTestGrantId(), submission.getTestGrantId())
                || !Objects.equals(observed.getAdapterVersion(), submission.getAdapterVersion())
                || observed.getReceiptId() == null || observed.getPackageVersionId() == null
                || observed.getResultJson() == null
                || !Boolean.FALSE.equals(observed.getPassed())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "原受控观察已失效");
        }
        try {
            String observedAction = OUTCOME.equals(observed.getRunType())
                    ? mapper.readValue(observed.getResultJson(),
                            com.pip.studio.module.publish.model.dto.PublishControlledAttemptOutcomeDTO.class)
                            .deliveryAction()
                    : mapper.readValue(observed.getResultJson(), PublishDeliveryEvidenceDTO.class).deliveryAction();
            if (!action.equals(observedAction)) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "联调材料交付动作与原规则不一致");
            }
        } catch (JsonProcessingException | NullPointerException exception) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
    }

    private boolean uncontested(List<PlatformIntegrationOpinionCountDTO> counts) {
        Set<String> matched = new HashSet<>();
        for (var count : counts) {
            if (!SCOPES.contains(count.getScope()) || !CORROBORATED.equals(count.getDecision())
                    || count.getSubmissionCount() == null || count.getSubmissionCount() <= 0) {
                return false;
            }
            matched.add(count.getScope());
        }
        return matched.containsAll(SCOPES);
    }

    private boolean referencedEvidence(String json, Long evidenceId) {
        try {
            List<Long> ids = mapper.readValue(json, new TypeReference<>() {});
            return ids != null && ids.contains(evidenceId);
        } catch (JsonProcessingException | NullPointerException exception) {
            return false;
        }
    }

    private boolean completeReviewAssessment(String json) {
        try {
            var assessment = mapper.readValue(json, PlatformRuleReviewAssessmentDTO.class);
            return assessment != null
                    && assessment.applicationScope() != null && !assessment.applicationScope().isBlank()
                    && assessment.mediaBoundary() != null && !assessment.mediaBoundary().isBlank()
                    && assessment.failureCases() != null && !assessment.failureCases().isBlank()
                    && assessment.deploymentCoverage() != null && !assessment.deploymentCoverage().isBlank()
                    && (assessment.openGaps() == null || assessment.openGaps().isBlank());
        } catch (JsonProcessingException | NullPointerException exception) {
            return false;
        }
    }

    private boolean fresh(LocalDateTime observed, LocalDateTime now) {
        return observed != null && !observed.isAfter(now)
                && !observed.isBefore(now.minusDays(MAX_EVIDENCE_AGE_DAYS));
    }

    private TbPlatformRuleVerification find(Long actorId, String requestId) {
        return verifications.selectOne(Wrappers.<TbPlatformRuleVerification>lambdaQuery()
                .eq(TbPlatformRuleVerification::getCreateUserId, actorId)
                .eq(TbPlatformRuleVerification::getRequestId, requestId));
    }

    private PlatformRuleVerificationDTO sameRequest(TbPlatformRuleVerification row,
            Long workspaceId, String inputHash) {
        if (!Objects.equals(row.getInputHash(), inputHash)) {
            throw new BusinessException(Code.PLATFORM_REVIEW_CONFLICT);
        }
        return ref(row, workspaceId);
    }

    private PlatformRuleVerificationDTO ref(TbPlatformRuleVerification row, Long workspaceId) {
        if (row == null || !Objects.equals(row.getWorkspaceId(), workspaceId)
                || row.getCreateTime() == null) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        try {
            Map<String, Long> ids = mapper.readValue(row.getAssessmentIdsJson(), new TypeReference<>() {});
            if (ids == null || !SCOPES.equals(ids.keySet())) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
            }
            return new PlatformRuleVerificationDTO(row.getId(), row.getRequestId(), row.getWorkspaceId(),
                    row.getSceneKey(), row.getRuleBundleId(), row.getRuleHash(),
                    row.getSourceRuleVersion(), row.getSceneVersion(), row.getTransitionId(),
                    row.getReviewId(), row.getOfficialEvidenceId(), Map.copyOf(ids),
                    row.getPlatformAccountId(), row.getApplicationHash(), row.getAdapterKey(),
                    row.getAdapterVersion(), row.getProviderStatusReceiptId(),
                    row.getVerifiedAtUtc(), row.getValidUntilUtc(),
                    row.getScopeNote(), row.getReason(),
                    row.getCreateUserId(), row.getCreateTime());
        } catch (JsonProcessingException | NullPointerException exception) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
    }
}
