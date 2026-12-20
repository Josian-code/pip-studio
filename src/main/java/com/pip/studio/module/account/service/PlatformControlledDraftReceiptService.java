package com.pip.studio.module.account.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformValidationRun;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbPlatformValidationRunMapper;
import com.pip.studio.module.account.model.dto.PlatformControlledDraftReceiptDTO;
import com.pip.studio.module.account.model.dto.PlatformControlledSubmissionReceiptDTO;
import com.pip.studio.module.account.model.form.PlatformControlledDraftReceiptForm;
import com.pip.studio.module.account.model.form.PlatformControlledReceiptRequest;
import com.pip.studio.module.account.model.form.PlatformControlledSubmissionReceiptForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.publish.model.dto.PublishDeliveryEvidenceDTO;
import com.pip.studio.module.publish.service.PublishDeliveryEvidenceQueryService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.regex.Pattern;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_EVIDENCE_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 只登记已有受控草稿或测试投稿回执与原资格，不自报平台结果或推进规则状态。 */
@Service
@RequiredArgsConstructor
public class PlatformControlledDraftReceiptService {
    /** 只读恢复保留标准 UUID 和历史少一段原键；新写入由Form严格校验标准UUID。 */
    private static final Pattern REQUEST_ID = Pattern.compile(
            "[a-f0-9]{8}(?:-[a-f0-9]{4}){2,3}-[a-f0-9]{12}");
    /** 本记录只表示受控草稿回执关联，不表示联调全部条件已通过。 */
    private static final String RUN_TYPE = "controlledDraftReceipt";
    /** 投稿受理的独立关联类型，不与草稿证据或平台审核结论混用。 */
    private static final String SUBMISSION_RUN_TYPE = "controlledSubmissionReceipt";
    /** 管理端单页最大记录数。 */
    private static final int MAX_PAGE_SIZE = 50;
    /** 无外部网络动作的短事务超时，单位秒。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;

    private final AdminPermissionService permissions;
    private final WorkspaceService workspaces;
    private final TbPlatformSceneMapper scenes;
    private final PlatformRuleService rules;
    private final PlatformRuleTestGrantService grants;
    private final PublishDeliveryEvidenceQueryService publishEvidence;
    private final TbPlatformValidationRunMapper runs;
    private final AuditLogService audit;
    private final Validator validator;
    private final ObjectMapper mapper;
    private final Environment environment;

    /**
     * 只追加原资格、最终确认、执行检查及正式草稿回执一致的观察；不执行平台调用或授予生效资格。
     *
     * @param actor 当前证据维护管理员
     * @param form 明确的受控资格与原 Attempt 及规则 CAS
     * @return 可按原请求恢复、结论固定未通过的脱敏登记
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformControlledDraftReceiptDTO record(CurrentUserIdentity actor, PlatformControlledDraftReceiptForm form) {
        return ref(recordRow(actor, form, RUN_TYPE), form.workspaceId());
    }

    /**
     * 登记受控测试投稿的 accepted 回执；不视为审核通过、公开或规则验证通过。
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformControlledSubmissionReceiptDTO recordSubmission(CurrentUserIdentity actor,
            PlatformControlledSubmissionReceiptForm form) {
        return submissionRef(recordRow(actor, form, SUBMISSION_RUN_TYPE), form.workspaceId());
    }

    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformControlledSubmissionReceiptDTO recordHandoff(CurrentUserIdentity actor,
            PlatformControlledSubmissionReceiptForm form) {
        return handoffRef(recordRow(actor, form, ControlledDelivery.HANDOFF_RUN), form.workspaceId());
    }

    private TbPlatformValidationRun recordRow(CurrentUserIdentity actor, PlatformControlledReceiptRequest form,
            String runType) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_EVIDENCE_EDIT);
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(form.workspaceId(), actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        String inputHash = DigestUtil.sha256Hex(JsonPayloads.toJsonString(form));
        var existing = find(actor.userId(), form.requestId());
        if (existing != null) {
            if (!runType.equals(existing.getRunType())
                    || !Objects.equals(existing.getInputHash(), inputHash)) {
                throw new BusinessException(Code.PLATFORM_VALIDATION_REQUEST_CONFLICT);
            }
            return existing;
        }
        var scene = scenes.lockBySceneKey(form.sceneKey());
        var rule = rules.lockEvidenceRule(form.ruleBundleId());
        if (scene == null || !Objects.equals(scene.getVersion(), form.expectedSceneVersion())
                || !Objects.equals(scene.getSceneKey(), rule.sceneKey())
                || !Objects.equals(rule.version(), form.expectedRuleVersion())
                || !Objects.equals(rule.ruleHash(), form.expectedRuleHash())
                || !ControlledDelivery.runType(scene.getDeliveryAction()).equals(runType)
                || SUBMISSION_RUN_TYPE.equals(runType)
                    && !ControlledDelivery.supportsSubmission(scene.getPlatformKey(), rule.spec().adapterKey(), environment)
                || ControlledDelivery.HANDOFF_RUN.equals(runType)
                    && !ControlledDelivery.localHandoff(scene.getPlatformKey(), rule.spec().adapterKey())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        var evidence = ControlledDelivery.HANDOFF_RUN.equals(runType)
                ? publishEvidence.inspectHandoff(actor, form.workspaceId(), form.attemptId(),
                        form.ruleBundleId(), form.expectedRuleHash())
                : SUBMISSION_RUN_TYPE.equals(runType)
                ? publishEvidence.inspectSubmission(actor, form.workspaceId(), form.attemptId(),
                        form.ruleBundleId(), form.expectedRuleHash())
                : publishEvidence.inspect(actor, form.workspaceId(), form.attemptId(),
                        form.ruleBundleId(), form.expectedRuleHash());
        var grant = grants.evidenceReference(actor, form.workspaceId(), form.testGrantId());
        if (!Objects.equals(evidence.testGrantId(), form.testGrantId())
                || evidence.grantCheckedAtUtc() == null
                || evidence.adapterVersion() == null || evidence.adapterVersion() <= 0
                || !Objects.equals(evidence.workspaceId(), form.workspaceId())
                || !Objects.equals(evidence.platformKey(), scene.getPlatformKey())
                || !Objects.equals(evidence.sceneKey(), scene.getSceneKey())
                || !Objects.equals(evidence.platformAccountId(), grant.platformAccountId())
                || !Objects.equals(evidence.operatorUserId(), grant.operatorUserId())
                || !Objects.equals(evidence.ruleBundleId(), grant.ruleBundleId())
                || !Objects.equals(evidence.ruleHash(), grant.ruleHash())
                || !Objects.equals(grant.sceneKey(), scene.getSceneKey())
                || !Objects.equals(grant.sceneVersion(), scene.getVersion())
                || !Objects.equals(grant.ruleVersion(), rule.version())
                || !Objects.equals(grant.adapterKey(), evidence.adapterKey())
                || !Objects.equals(grant.deliveryAction(), evidence.deliveryAction())
                || !grant.validUntil().isAfter(evidence.grantCheckedAtUtc())) {
            throw new BusinessException(Code.PUBLISH_DELIVERY_EVIDENCE_INVALID);
        }
        var row = new TbPlatformValidationRun();
        row.setSceneKey(scene.getSceneKey());
        row.setRuleBundleId(rule.ruleBundleId());
        row.setRuleHash(rule.ruleHash());
        row.setRuleVersion(rule.version());
        row.setSceneVersion(scene.getVersion());
        row.setRunType(runType);
        row.setWorkspaceId(form.workspaceId());
        row.setPlatformAccountId(evidence.platformAccountId());
        row.setPackageVersionId(evidence.packageVersionId());
        row.setAttemptId(evidence.attemptId());
        row.setReceiptId(evidence.receiptId());
        row.setTestGrantId(grant.id());
        row.setAdapterKey(evidence.adapterKey());
        row.setAdapterVersion(evidence.adapterVersion());
        row.setPassed(false);
        row.setRequestId(form.requestId());
        row.setInputHash(inputHash);
        try {
            row.setResultJson(mapper.writeValueAsString(evidence));
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
        row.setCreateUserId(actor.userId());
        try {
            if (runs.insert(row) != 1) {
                throw new BusinessException(Code.DB_EXCEPTION);
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_REQUEST_CONFLICT,
                    "原请求键或正式回执已有受控登记，请按原请求键回查");
        }
        audit.recordSystemAction(actor.userId(), "platform_validation_run", row.getId(),
                ControlledDelivery.HANDOFF_RUN.equals(runType) ? "socialPlatform.rule.recordControlledHandoffReceipt"
                        : SUBMISSION_RUN_TYPE.equals(runType) ? "socialPlatform.rule.recordControlledSubmissionReceipt"
                        : "socialPlatform.rule.recordControlledDraftReceipt",
                "missing", runType, "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("workspaceId", form.workspaceId()).put("sceneKey", row.getSceneKey())
                        .put("ruleBundleId", row.getRuleBundleId()).put("ruleHash", row.getRuleHash())
                        .put("testGrantId", row.getTestGrantId()).put("attemptId", row.getAttemptId())
                        .put("receiptId", row.getReceiptId()).put("requestId", row.getRequestId())
                        .put("reason", form.reason()));
        return runs.selectById(row.getId());
    }

    /**
     * 原登记者只读恢复请求；过期或撤销资格不删除已有受控记录。
     *
     * @param actor 当前管理员
     * @param workspaceId 原测试空间
     * @param requestId 原登记请求 UUID
     * @return 原受控回执摘要
     */
    public PlatformControlledDraftReceiptDTO byRequest(CurrentUserIdentity actor, Long workspaceId, String requestId) {
        return ref(byRequestRow(actor, workspaceId, requestId), workspaceId);
    }

