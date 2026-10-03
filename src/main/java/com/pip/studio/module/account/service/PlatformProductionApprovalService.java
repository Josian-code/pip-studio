package com.pip.studio.module.account.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PlatformRuleStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformProductionApproval;
import com.pip.studio.module.account.entity.TbPlatformRuleBundle;
import com.pip.studio.module.account.entity.TbPlatformRuleTransition;
import com.pip.studio.module.account.entity.TbPlatformRuleVerification;
import com.pip.studio.module.account.entity.TbPlatformScene;
import com.pip.studio.module.account.mapper.TbPlatformProductionApprovalMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleBundleMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleTransitionMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleVerificationMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.model.dto.PlatformProductionApprovalDTO;
import com.pip.studio.module.account.model.form.PlatformProductionApproveForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RULE_ACTIVATE;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW;

/** 正式上线范围批准 Owner；私有原件读取在数据库事务外，不扩大单账号验证事实。 */
@Service
@RequiredArgsConstructor
public class PlatformProductionApprovalService {
    /** 批准使用窗口上限，单位天；过期不追溯撤销已完成上线。 */
    private static final int MAX_VALID_DAYS = 30;
    /** 纯数据库审批事务超时，单位秒。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;
    private final AdminPermissionService permissions;
    private final WorkspaceService workspaces;
    private final TbPlatformProductionApprovalMapper approvals;
    private final TbPlatformSceneMapper scenes;
    private final TbPlatformRuleBundleMapper rules;
    private final TbPlatformRuleVerificationMapper verifications;
    private final TbPlatformRuleTransitionMapper transitions;
    private final PlatformEvidenceArtifactService artifacts;
    private final PlatformRuleService ruleService;
    private final SocialPlatformCatalogService catalog;
    private final PlatformConfigDependencyQueryService dependencies;
    private final AuditLogService audit;
    private final PlatformTransactionManager transactionManager;
    private final Validator validator;

    /**
     * 明确签署全部兼容且各自已授权账号的开放范围；原件必须由另一管理员提交。
     *
     * @param actor 同时具有独立评审及激活职责的管理员
     * @param form 原规则 CAS、原验证、覆盖/部署原件和明确确认
     * @return 永久批准记录；不激活规则，不发送内容
     */
    public PlatformProductionApprovalDTO approve(CurrentUserIdentity actor, PlatformProductionApproveForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_REVIEW, SOCIAL_PLATFORM_RULE_ACTIVATE);
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(form.workspaceId(), actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        String inputHash = DigestUtil.sha256Hex(JsonPayloads.toJsonString(form));
        var previous = find(actor.userId(), form.requestId());
        if (previous != null) return replay(previous, inputHash);
        artifacts.reviewReference(actor, form.workspaceId(), form.artifactId(),
                form.artifactUploaderId(), form.artifactHash());
        artifacts.readVerified(actor, form.workspaceId(), form.artifactId());
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setTimeout(TRANSACTION_TIMEOUT_SECONDS);
        try {
            return transaction.execute(status -> {
                var scene = scenes.lockBySceneKey(form.sceneKey());
                var rule = rules.lockForGovernance(form.ruleBundleId());
                var winner = find(actor.userId(), form.requestId());
                if (winner != null) return replay(winner, inputHash);
                var now = LocalDateTime.now(ZoneOffset.UTC);
                if (scene == null || rule == null || scene.getPlatformKey().startsWith("test_")
                        || !Objects.equals(scene.getSceneKey(), rule.getSceneKey())
                        || !Objects.equals(scene.getVersion(), form.expectedSceneVersion())
                        || !Objects.equals(rule.getVersion(), form.expectedRuleVersion())
                        || !Objects.equals(rule.getRuleHash(), form.expectedRuleHash())
                        || Boolean.TRUE.equals(scene.getEmergencyDisabled())
                        || !(PlatformRuleStatusEnum.VALIDATED.getValue().equals(rule.getStatus())
                            || PlatformRuleStatusEnum.CANARY.getValue().equals(rule.getStatus())
                            || PlatformRuleStatusEnum.RETIRED.getValue().equals(rule.getStatus()))
                        || !form.validUntilUtc().isAfter(now)
                        || form.validUntilUtc().isAfter(now.plusDays(MAX_VALID_DAYS))) {
                    throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
                }
                var verification = verifications.selectById(form.verificationId());
                if (verification == null || !Objects.equals(verification.getWorkspaceId(), form.workspaceId())
                        || !Objects.equals(verification.getSceneKey(), scene.getSceneKey())
                        || !Objects.equals(verification.getRuleBundleId(), rule.getId())
                        || !Objects.equals(verification.getRuleHash(), rule.getRuleHash())
                        || !Objects.equals(verification.getAdapterKey(), rule.getAdapterKey())
                        || verification.getValidUntilUtc() == null
                        || form.validUntilUtc().isAfter(verification.getValidUntilUtc())
                        || !PlatformRuleStatusEnum.RETIRED.getValue().equals(rule.getStatus())
                            && !Objects.equals(verification.getSceneVersion(), scene.getVersion())) {
                    throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "原单账号验证与本次上线范围不匹配");
                }
                var source = transitions.selectById(verification.getTransitionId());
                if (source == null || source.getEditorUserId() == null
                        || Objects.equals(actor.userId(), rule.getCreateUserId())
                        || Objects.equals(actor.userId(), rule.getUpdateUserId())
                        || Objects.equals(actor.userId(), source.getEditorUserId())
                        || Objects.equals(actor.userId(), source.getCreateUserId())
                        || Objects.equals(actor.userId(), verification.getCreateUserId())) {
                    throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "上线批准必须独立于原编辑、提交和验证");
                }
                artifacts.reviewReference(actor, form.workspaceId(), form.artifactId(),
                        form.artifactUploaderId(), form.artifactHash());
                checkDependency(scene, rule, verification.getAdapterVersion());
                var row = new TbPlatformProductionApproval();
                row.setWorkspaceId(form.workspaceId());
                row.setSceneKey(form.sceneKey());
                row.setRuleBundleId(form.ruleBundleId());
                row.setRuleHash(form.expectedRuleHash());
                row.setRuleVersion(form.expectedRuleVersion());
                row.setSceneVersion(form.expectedSceneVersion());
                row.setVerificationId(form.verificationId());
                row.setAdapterVersion(verification.getAdapterVersion());
                row.setArtifactId(form.artifactId());
                row.setArtifactHash(form.artifactHash());
                row.setArtifactUploaderId(form.artifactUploaderId());
                row.setAccountCoverageNote(form.accountCoverageNote().strip());
                row.setWorkerDeploymentNote(form.workerDeploymentNote().strip());
                row.setValidUntilUtc(form.validUntilUtc());
                row.setRequestId(form.requestId());
                row.setInputHash(inputHash);
                row.setReason(form.reason().strip());
                row.setCreateUserId(actor.userId());
                if (approvals.insert(row) != 1) throw new BusinessException(Code.DB_EXCEPTION);
                audit.recordSystemAction(actor.userId(), "platform_production_approval", row.getId(),
                        "socialPlatform.production.approve", "unapproved", "approved", "succeeded",
                        String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                                .put("sceneKey", row.getSceneKey()).put("ruleBundleId", row.getRuleBundleId())
                                .put("verificationId", row.getVerificationId()).put("artifactId", row.getArtifactId())
                                .put("artifactHash", row.getArtifactHash()).put("requestId", row.getRequestId())
                                .put("scope", "allCompatibleAuthorizedAccounts"));
                return ref(approvals.selectById(row.getId()));
            });
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.PLATFORM_REVIEW_CONFLICT, "批准结果可能已保存，请按原请求键回查");
        }
    }

    /** 按明确 Workspace 和记录 ID 读取批准，不自动续期或改变范围。 */
    public PlatformProductionApprovalDTO byId(CurrentUserIdentity actor, Long workspaceId, Long approvalId) {
        return ref(read(actor, workspaceId, approvals.selectById(approvalId)));
    }

    /** 原批准人按永久请求 UUID 恢复结果，未观察到记录时不替客户端新建批准。 */
    public PlatformProductionApprovalDTO byRequest(CurrentUserIdentity actor, Long workspaceId, String requestId) {
        if (requestId == null || !requestId.matches("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return ref(read(actor, workspaceId, find(actor.userId(), requestId)));
    }

    /** 激活/回滚事务内核对原 CAS 批准；批准不能跨版本、验证或适配器复用。 */
    public void requireActivation(CurrentUserIdentity actor, Long approvalId, TbPlatformScene scene,
            TbPlatformRuleBundle rule, TbPlatformRuleVerification verification) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_ACTIVATE);
        var row = usable(actor, approvalId, scene, rule);
        if (!Objects.equals(row.getWorkspaceId(), verification.getWorkspaceId())
                || !Objects.equals(row.getVerificationId(), verification.getId())
                || !Objects.equals(row.getAdapterVersion(), verification.getAdapterVersion())
                || !Objects.equals(row.getSceneVersion(), scene.getVersion())
                || !Objects.equals(row.getRuleVersion(), rule.getVersion())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "上线批准已不匹配当前治理版本");
        }
    }

    /** 开放目录/场景时核对当前 active 转移确实消费了该批准，拒绝手工 active 旁路。 */
    public void requireOpening(CurrentUserIdentity actor, Long approvalId, TbPlatformScene scene,
            TbPlatformRuleBundle rule) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_ACTIVATE);
        var row = usable(actor, approvalId, scene, rule);
        var event = transitions.selectOne(Wrappers.<TbPlatformRuleTransition>lambdaQuery()
                .eq(TbPlatformRuleTransition::getWorkspaceId, row.getWorkspaceId())
                .eq(TbPlatformRuleTransition::getSceneKey, scene.getSceneKey())
                .eq(TbPlatformRuleTransition::getRuleBundleId, rule.getId())
                .eq(TbPlatformRuleTransition::getAfterStatus, PlatformRuleStatusEnum.ACTIVE.getValue())
                .orderByDesc(TbPlatformRuleTransition::getId).last("LIMIT 1"));
        if (!PlatformRuleStatusEnum.ACTIVE.getValue().equals(rule.getStatus())
                || !Objects.equals(scene.getCurrentRuleBundleId(), rule.getId())
                || event == null || !Objects.equals(event.getProductionApprovalId(), row.getId())
                || !Objects.equals(event.getRuleHash(), row.getRuleHash())
                || !Objects.equals(event.getRuleVersionBefore(), row.getRuleVersion())
                || !Objects.equals(event.getRuleVersionAfter(), rule.getVersion())
                || !Objects.equals(event.getSceneVersion(), row.getSceneVersion())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "当前规则没有对应的正式上线批准转移");
        }
    }

    private TbPlatformProductionApproval usable(CurrentUserIdentity actor, Long id, TbPlatformScene scene,
            TbPlatformRuleBundle rule) {
        if (id == null || scene == null || rule == null || scene.getPlatformKey().startsWith("test_")) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "真实平台必须明确指定正式上线批准");
        }
        var row = approvals.selectById(id);
        if (row == null || !Objects.equals(row.getSceneKey(), scene.getSceneKey())
                || !Objects.equals(rule.getSceneKey(), scene.getSceneKey())
                || !Objects.equals(row.getRuleBundleId(), rule.getId())
                || !Objects.equals(row.getRuleHash(), rule.getRuleHash())
                || row.getValidUntilUtc() == null
                || !row.getValidUntilUtc().isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "正式上线批准不存在、已过期或不匹配");
        }
        workspaces.requirePermission(row.getWorkspaceId(), actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        if (Boolean.TRUE.equals(scene.getEmergencyDisabled())) {
            throw new BusinessException(Code.PLATFORM_SCENE_EMERGENCY_DISABLED);
        }
        checkDependency(scene, rule, row.getAdapterVersion());
        return row;
    }

    private void checkDependency(TbPlatformScene scene, TbPlatformRuleBundle rule, Integer adapterVersion) {
        var dependency = dependencies.inspect(catalog.scene(scene.getSceneKey()), rule.getId(),
                ruleService.rule(rule.getId()).spec());
        if (!dependency.platformIdentitySupported() || !dependency.missingCapabilities().isEmpty()
                || !Objects.equals(dependency.adapterVersion(), adapterVersion)) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "当前实例依赖与上线批准不兼容");
        }
    }

    private TbPlatformProductionApproval read(CurrentUserIdentity actor, Long workspaceId,
            TbPlatformProductionApproval row) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        if (row == null || !Objects.equals(row.getWorkspaceId(), workspaceId)) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        return row;
    }

    private TbPlatformProductionApproval find(Long actorId, String requestId) {
        return approvals.selectOne(Wrappers.<TbPlatformProductionApproval>lambdaQuery()
                .eq(TbPlatformProductionApproval::getCreateUserId, actorId)
                .eq(TbPlatformProductionApproval::getRequestId, requestId));
    }

    private PlatformProductionApprovalDTO replay(TbPlatformProductionApproval row, String inputHash) {
        if (!Objects.equals(row.getInputHash(), inputHash)) throw new BusinessException(Code.PLATFORM_REVIEW_CONFLICT);
        return ref(row);
    }

    private PlatformProductionApprovalDTO ref(TbPlatformProductionApproval row) {
        return new PlatformProductionApprovalDTO(row.getId(), row.getWorkspaceId(), row.getSceneKey(),
                row.getRuleBundleId(), row.getRuleHash(), row.getRuleVersion(), row.getSceneVersion(),
                row.getVerificationId(), row.getAdapterVersion(), row.getArtifactId(), row.getArtifactHash(),
                row.getArtifactUploaderId(), row.getAccountCoverageNote(), row.getWorkerDeploymentNote(),
                row.getValidUntilUtc(), row.getRequestId(), row.getReason(), row.getCreateUserId(), row.getCreateTime());
    }
}
