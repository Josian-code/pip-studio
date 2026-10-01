package com.pip.studio.module.account.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformIntegrationAssessment;
import com.pip.studio.module.account.entity.TbPlatformIntegrationSubmission;
import com.pip.studio.module.account.entity.TbPlatformValidationRun;
import com.pip.studio.module.account.mapper.TbPlatformIntegrationAssessmentMapper;
import com.pip.studio.module.account.mapper.TbPlatformIntegrationSubmissionMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleBundleMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbPlatformValidationRunMapper;
import com.pip.studio.module.account.model.dto.PlatformIntegrationAssessmentDTO;
import com.pip.studio.module.account.model.form.PlatformIntegrationAssessmentForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.publish.model.dto.PublishControlledAttemptOutcomeDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryEvidenceDTO;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW;

/** 独立评审人逐份核对联调材料；本服务不提供规则状态迁移或生产批准。 */
@Service
@RequiredArgsConstructor
public class PlatformIntegrationAssessmentService {
    /** 可选择的材料核对范围；每条意见只覆盖一个范围。 */
    private static final Set<String> SCOPES = Set.of(
            "accountIdentity", "applicationAuthorization", "fieldsAndMedia",
            "failureOrUnknown", "workerDeployment");
    /** 人工核对结论，仅针对当前原件的证据力。 */
    private static final Set<String> DECISIONS = Set.of("corroborated", "contradicted", "inconclusive");
    /** 受控内部成功草稿观察类型。 */
    private static final String DRAFT = "controlledDraftReceipt";
    /** 受控投稿受理观察类型。 */
    private static final String SUBMISSION = "controlledSubmissionReceipt";
    /** 受控内部失败或未知观察类型。 */
    private static final String OUTCOME = "controlledAttemptOutcome";
    /** 只读恢复接受标准 UUID 及历史少一段的原键；不修改原请求身份或摘要。 */
    private static final Pattern REQUEST_ID = Pattern.compile(
            "[a-f0-9]{8}(?:-[a-f0-9]{4}){2,3}-[a-f0-9]{12}");
    /** 单页最多返回的独立意见数。 */
    private static final int MAX_PAGE_SIZE = 50;
    /** 数据库评审短事务超时，单位秒。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;

    private final AdminPermissionService permissions;
    private final WorkspaceService workspaces;
    private final TbPlatformIntegrationSubmissionMapper submissions;
    private final TbPlatformIntegrationAssessmentMapper assessments;
    private final TbPlatformValidationRunMapper observations;
    private final TbPlatformSceneMapper scenes;
    private final TbPlatformRuleBundleMapper ruleRows;
    private final PlatformRuleService rules;
    private final PlatformEvidenceArtifactService artifacts;
    private final AuditLogService audit;
    private final Validator validator;
    private final ObjectMapper mapper;
    private final PlatformTransactionManager transactionManager;

    /**
     * 核对指定原件摘要后，追加与原规则、受控 Attempt 绑定的独立意见；不授予上线资格。
     * 原件网络读回发生在数据库短事务外，仍须管理员实际阅览原件内容并作人工判断。
     *
     * @param actor 具有规则评审和原 Workspace 发布读取权的独立管理员
     * @param form 原请求、规则 CAS、核对范围及判断
     * @return 永久追加的脱敏核对意见
     */
    public PlatformIntegrationAssessmentDTO assess(CurrentUserIdentity actor, PlatformIntegrationAssessmentForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_REVIEW);
        if (form == null || !validator.validate(form).isEmpty()
                || !SCOPES.contains(form.scope()) || !DECISIONS.contains(form.decision())) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(form.workspaceId(), actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        String inputHash = DigestUtil.sha256Hex(JsonPayloads.toJsonString(form));
        var existing = find(actor.userId(), form.requestId());
        if (existing != null) {
            return sameRequest(existing, form.workspaceId(), inputHash);
        }
        var submission = submissions.selectById(form.submissionId());
        if (submission == null || !Objects.equals(submission.getWorkspaceId(), form.workspaceId())
                || Objects.equals(submission.getCreateUserId(), actor.userId())
                || !Objects.equals(submission.getRuleHash(), form.expectedRuleHash())
                || !Objects.equals(submission.getRuleVersion(), form.expectedRuleVersion())
                || !Objects.equals(submission.getSceneVersion(), form.expectedSceneVersion())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        Long artifactId = artifactId(submission.getArtifactReference());
        artifacts.reviewReference(actor, form.workspaceId(), artifactId,
                submission.getCreateUserId(), submission.getArtifactSha256());
        // 下载接口和这里都按 Workspace、评审权校验，读回内容并重新计算 SHA-256。
        byte[] bytes = artifacts.readVerified(actor, form.workspaceId(), artifactId);
        if (!DigestUtil.sha256Hex(bytes).equals(submission.getArtifactSha256())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setTimeout(TRANSACTION_TIMEOUT_SECONDS);
        return transaction.execute(status -> record(actor, form, inputHash, artifactId));
    }

    /**
     * 由原评审人按请求键恢复意见；不重新读取原件或作出第二次判断。
     *
     * @param actor 原评审人
     * @param workspaceId 测试空间
     * @param requestId 原请求键
     * @return 原意见
     */
    public PlatformIntegrationAssessmentDTO byRequest(CurrentUserIdentity actor, Long workspaceId, String requestId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_REVIEW);
        if (workspaceId == null || workspaceId <= 0 || requestId == null || !REQUEST_ID.matcher(requestId).matches()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        return ref(find(actor.userId(), requestId), workspaceId);
    }

    /**
     * 只读分页指定 Workspace、场景及规则的独立材料意见；历史意见不会自动迁移到新规则。
     *
     * @param actor 具平台规则评审权的管理员
     * @param workspaceId 测试空间
     * @param sceneKey 平台场景
     * @param ruleBundleId 明确规则版本
     * @param page 一起始页码
     * @param size 单页数量
     * @return 有界、脱敏的意见历史
     */
    public PageResponseVO<PlatformIntegrationAssessmentDTO> page(CurrentUserIdentity actor,
            Long workspaceId, String sceneKey, Long ruleBundleId, int page, int size) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_REVIEW);
        if (workspaceId == null || workspaceId <= 0 || sceneKey == null || sceneKey.isBlank()
                || ruleBundleId == null || ruleBundleId <= 0 || page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        var result = assessments.selectPage(new Page<>(page, size),
                Wrappers.<TbPlatformIntegrationAssessment>lambdaQuery()
                        .eq(TbPlatformIntegrationAssessment::getWorkspaceId, workspaceId)
                        .eq(TbPlatformIntegrationAssessment::getSceneKey, sceneKey)
                        .eq(TbPlatformIntegrationAssessment::getRuleBundleId, ruleBundleId)
                        .orderByDesc(TbPlatformIntegrationAssessment::getId));
        return new PageResponseVO<>(result.getRecords().stream().map(row -> ref(row, workspaceId)).toList(),
                result.getTotal());
    }

    private PlatformIntegrationAssessmentDTO record(CurrentUserIdentity actor,
            PlatformIntegrationAssessmentForm form, String inputHash, Long artifactId) {
        var existing = find(actor.userId(), form.requestId());
        if (existing != null) {
            return sameRequest(existing, form.workspaceId(), inputHash);
        }
        var submission = submissions.selectById(form.submissionId());
        if (submission == null) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        var scene = scenes.lockBySceneKey(submission.getSceneKey());
        var rule = rules.lockEvidenceRule(submission.getRuleBundleId());
        var author = ruleRows.selectById(submission.getRuleBundleId());
        if (scene == null || author == null
                || !Objects.equals(submission.getWorkspaceId(), form.workspaceId())
                || !Objects.equals(scene.getVersion(), form.expectedSceneVersion())
                || !Objects.equals(scene.getSceneKey(), rule.sceneKey())
                || !Objects.equals(submission.getSceneVersion(), scene.getVersion())
                || !Objects.equals(submission.getRuleVersion(), rule.version())
                || !Objects.equals(submission.getRuleHash(), rule.ruleHash())
                || !Objects.equals(rule.version(), form.expectedRuleVersion())
                || !Objects.equals(rule.ruleHash(), form.expectedRuleHash())
                || !Objects.equals(submission.getAdapterKey(), rule.spec().adapterKey())
                || !Objects.equals(submission.getArtifactReference(), String.valueOf(artifactId))
                || Objects.equals(submission.getCreateUserId(), actor.userId())
                || Objects.equals(author.getCreateUserId(), actor.userId())
                || Objects.equals(author.getUpdateUserId(), actor.userId())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        var observed = observations.selectById(submission.getObservationRunId());
        String action = scene.getDeliveryAction();
        String successType = "submit".equals(action) ? SUBMISSION : DRAFT;
        if (!Set.of("saveDraft", "submit").contains(action)
                || observed == null || !Set.of(successType, OUTCOME).contains(observed.getRunType())
                || !Boolean.FALSE.equals(observed.getPassed())
                || !Objects.equals(observed.getRunType(), submission.getObservationType())
                || !Objects.equals(observed.getWorkspaceId(), form.workspaceId())
                || !Objects.equals(observed.getSceneKey(), scene.getSceneKey())
                || !Objects.equals(observed.getRuleBundleId(), rule.ruleBundleId())
                || !Objects.equals(observed.getRuleHash(), rule.ruleHash())
                || !Objects.equals(observed.getRuleVersion(), rule.version())
                || !Objects.equals(observed.getSceneVersion(), scene.getVersion())
                || !Objects.equals(observed.getAttemptId(), submission.getAttemptId())
                || !Objects.equals(observed.getPlatformAccountId(), submission.getPlatformAccountId())
                || !Objects.equals(observed.getTestGrantId(), submission.getTestGrantId())
                || !Objects.equals(observed.getAdapterKey(), submission.getAdapterKey())
                || !Objects.equals(observed.getAdapterVersion(), submission.getAdapterVersion())
                || observed.getReceiptId() == null || observed.getPackageVersionId() == null
                || "failureOrUnknown".equals(form.scope()) && !OUTCOME.equals(observed.getRunType())
                || !"failureOrUnknown".equals(form.scope()) && !successType.equals(observed.getRunType())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        Long operatorId = operatorId(observed, action);
        if (operatorId == null || operatorId <= 0 || Objects.equals(operatorId, actor.userId())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        var row = new TbPlatformIntegrationAssessment();
        row.setWorkspaceId(form.workspaceId());
        row.setSceneKey(scene.getSceneKey());
        row.setRuleBundleId(rule.ruleBundleId());
        row.setRuleHash(rule.ruleHash());
        row.setRuleVersion(rule.version());
        row.setSceneVersion(scene.getVersion());
        row.setSubmissionId(submission.getId());
        row.setObservationRunId(observed.getId());
        row.setAttemptId(observed.getAttemptId());
        row.setArtifactId(artifactId);
        row.setArtifactSha256(submission.getArtifactSha256());
        row.setScope(form.scope());
        row.setDecision(form.decision());
        row.setReason(form.reason().strip());
        row.setRequestId(form.requestId());
        row.setInputHash(inputHash);
        row.setCreateUserId(actor.userId());
        try {
            if (assessments.insert(row) != 1) {
                throw new BusinessException(Code.DB_EXCEPTION);
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.PLATFORM_REVIEW_CONFLICT, "评审原请求可能已提交，请按原请求键回查");
        }
        audit.recordSystemAction(actor.userId(), "platform_integration_assessment", row.getId(),
                "socialPlatform.rule.assessIntegrationEvidence", "missing", row.getDecision(), "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("workspaceId", row.getWorkspaceId()).put("sceneKey", row.getSceneKey())
                        .put("ruleBundleId", row.getRuleBundleId()).put("submissionId", row.getSubmissionId())
                        .put("artifactSha256", row.getArtifactSha256()).put("scope", row.getScope())
                        .put("requestId", row.getRequestId()));
        return ref(assessments.selectById(row.getId()), form.workspaceId());
    }

    private Long operatorId(TbPlatformValidationRun observed, String action) {
        try {
            if (DRAFT.equals(observed.getRunType()) || SUBMISSION.equals(observed.getRunType())) {
                var evidence = mapper.readValue(observed.getResultJson(), PublishDeliveryEvidenceDTO.class);
                if (!Objects.equals(evidence.workspaceId(), observed.getWorkspaceId())
                        || !Objects.equals(evidence.ruleHash(), observed.getRuleHash())
                        || !Objects.equals(evidence.packageVersionId(), observed.getPackageVersionId())
                        || !Objects.equals(evidence.attemptId(), observed.getAttemptId())
                        || !Objects.equals(evidence.receiptId(), observed.getReceiptId())
                        || !Objects.equals(evidence.testGrantId(), observed.getTestGrantId())
                        || !Objects.equals(evidence.platformAccountId(), observed.getPlatformAccountId())
                        || !Objects.equals(evidence.adapterKey(), observed.getAdapterKey())
                        || !Objects.equals(evidence.adapterVersion(), observed.getAdapterVersion())
                        || !action.equals(evidence.deliveryAction())
                        || !("submit".equals(action) ? "accepted" : "draftSaved").equals(evidence.receiptType())) {
                    throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
                }
                return evidence.operatorUserId();
            }
            var outcome = mapper.readValue(observed.getResultJson(), PublishControlledAttemptOutcomeDTO.class);
            if (!Objects.equals(outcome.workspaceId(), observed.getWorkspaceId())
                    || !Objects.equals(outcome.ruleHash(), observed.getRuleHash())
                    || !Objects.equals(outcome.packageVersionId(), observed.getPackageVersionId())
                    || !Objects.equals(outcome.attemptId(), observed.getAttemptId())
                    || !Objects.equals(outcome.observationReceiptId(), observed.getReceiptId())
                    || !Objects.equals(outcome.testGrantId(), observed.getTestGrantId())
                    || !Objects.equals(outcome.platformAccountId(), observed.getPlatformAccountId())
                    || !Objects.equals(outcome.adapterKey(), observed.getAdapterKey())
                    || !Objects.equals(outcome.adapterVersion(), observed.getAdapterVersion())
                    || !action.equals(outcome.deliveryAction())
                    || !Set.of("failed", "unknown").contains(outcome.attemptStatus())) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
            }
            return outcome.operatorUserId();
        } catch (JsonProcessingException | NullPointerException exception) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
    }

    private Long artifactId(String reference) {
        try {
            long value = Long.parseLong(reference);
            if (value > 0) {
                return value;
            }
        } catch (NumberFormatException exception) {
            // 历史人工索引不自动变成受控原件。
        }
        throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
    }

    private TbPlatformIntegrationAssessment find(Long actorId, String requestId) {
        return assessments.selectOne(Wrappers.<TbPlatformIntegrationAssessment>lambdaQuery()
                .eq(TbPlatformIntegrationAssessment::getCreateUserId, actorId)
                .eq(TbPlatformIntegrationAssessment::getRequestId, requestId));
    }

    private PlatformIntegrationAssessmentDTO sameRequest(TbPlatformIntegrationAssessment row,
            Long workspaceId, String inputHash) {
        if (!Objects.equals(row.getInputHash(), inputHash)) {
            throw new BusinessException(Code.PLATFORM_REVIEW_CONFLICT);
        }
        return ref(row, workspaceId);
    }

    private PlatformIntegrationAssessmentDTO ref(TbPlatformIntegrationAssessment row, Long workspaceId) {
        if (row == null || !Objects.equals(row.getWorkspaceId(), workspaceId)
                || !SCOPES.contains(row.getScope()) || !DECISIONS.contains(row.getDecision())
                || row.getCreateTime() == null) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        return new PlatformIntegrationAssessmentDTO(row.getId(), row.getRequestId(), row.getWorkspaceId(),
                row.getSceneKey(), row.getRuleBundleId(), row.getRuleHash(), row.getRuleVersion(),
                row.getSceneVersion(), row.getSubmissionId(), row.getObservationRunId(),
                row.getAttemptId(), row.getArtifactId(), row.getArtifactSha256(), row.getScope(),
                row.getDecision(), row.getReason(), row.getCreateUserId(), row.getCreateTime());
    }
}
