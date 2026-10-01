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
import com.pip.studio.module.account.model.dto.PlatformDeliveryObservationDTO;
import com.pip.studio.module.account.model.form.PlatformDeliveryObservationForm;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.regex.Pattern;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_EVIDENCE_EDIT;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** account Owner 只追加现有发布回执观察，不接受人工声明平台成功，也不推进规则状态。 */
@Service
@RequiredArgsConstructor
public class PlatformDeliveryObservationService {
    /** 只读恢复保留标准 UUID 和历史少一段原键；新写入由Form严格校验标准UUID。 */
    private static final Pattern REQUEST_ID = Pattern.compile(
            "[a-f0-9]{8}(?:-[a-f0-9]{4}){2,3}-[a-f0-9]{12}");
    /** 观察不是联调验证，passed 固定 false。 */
    private static final String OBSERVATION_TYPE = "deliveryObservation";
    /** 一次只查看一个空间一个规则，避免管理权限跨租户枚举。 */
    private static final int MAX_PAGE_SIZE = 50;
    /** 登记仅涉及数据库短事务，单位秒。 */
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

    /**
     * 追加已发生草稿回执的观察。只有管理员兼空间成员可以登记；没有发稿、平台请求或规则流转。
     *
     * @param actor 当前真实操作者
     * @param form 原请求键与明确的空间、Attempt、规则快照
     * @return 可按原键恢复的脱敏观察；passed 始终 false
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformDeliveryObservationDTO recordObservation(CurrentUserIdentity actor,
            PlatformDeliveryObservationForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_EVIDENCE_EDIT);
        if (form == null || !validator.validate(form).isEmpty()) {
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
        if (scene == null || !Objects.equals(scene.getVersion(), form.expectedSceneVersion())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        var rule = rules.lockEvidenceRule(form.ruleBundleId());
        if (!Objects.equals(rule.sceneKey(), form.sceneKey())
                || !Objects.equals(rule.version(), form.expectedRuleVersion())
                || !Objects.equals(rule.ruleHash(), form.expectedRuleHash())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        var evidence = publishEvidence.inspect(actor, form.workspaceId(), form.attemptId(),
                form.ruleBundleId(), form.expectedRuleHash());
        if (!Objects.equals(evidence.sceneKey(), scene.getSceneKey())
                || !Objects.equals(evidence.platformKey(), scene.getPlatformKey())
                || !Objects.equals(evidence.ruleBundleId(), rule.ruleBundleId())
                || !Objects.equals(evidence.ruleHash(), rule.ruleHash())) {
            throw new BusinessException(Code.PUBLISH_DELIVERY_EVIDENCE_INVALID);
        }
        var row = new TbPlatformValidationRun();
        row.setSceneKey(form.sceneKey());
        row.setRuleBundleId(rule.ruleBundleId());
        row.setRuleHash(rule.ruleHash());
        row.setRuleVersion(rule.version());
        row.setSceneVersion(scene.getVersion());
        row.setRunType(OBSERVATION_TYPE);
        row.setWorkspaceId(form.workspaceId());
        row.setPlatformAccountId(evidence.platformAccountId());
        row.setPackageVersionId(evidence.packageVersionId());
        row.setAttemptId(evidence.attemptId());
        row.setReceiptId(evidence.receiptId());
        row.setAdapterKey(rule.spec().adapterKey());
        // 只引用原 Attempt 的执行 Worker 快照；旧 Attempt 版本未知时保持空。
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
                    "原请求键或回执已登记，请按原请求键回查");
        }
        audit.recordSystemAction(actor.userId(), "platform_validation_run", row.getId(),
                "socialPlatform.rule.recordDeliveryObservation", "missing", OBSERVATION_TYPE,
                "succeeded", String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("sceneKey", row.getSceneKey()).put("ruleBundleId", row.getRuleBundleId())
                        .put("ruleHash", row.getRuleHash()).put("workspaceId", row.getWorkspaceId())
                        .put("attemptId", row.getAttemptId()).put("receiptId", row.getReceiptId())
                        .put("requestId", row.getRequestId()));
        return ref(runs.selectById(row.getId()), form.workspaceId());
    }

    /**
     * 恢复当前管理员原请求，仍须有原空间发布读取权限；不会重新读取租户正文或平台。
     */
    public PlatformDeliveryObservationDTO byRequest(CurrentUserIdentity actor, Long workspaceId, String requestId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || requestId == null || !REQUEST_ID.matcher(requestId).matches()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        return ref(find(actor.userId(), requestId), workspaceId);
    }

    /**
     * 物理分页列出当前 Workspace 的特定场景和规则观察；不枚举其他租户或离线记录。
     */
    public PageResponseVO<PlatformDeliveryObservationDTO> page(CurrentUserIdentity actor, Long workspaceId,
            String sceneKey, Long ruleBundleId, int page, int size) {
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
                .eq(TbPlatformValidationRun::getRunType, OBSERVATION_TYPE)
                .orderByDesc(TbPlatformValidationRun::getId));
        return new PageResponseVO<>(result.getRecords().stream().map(row -> ref(row, workspaceId)).toList(),
                result.getTotal());
    }

    private TbPlatformValidationRun find(Long actorId, String requestId) {
        return runs.selectOne(Wrappers.<TbPlatformValidationRun>lambdaQuery()
                .eq(TbPlatformValidationRun::getCreateUserId, actorId)
                .eq(TbPlatformValidationRun::getRequestId, requestId));
    }

    private PlatformDeliveryObservationDTO ref(TbPlatformValidationRun row, Long workspaceId) {
        if (row == null || !OBSERVATION_TYPE.equals(row.getRunType())
                || !Objects.equals(row.getWorkspaceId(), workspaceId) || Boolean.TRUE.equals(row.getPassed())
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
                    || !Objects.equals(evidence.adapterKey(), row.getAdapterKey())
                    || !Objects.equals(evidence.adapterVersion(), row.getAdapterVersion())
                    || (row.getAdapterVersion() != null && row.getAdapterVersion() <= 0)
                    || row.getRuleVersion() == null || row.getSceneVersion() == null
                    || row.getRequestId() == null || row.getAdapterKey() == null
                    || evidence.payloadHash() == null || evidence.receivedTime() == null
                    || !"draftSaved".equals(evidence.receiptType())
                    || !"saveDraft".equals(evidence.deliveryAction())) {
                throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
            }
            return new PlatformDeliveryObservationDTO(row.getId(), row.getRequestId(),
                    row.getSceneKey(), row.getRuleBundleId(), row.getRuleHash(), row.getRuleVersion(),
                    row.getSceneVersion(), row.getAdapterKey(), evidence, row.getCreateTime());
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.PLATFORM_VALIDATION_RUN_INVALID);
        }
    }
}