    /** 原登记者按请求键只读恢复测试投稿受理关联。 */
    public PlatformControlledSubmissionReceiptDTO submissionByRequest(CurrentUserIdentity actor,
            Long workspaceId, String requestId) {
        return submissionRef(byRequestRow(actor, workspaceId, requestId), workspaceId);
    }

    public PlatformControlledSubmissionReceiptDTO handoffByRequest(CurrentUserIdentity actor,
            Long workspaceId, String requestId) {
        return handoffRef(byRequestRow(actor, workspaceId, requestId), workspaceId);
    }

    private TbPlatformValidationRun byRequestRow(CurrentUserIdentity actor, Long workspaceId, String requestId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || requestId == null || !REQUEST_ID.matcher(requestId).matches()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        return find(actor.userId(), requestId);
    }

    /**
     * 在一个空间内物理分页查询指定场景和规则的受控回执，不读取租户正文或密钥。
     *
     * @param actor 当前管理员
     * @param workspaceId 指定测试空间
     * @param sceneKey 指定场景
     * @param ruleBundleId 指定规则版本
     * @param page 从一开始的页码
     * @param size 每页一至五十条
     * @return 脱敏历史与总数
     */
    public PageResponseVO<PlatformControlledDraftReceiptDTO> page(CurrentUserIdentity actor, Long workspaceId,
            String sceneKey, Long ruleBundleId, int page, int size) {
        var result = pageRows(actor, workspaceId, sceneKey, ruleBundleId, page, size, RUN_TYPE);
        return new PageResponseVO<>(result.getRecords().stream().map(row -> ref(row, workspaceId)).toList(),
                result.getTotalCount());
    }

