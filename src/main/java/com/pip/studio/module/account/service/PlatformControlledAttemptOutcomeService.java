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
import com.pip.studio.module.account.entity.TbPlatformValidationRun;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbPlatformValidationRunMapper;
import com.pip.studio.module.account.model.dto.PlatformControlledAttemptOutcomeRecordDTO;
import com.pip.studio.module.account.model.form.PlatformControlledAttemptOutcomeForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.publish.model.dto.PublishControlledAttemptOutcomeDTO;
import com.pip.studio.module.publish.service.PublishDeliveryEvidenceQueryService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.regex.Pattern;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_EVIDENCE_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 只追加受控失败/未知 Attempt 的内部事实，不评价供应商最终状态或授予规则资格。 */
@Service
@RequiredArgsConstructor
public class PlatformControlledAttemptOutcomeService {
    /** 受控异常观察类型，与成功草稿和离线检查隔离。 */
    private static final String RUN_TYPE = "controlledAttemptOutcome";
    /** 受控投稿异常只允许测试协议。 */
    private static final String REVIEW_PLATFORM = "test_review";
    /** 受控投稿执行器。 */
    private static final String REVIEW_ADAPTER = "test_review_adapter";
    /** 只读恢复保留标准 UUID 和历史少一段原键；新写入由Form严格校验标准UUID。 */
    private static final Pattern REQUEST_ID = Pattern.compile(
            "[a-f0-9]{8}(?:-[a-f0-9]{4}){2,3}-[a-f0-9]{12}");
    /** 物理分页单页最大记录数。 */
    private static final int MAX_PAGE_SIZE = 50;
    /** 不做外部动作的短事务时限，单位秒。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;

    private final AdminPermissionService permissions;
    private final WorkspaceService workspaces;
    private final TbPlatformSceneMapper scenes;
    private final PlatformRuleService rules;
    private final PublishDeliveryEvidenceQueryService publishEvidence;
    private final TbPlatformValidationRunMapper runs;
    private final AuditLogService audit;
    private final Validator validator;
    private final ObjectMapper mapper;
    private final Environment environment;

    /**
     * 追加指定受控异常的已存在内部观察；重复原请求返回原记录，不触发平台调用或状态迁移。
     *
     * @param actor 平台证据维护管理员，且有原 Workspace 的发布读取权
     * @param form 原请求 UUID、Attempt 与规则 CAS
     * @return 不包含用户正文、凭据和供应商原始响应的持久观察
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformControlledAttemptOutcomeRecordDTO record(
            CurrentUserIdentity actor, PlatformControlledAttemptOutcomeForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_EVIDENCE_EDIT);
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(form.workspaceId(), actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        String inputHash = DigestUtil.sha256Hex(JsonPayloads.toJsonString(form));
        var existing = find(actor.userId(), form.requestId());
        if (existing != null) {
            if (!RUN_TYPE.equals(existing.getRunType()) || !Objects.equals(existing.getInputHash(), inputHash)) {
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
        var outcome = publishEvidence.inspectNonSuccess(actor, form.workspaceId(), form.attemptId(),
                form.ruleBundleId(), form.expectedRuleHash());
        if (!Objects.equals(outcome.sceneKey(), scene.getSceneKey())
                || !Objects.equals(outcome.platformKey(), scene.getPlatformKey())
                || !Objects.equals(outcome.ruleBundleId(), rule.ruleBundleId())
                || !Objects.equals(outcome.ruleHash(), rule.ruleHash())
                || outcome.observationReceiptId() == null || outcome.testGrantId() == null
                || !Objects.equals(outcome.deliveryAction(), scene.getDeliveryAction())
                || "submit".equals(outcome.deliveryAction())
                    && (!environment.acceptsProfiles(Profiles.of("test & !prod"))
                        || !REVIEW_PLATFORM.equals(scene.getPlatformKey())
                        || !REVIEW_ADAPTER.equals(rule.spec().adapterKey()))) {
            throw new BusinessException(Code.PUBLISH_DELIVERY_EVIDENCE_INVALID);
        }
        var row = new TbPlatformValidationRun();
        row.setSceneKey(scene.getSceneKey());
        row.setRuleBundleId(rule.ruleBundleId());
        row.setRuleHash(rule.ruleHash());
        row.setRuleVersion(rule.version());
        row.setSceneVersion(scene.getVersion());
        row.setRunType(RUN_TYPE);
        row.setWorkspaceId(form.workspaceId());
        row.setPlatformAccountId(outcome.platformAccountId());
        row.setPackageVersionId(outcome.packageVersionId());
        row.setAttemptId(outcome.attemptId());
        row.setReceiptId(outcome.observationReceiptId());
        row.setTestGrantId(outcome.testGrantId());
        row.setAdapterKey(outcome.adapterKey());
        row.setAdapterVersion(outcome.adapterVersion());
        row.setPassed(false);
        row.setRequestId(form.requestId());
        row.setInputHash(inputHash);
        row.setCreateUserId(actor.userId());
        try {
            row.setResultJson(mapper.writeValueAsString(outcome));
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
        try {
            if (runs.insert(row) != 1) {
                throw new BusinessException(Code.DB_EXCEPTION);
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_REQUEST_CONFLICT,
                    "原请求或受控 Attempt 已登记，请按原请求键只读回查");
        }
        audit.recordSystemAction(actor.userId(), "platform_validation_run", row.getId(),
                "socialPlatform.rule.recordControlledAttemptOutcome", "missing", RUN_TYPE, "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("workspaceId", row.getWorkspaceId()).put("sceneKey", row.getSceneKey())
                        .put("ruleBundleId", row.getRuleBundleId()).put("attemptId", row.getAttemptId())
                        .put("receiptId", row.getReceiptId()).put("requestId", row.getRequestId())
                        .put("attemptStatus", outcome.attemptStatus()));
        return ref(runs.selectById(row.getId()), form.workspaceId());
    }

    /**
     * 原登记者按原请求 UUID 恢复观察；只读、限原 Workspace，不重新请求平台。
     *
     * @param actor 原登记管理员
     * @param workspaceId 原测试 Workspace
     * @param requestId 原请求 UUID
     * @return 追加式脱敏观察
     */
    public PlatformControlledAttemptOutcomeRecordDTO byRequest(
            CurrentUserIdentity actor, Long workspaceId, String requestId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || requestId == null || !REQUEST_ID.matcher(requestId).matches()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        return ref(find(actor.userId(), requestId), workspaceId);
    }

