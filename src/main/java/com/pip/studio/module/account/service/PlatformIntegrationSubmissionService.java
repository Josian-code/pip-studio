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
import com.pip.studio.module.account.entity.TbPlatformIntegrationSubmission;
import com.pip.studio.module.account.entity.TbPlatformValidationRun;
import com.pip.studio.module.account.mapper.TbPlatformIntegrationSubmissionMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbPlatformValidationRunMapper;
import com.pip.studio.module.account.model.dto.PlatformIntegrationSubmissionDTO;
import com.pip.studio.module.account.model.form.PlatformIntegrationSubmissionForm;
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
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_EVIDENCE_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 受控 Attempt 的外部材料提交台账；提交声明须由独立人员核实，不能作为规则状态机的通过依据。 */
@Service
@RequiredArgsConstructor
public class PlatformIntegrationSubmissionService {
    /** 草稿成功的受控内部观察。 */
    private static final String DRAFT = "controlledDraftReceipt";
    /** 投稿受理的受控内部观察。 */
    private static final String SUBMISSION = "controlledSubmissionReceipt";
    /** 失败或未知的受控内部观察。 */
    private static final String OUTCOME = "controlledAttemptOutcome";
    /** 证据出处仅是提交者的分类声明。 */
    private static final Set<String> SOURCES = Set.of("providerConsole", "providerSupport", "accountInspection");
    /** 测试设备分类；不存设备指纹或设备令牌。 */
    private static final Set<String> DEVICES = Set.of("serverWorker", "webClient", "mobileClient");
    /** 观察声明，不作为平台回执状态。 */
    private static final Set<String> CLAIMS = Set.of("draftVisible", "submissionVisible", "handoffReported", "rejected", "unresolved");
    /** 受控证据库的不透明引用格式，不允许直接外部 URL、路径或查询参数。 */
    private static final Pattern REFERENCE = Pattern.compile("[a-zA-Z0-9][a-zA-Z0-9._:-]{0,127}");
    /** 只读恢复接受标准 UUID 及历史少一段的原键；不改写持久化身份或摘要。 */
    private static final Pattern REQUEST_ID = Pattern.compile(
            "[a-f0-9]{8}(?:-[a-f0-9]{4}){2,3}-[a-f0-9]{12}");
    /** 单页最大记录数。 */
    private static final int MAX_PAGE_SIZE = 50;
    /** 短事务上限，单位秒。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;

    private final AdminPermissionService permissions;
    private final WorkspaceService workspaces;
    private final TbPlatformSceneMapper scenes;
    private final PlatformRuleService rules;
    private final TbPlatformValidationRunMapper observations;
    private final TbPlatformIntegrationSubmissionMapper submissions;
    private final PlatformEvidenceArtifactService artifactService;
    private final AuditLogService audit;
    private final Validator validator;
    private final ObjectMapper mapper;

    /**
     * 追加指定受控 Attempt 的外部材料索引和人工声明；不访问证据库或平台，也不判定真实联调通过。
     *
     * @param actor 有证据维护及测试空间发布读取权的提交者
     * @param form 原请求、内部观察及外部原件指纹和声明范围
     * @return 待独立核验的不可变材料索引
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformIntegrationSubmissionDTO submit(CurrentUserIdentity actor, PlatformIntegrationSubmissionForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_EVIDENCE_EDIT);
        if (form == null || !validator.validate(form).isEmpty()
                || !SOURCES.contains(form.sourceKind()) || !DEVICES.contains(form.deviceScope())
                || !CLAIMS.contains(form.reportedOutcome())
                || !REFERENCE.matcher(form.artifactReference()).matches()
                || form.observedAtUtc().isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(form.workspaceId(), actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        String inputHash = DigestUtil.sha256Hex(JsonPayloads.toJsonString(form));
        var existing = find(actor.userId(), form.requestId());
        if (existing != null) {
            if (!Objects.equals(existing.getInputHash(), inputHash)) {
                throw new BusinessException(Code.PLATFORM_VALIDATION_REQUEST_CONFLICT);
            }
            return ref(existing, form.workspaceId());
        }
        var scene = scenes.lockBySceneKey(form.sceneKey());
        var rule = rules.lockEvidenceRule(form.ruleBundleId());
        if (scene == null || !Objects.equals(scene.getVersion(), form.expectedSceneVersion())
                || !Objects.equals(scene.getSceneKey(), rule.sceneKey())
                || !Objects.equals(rule.version(), form.expectedRuleVersion())
                || !Objects.equals(rule.ruleHash(), form.expectedRuleHash())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        var observed = observations.selectById(form.observationRunId());
        String action = scene.getDeliveryAction();
        String successType = ControlledDelivery.runType(action);
        if (!Set.of("saveDraft", "submit", "handoff").contains(action)
                || observed == null || !Set.of(successType, OUTCOME).contains(observed.getRunType())
                || !Boolean.FALSE.equals(observed.getPassed())
                || !Objects.equals(observed.getWorkspaceId(), form.workspaceId())
                || !Objects.equals(observed.getSceneKey(), scene.getSceneKey())
                || !Objects.equals(observed.getRuleBundleId(), rule.ruleBundleId())
                || !Objects.equals(observed.getRuleHash(), rule.ruleHash())
                || !Objects.equals(observed.getRuleVersion(), rule.version())
                || !Objects.equals(observed.getSceneVersion(), scene.getVersion())
                || !Objects.equals(observed.getAdapterKey(), rule.spec().adapterKey())
                || observed.getAttemptId() == null || observed.getPlatformAccountId() == null
                || observed.getTestGrantId() == null || observed.getReceiptId() == null
                || "handoffReported".equals(form.reportedOutcome())
                    && !ControlledDelivery.HANDOFF_RUN.equals(observed.getRunType())
                || "draftVisible".equals(form.reportedOutcome()) && !DRAFT.equals(observed.getRunType())
                || "submissionVisible".equals(form.reportedOutcome())
                    && !SUBMISSION.equals(observed.getRunType())) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
        verifyObservation(observed, scene.getPlatformKey(), action, rule.spec().minAdapterVersion(),
                rule.spec().maxAdapterVersion(), form);
        artifactService.requireUploaded(actor, form.workspaceId(),
                form.artifactReference(), form.artifactSha256());
        var row = new TbPlatformIntegrationSubmission();
        row.setWorkspaceId(form.workspaceId());
        row.setSceneKey(form.sceneKey());
        row.setRuleBundleId(form.ruleBundleId());
        row.setRuleHash(form.expectedRuleHash());
        row.setRuleVersion(form.expectedRuleVersion());
        row.setSceneVersion(form.expectedSceneVersion());
        row.setObservationRunId(observed.getId());
        row.setObservationType(observed.getRunType());
        row.setAttemptId(observed.getAttemptId());
        row.setPlatformAccountId(observed.getPlatformAccountId());
        row.setTestGrantId(observed.getTestGrantId());
        row.setAdapterKey(observed.getAdapterKey());
        row.setAdapterVersion(observed.getAdapterVersion());
        row.setSourceKind(form.sourceKind());
        row.setReportedOutcome(form.reportedOutcome());
        row.setArtifactSha256(form.artifactSha256());
        row.setArtifactReference(form.artifactReference());
        row.setApplicationHash(form.applicationHash());
        row.setDeviceScope(form.deviceScope());
        row.setObservedAtUtc(form.observedAtUtc());
        row.setScopeNote(form.scopeNote().strip());
        row.setRequestId(form.requestId());
        row.setInputHash(inputHash);
        row.setCreateUserId(actor.userId());
        try {
            if (submissions.insert(row) != 1) {
                throw new BusinessException(Code.DB_EXCEPTION);
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_REQUEST_CONFLICT,
                    "原请求或内部观察已有材料提交，请按原请求键回查");
        }
        audit.recordSystemAction(actor.userId(), "platform_integration_submission", row.getId(),
                "socialPlatform.rule.submitIntegrationEvidence", "missing", "pendingReview", "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("workspaceId", row.getWorkspaceId()).put("sceneKey", row.getSceneKey())
                        .put("ruleBundleId", row.getRuleBundleId()).put("observationRunId", row.getObservationRunId())
                        .put("attemptId", row.getAttemptId()).put("requestId", row.getRequestId()));
        return ref(submissions.selectById(row.getId()), form.workspaceId());
    }

    /**
     * 原提交者按请求键恢复提交，不触发再次观察。
     *
     * @param actor 原提交者
     * @param workspaceId 原测试空间
     * @param requestId 原请求键
     * @return 原材料索引
     */
    public PlatformIntegrationSubmissionDTO byRequest(CurrentUserIdentity actor, Long workspaceId, String requestId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || requestId == null || !REQUEST_ID.matcher(requestId).matches()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        return ref(find(actor.userId(), requestId), workspaceId);
    }