    /** 物理分页读取测试投稿受理关联，不返回供应商原始响应。 */
    public PageResponseVO<PlatformControlledSubmissionReceiptDTO> submissionPage(CurrentUserIdentity actor,
            Long workspaceId, String sceneKey, Long ruleBundleId, int page, int size) {
        var result = pageRows(actor, workspaceId, sceneKey, ruleBundleId, page, size, SUBMISSION_RUN_TYPE);
        return new PageResponseVO<>(result.getRecords().stream()
                .map(row -> submissionRef(row, workspaceId)).toList(), result.getTotalCount());
    }

    public PageResponseVO<PlatformControlledSubmissionReceiptDTO> handoffPage(CurrentUserIdentity actor,
            Long workspaceId, String sceneKey, Long ruleBundleId, int page, int size) {
        var rows = pageRows(actor, workspaceId, sceneKey, ruleBundleId, page, size, ControlledDelivery.HANDOFF_RUN);
        return new PageResponseVO<>(rows.getRecords().stream()
                .map(row -> handoffRef(row, workspaceId)).toList(), rows.getTotalCount());
    }

    private PageResponseVO<TbPlatformValidationRun> pageRows(CurrentUserIdentity actor, Long workspaceId,
            String sceneKey, Long ruleBundleId, int page, int size, String runType) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || sceneKey == null || sceneKey.isBlank()
                || ruleBundleId == null || ruleBundleId <= 0 || page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        var result = runs.selectPage(new Page<>(page, size), Wrappers.<TbPlatformValidationRun>lambdaQuery()
                .eq(TbPlatformValidationRun::getWorkspaceId, workspaceId)
                .eq(TbPlatformValidationRun::getSceneKey, sceneKey)
                .eq(TbPlatformValidationRun::getRuleBundleId, ruleBundleId)
                .eq(TbPlatformValidationRun::getRunType, runType)
                .orderByDesc(TbPlatformValidationRun::getId));
        return new PageResponseVO<>(result.getRecords(), result.getTotal());
    }

    private TbPlatformValidationRun find(Long actorId, String requestId) {
        return runs.selectOne(Wrappers.<TbPlatformValidationRun>lambdaQuery()
                .eq(TbPlatformValidationRun::getCreateUserId, actorId)
                .eq(TbPlatformValidationRun::getRequestId, requestId));
    }

    private PlatformControlledDraftReceiptDTO ref(TbPlatformValidationRun row, Long workspaceId) {
        var evidence = evidence(row, workspaceId, RUN_TYPE, "saveDraft", "draftSaved");
        return new PlatformControlledDraftReceiptDTO(row.getId(), row.getRequestId(), row.getWorkspaceId(),
                row.getSceneKey(), row.getRuleBundleId(), row.getRuleHash(), row.getRuleVersion(),
                row.getSceneVersion(), row.getTestGrantId(), evidence, row.getCreateTime());
    }

    private PlatformControlledSubmissionReceiptDTO submissionRef(TbPlatformValidationRun row, Long workspaceId) {
        return deliveryRef(row, evidence(row, workspaceId, SUBMISSION_RUN_TYPE, "submit", "accepted"));
    }

    private PlatformControlledSubmissionReceiptDTO handoffRef(TbPlatformValidationRun row, Long workspaceId) {
        return deliveryRef(row, evidence(row, workspaceId, ControlledDelivery.HANDOFF_RUN, "handoff", "handedOff"));
    }

    private PlatformControlledSubmissionReceiptDTO deliveryRef(TbPlatformValidationRun row,
            PublishDeliveryEvidenceDTO evidence) {
        return new PlatformControlledSubmissionReceiptDTO(row.getId(), row.getRequestId(), row.getWorkspaceId(),
                row.getSceneKey(), row.getRuleBundleId(), row.getRuleHash(), row.getRuleVersion(),
                row.getSceneVersion(), row.getTestGrantId(), evidence, row.getCreateTime());
    }

    private PublishDeliveryEvidenceDTO evidence(TbPlatformValidationRun row, Long workspaceId,
            String runType, String action, String receiptType) {
        if (row == null || !runType.equals(row.getRunType()) || !Objects.equals(row.getWorkspaceId(), workspaceId)
                || !Boolean.FALSE.equals(row.getPassed()) || row.getTestGrantId() == null
                || row.getAdapterVersion() == null || row.getAdapterVersion() <= 0
                || row.getResultJson() == null || row.getCreateTime() == null) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
        try {
            var evidence = mapper.readValue(row.getResultJson(), PublishDeliveryEvidenceDTO.class);
            if (evidence == null || !Objects.equals(evidence.workspaceId(), workspaceId)
                    || !Objects.equals(evidence.sceneKey(), row.getSceneKey())
                    || !Objects.equals(evidence.ruleBundleId(), row.getRuleBundleId())
                    || !Objects.equals(evidence.ruleHash(), row.getRuleHash())
                    || !Objects.equals(evidence.platformAccountId(), row.getPlatformAccountId())
                    || !Objects.equals(evidence.packageVersionId(), row.getPackageVersionId())
                    || !Objects.equals(evidence.attemptId(), row.getAttemptId())
                    || !Objects.equals(evidence.receiptId(), row.getReceiptId())
                    || !Objects.equals(evidence.testGrantId(), row.getTestGrantId())
                    || !Objects.equals(evidence.adapterKey(), row.getAdapterKey())
                    || !Objects.equals(evidence.adapterVersion(), row.getAdapterVersion())
                    || evidence.grantCheckedAtUtc() == null || evidence.receivedTime() == null
                    || !action.equals(evidence.deliveryAction())
                    || !receiptType.equals(evidence.receiptType())) {
                throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
            }
            return evidence;
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
    }
}