    /**
     * 物理分页读取明确空间、场景、规则版本的异常观察，不跨租户枚举。
     *
     * @param actor 有平台和该 Workspace 发布读取权的管理员
     * @param workspaceId 明确测试空间
     * @param sceneKey 明确发布场景
     * @param ruleBundleId 原规则版本
     * @param page 从一开始的页码
     * @param size 每页一至五十条
     * @return 当前范围的脱敏历史与总数
     */
    public PageResponseVO<PlatformControlledAttemptOutcomeRecordDTO> page(CurrentUserIdentity actor,
            Long workspaceId, String sceneKey, Long ruleBundleId, int page, int size) {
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
                .eq(TbPlatformValidationRun::getRunType, RUN_TYPE)
                .orderByDesc(TbPlatformValidationRun::getId));
        return new PageResponseVO<>(result.getRecords().stream().map(row -> ref(row, workspaceId)).toList(),
                result.getTotal());
    }

    private TbPlatformValidationRun find(Long userId, String requestId) {
        return runs.selectOne(Wrappers.<TbPlatformValidationRun>lambdaQuery()
                .eq(TbPlatformValidationRun::getCreateUserId, userId)
                .eq(TbPlatformValidationRun::getRequestId, requestId));
    }

    private PlatformControlledAttemptOutcomeRecordDTO ref(TbPlatformValidationRun row, Long workspaceId) {
        if (row == null || !RUN_TYPE.equals(row.getRunType()) || !Objects.equals(row.getWorkspaceId(), workspaceId)
                || !Boolean.FALSE.equals(row.getPassed()) || row.getAttemptId() == null
                || row.getReceiptId() == null || row.getTestGrantId() == null
                || row.getResultJson() == null || row.getCreateTime() == null) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
        try {
            var outcome = mapper.readValue(row.getResultJson(), PublishControlledAttemptOutcomeDTO.class);
            if (outcome == null || !Objects.equals(outcome.workspaceId(), workspaceId)
                    || !Objects.equals(outcome.sceneKey(), row.getSceneKey())
                    || !Objects.equals(outcome.ruleBundleId(), row.getRuleBundleId())
                    || !Objects.equals(outcome.ruleHash(), row.getRuleHash())
                    || !Objects.equals(outcome.platformAccountId(), row.getPlatformAccountId())
                    || !Objects.equals(outcome.packageVersionId(), row.getPackageVersionId())
                    || !Objects.equals(outcome.attemptId(), row.getAttemptId())
                    || !Objects.equals(outcome.observationReceiptId(), row.getReceiptId())
                    || !Objects.equals(outcome.testGrantId(), row.getTestGrantId())
                    || !Objects.equals(outcome.adapterKey(), row.getAdapterKey())
                    || !Objects.equals(outcome.adapterVersion(), row.getAdapterVersion())
                    || !("failed".equals(outcome.attemptStatus()) || "unknown".equals(outcome.attemptStatus()))
                    || !("saveDraft".equals(outcome.deliveryAction())
                        || "submit".equals(outcome.deliveryAction()))) {
                throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
            }
            return new PlatformControlledAttemptOutcomeRecordDTO(row.getId(), row.getRequestId(), workspaceId,
                    row.getSceneKey(), row.getRuleBundleId(), row.getRuleHash(), row.getRuleVersion(),
                    row.getSceneVersion(), outcome, row.getCreateTime());
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
    }
}