    /**
     * 在指定空间、场景、规则下物理分页查看待核验的材料索引。
     *
     * @param actor 有平台读取和空间发布读取权的管理员
     * @param workspaceId 测试空间
     * @param sceneKey 场景键
     * @param ruleBundleId 规则版本
     * @param page 一起始页码
     * @param size 单页数量
     * @return 脱敏索引历史
     */
    public PageResponseVO<PlatformIntegrationSubmissionDTO> page(CurrentUserIdentity actor, Long workspaceId,
            String sceneKey, Long ruleBundleId, int page, int size) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || sceneKey == null || sceneKey.isBlank()
                || ruleBundleId == null || ruleBundleId <= 0 || page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        var result = submissions.selectPage(new Page<>(page, size),
                Wrappers.<TbPlatformIntegrationSubmission>lambdaQuery()
                        .eq(TbPlatformIntegrationSubmission::getWorkspaceId, workspaceId)
                        .eq(TbPlatformIntegrationSubmission::getSceneKey, sceneKey)
                        .eq(TbPlatformIntegrationSubmission::getRuleBundleId, ruleBundleId)
                        .orderByDesc(TbPlatformIntegrationSubmission::getId));
        return new PageResponseVO<>(result.getRecords().stream().map(row -> ref(row, workspaceId)).toList(),
                result.getTotal());
    }

    private void verifyObservation(TbPlatformValidationRun row, String platformKey, String action,
            int minAdapterVersion, int maxAdapterVersion,
            PlatformIntegrationSubmissionForm form) {
        try {
            if (Set.of(DRAFT, SUBMISSION, ControlledDelivery.HANDOFF_RUN).contains(row.getRunType())) {
                var evidence = mapper.readValue(row.getResultJson(), PublishDeliveryEvidenceDTO.class);
                if (!Objects.equals(evidence.platformKey(), platformKey)
                        || !Objects.equals(evidence.workspaceId(), row.getWorkspaceId())
                        || !Objects.equals(evidence.sceneKey(), row.getSceneKey())
                        || !Objects.equals(evidence.ruleBundleId(), row.getRuleBundleId())
                        || !Objects.equals(evidence.ruleHash(), row.getRuleHash())
                        || !Objects.equals(evidence.packageVersionId(), row.getPackageVersionId())
                        || !Objects.equals(evidence.attemptId(), row.getAttemptId())
                        || !Objects.equals(evidence.receiptId(), row.getReceiptId())
                        || !Objects.equals(evidence.testGrantId(), row.getTestGrantId())
                        || !Objects.equals(evidence.platformAccountId(), row.getPlatformAccountId())
                        || !Objects.equals(evidence.adapterKey(), row.getAdapterKey())
                        || !Objects.equals(evidence.adapterVersion(), row.getAdapterVersion())
                        || row.getAdapterVersion() == null
                        || row.getAdapterVersion() < minAdapterVersion
                        || row.getAdapterVersion() > maxAdapterVersion
                        || evidence.receivedTime() == null || evidence.grantCheckedAtUtc() == null
                        || !action.equals(evidence.deliveryAction())
                        || !ControlledDelivery.receiptType(action).equals(evidence.receiptType())) {
                    throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
                }
            } else {
                var outcome = mapper.readValue(row.getResultJson(), PublishControlledAttemptOutcomeDTO.class);
                if (!Objects.equals(outcome.platformKey(), platformKey)
                        || !Objects.equals(outcome.workspaceId(), row.getWorkspaceId())
                        || !Objects.equals(outcome.sceneKey(), row.getSceneKey())
                        || !Objects.equals(outcome.ruleBundleId(), row.getRuleBundleId())
                        || !Objects.equals(outcome.ruleHash(), row.getRuleHash())
                        || !Objects.equals(outcome.packageVersionId(), row.getPackageVersionId())
                        || !Objects.equals(outcome.attemptId(), row.getAttemptId())
                        || !Objects.equals(outcome.observationReceiptId(), row.getReceiptId())
                        || !Objects.equals(outcome.testGrantId(), row.getTestGrantId())
                        || !Objects.equals(outcome.platformAccountId(), row.getPlatformAccountId())
                        || !Objects.equals(outcome.adapterKey(), row.getAdapterKey())
                        || !Objects.equals(outcome.adapterVersion(), row.getAdapterVersion())
                        || row.getAdapterVersion() != null
                                && (row.getAdapterVersion() < minAdapterVersion
                                        || row.getAdapterVersion() > maxAdapterVersion)
                        || outcome.startedTime() == null
                        || !Set.of("failed", "unknown").contains(outcome.attemptStatus())
                        || !action.equals(outcome.deliveryAction())) {
                    throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
                }
            }
        } catch (JsonProcessingException | NullPointerException exception) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
    }

    private TbPlatformIntegrationSubmission find(Long actorId, String requestId) {
        return submissions.selectOne(Wrappers.<TbPlatformIntegrationSubmission>lambdaQuery()
                .eq(TbPlatformIntegrationSubmission::getCreateUserId, actorId)
                .eq(TbPlatformIntegrationSubmission::getRequestId, requestId));
    }

    private PlatformIntegrationSubmissionDTO ref(TbPlatformIntegrationSubmission row, Long workspaceId) {
        if (row == null || !Objects.equals(row.getWorkspaceId(), workspaceId)
                || !Set.of(DRAFT, SUBMISSION, ControlledDelivery.HANDOFF_RUN, OUTCOME).contains(row.getObservationType())
                || row.getCreateTime() == null) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
        return new PlatformIntegrationSubmissionDTO(row.getId(), row.getRequestId(), row.getWorkspaceId(),
                row.getSceneKey(), row.getRuleBundleId(), row.getRuleHash(), row.getRuleVersion(),
                row.getSceneVersion(), row.getObservationRunId(), row.getObservationType(),
                row.getAttemptId(), row.getPlatformAccountId(), row.getTestGrantId(),
                row.getAdapterKey(), row.getAdapterVersion(), row.getSourceKind(), row.getReportedOutcome(),
                row.getArtifactSha256(), row.getArtifactReference(), row.getApplicationHash(),
                row.getDeviceScope(), row.getObservedAtUtc(), row.getScopeNote(),
                row.getCreateUserId(), row.getCreateTime());
    }
}
