package com.pip.studio.module.account.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountIdentityBindingEnum;
import com.pip.studio.common.enums.AccountAuthorizationStatusEnum;
import com.pip.studio.common.enums.PlatformRuleStatusEnum;
import com.pip.studio.common.enums.PlatformRuleTestGrantStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformRuleCanary;
import com.pip.studio.module.account.entity.TbPlatformRuleVerification;
import com.pip.studio.module.account.mapper.TbPlatformRuleBundleMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleCanaryMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleReviewMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleTransitionMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleVerificationMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleTestGrantMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.mapper.TbPlatformValidationRunMapper;
import com.pip.studio.module.account.model.dto.PlatformRuleCanaryDTO;
import com.pip.studio.module.account.model.dto.AccountConnectionStateDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO;
import com.pip.studio.module.account.model.form.PlatformRuleCanaryApproveForm;
import com.pip.studio.module.account.model.form.PlatformRuleCanaryRevokeForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.publish.service.PublishDeliveryEvidenceQueryService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RULE_ACTIVATE;

/** 单账号灰度治理；未知应用协议、过期证据或执行器版本不匹配时立即拒绝。 */
@Service
@RequiredArgsConstructor
public class PlatformRuleCanaryService {
    /** 当前灰度事实状态。 */
    private static final String ACTIVE = "active";
    /** 撤销后的历史状态。 */
    private static final String REVOKED = "revoked";
    /** 单次治理事务超时，单位秒。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;

    private final TbPlatformSceneMapper scenes;
    private final TbPlatformRuleBundleMapper ruleRows;
    private final TbPlatformRuleVerificationMapper verifications;
    private final TbPlatformRuleTransitionMapper transitions;
    private final TbPlatformRuleReviewMapper reviews;
    private final TbPlatformValidationRunMapper runs;
    private final TbPlatformRuleTestGrantMapper testGrants;
    private final TbPlatformRuleCanaryMapper canaries;
    private final PlatformRuleService rules;
    private final SocialPlatformCatalogService catalog;
    private final AccountConnectionStateQueryService connections;
    private final PlatformConfigDependencyQueryService dependencies;
    private final PublishDeliveryEvidenceQueryService publishEvidence;
    private final AdminPermissionService adminPermissions;
    private final WorkspaceService workspaces;
    private final AuditLogService audit;
    private final Validator validator;

    /**
     * 独立批准仅原验证账号的灰度；规则 CAS 与场景指针在同一事务推进。
     *
     * @param actor 具有激活职责、且不是原编辑/提交/评审/验证人的管理员
     * @param form 冻结版本、签署引用、指定受众与原请求
     * @return 持久灰度事实，不代表全 Workspace 或全实例已开放
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformRuleCanaryDTO approve(CurrentUserIdentity actor, PlatformRuleCanaryApproveForm form) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_ACTIVATE);
        requireForm(form);
        workspaces.requirePermission(form.workspaceId(), actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        String hash = DigestUtil.sha256Hex(JsonPayloads.toJsonString(form));
        var prior = byRequestRow(actor.userId(), form.requestId());
        if (prior != null) {
            return replay(prior, hash);
        }
        var scene = scenes.lockBySceneKey(form.sceneKey());
        if (scene == null || !Objects.equals(scene.getVersion(), form.expectedSceneVersion())
                || Boolean.TRUE.equals(scene.getEmergencyDisabled()) || scene.getCanaryRuleBundleId() != null
                || canaries.activeForScene(form.sceneKey()) != null) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        var locked = ruleRows.lockForGovernance(form.ruleBundleId());
        var rule = rules.rule(form.ruleBundleId());
        var verification = verifications.selectById(form.verificationId());
        var source = verification == null ? null : transitions.selectById(verification.getTransitionId());
        var review = source == null ? null : reviews.selectById(source.getReviewId());
        var receipt = review == null ? null : runs.selectById(review.getControlledReceiptRunId());
        var originalGrant = receipt == null ? null : testGrants.selectById(receipt.getTestGrantId());
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (locked == null || verification == null || source == null || review == null
                || receipt == null || originalGrant == null
                || !Objects.equals(locked.getSceneKey(), form.sceneKey())
                || !Objects.equals(locked.getVersion(), form.expectedRuleVersion())
                || !Objects.equals(locked.getRuleHash(), form.expectedRuleHash())
                || !PlatformRuleStatusEnum.VALIDATED.getValue().equals(locked.getStatus())
                || !Objects.equals(rule.ruleHash(), form.expectedRuleHash())
                || !Objects.equals(verification.getSceneKey(), form.sceneKey())
                || !Objects.equals(verification.getRuleBundleId(), form.ruleBundleId())
                || !Objects.equals(verification.getRuleHash(), form.expectedRuleHash())
                || !Objects.equals(verification.getWorkspaceId(), form.workspaceId())
                || !Objects.equals(verification.getPlatformAccountId(), form.platformAccountId())
                || !Objects.equals(verification.getSceneVersion(), form.expectedSceneVersion())
                || !Objects.equals(verification.getSourceRuleVersion(), source.getRuleVersionBefore())
                || !Objects.equals(verification.getTransitionId(), source.getId())
                || !Objects.equals(verification.getReviewId(), review.getId())
                || !Objects.equals(source.getSceneVersion(), form.expectedSceneVersion())
                || source.getRuleVersionAfter() == null
                || !Objects.equals(source.getRuleVersionAfter() + 1, locked.getVersion())
                || !Objects.equals(source.getRuleBundleId(), locked.getId())
                || !Objects.equals(source.getSceneKey(), form.sceneKey())
                || !Objects.equals(source.getRuleHash(), form.expectedRuleHash())
                || !Objects.equals(review.getId(), source.getReviewId())
                || !PlatformRuleStatusEnum.IN_REVIEW.getValue().equals(source.getAfterStatus())
                || !Objects.equals(verification.getAdapterKey(), rule.spec().adapterKey())
                || !Objects.equals(receipt.getWorkspaceId(), form.workspaceId())
                || !Objects.equals(receipt.getPlatformAccountId(), form.platformAccountId())
                || !Objects.equals(receipt.getRuleBundleId(), form.ruleBundleId())
                || !Objects.equals(receipt.getRuleHash(), form.expectedRuleHash())
                || !Objects.equals(receipt.getAdapterVersion(), verification.getAdapterVersion())
                || !Objects.equals(originalGrant.getId(), receipt.getTestGrantId())
                || !Objects.equals(originalGrant.getWorkspaceId(), form.workspaceId())
                || !Objects.equals(originalGrant.getSceneKey(), form.sceneKey())
                || !Objects.equals(originalGrant.getPlatformAccountId(), form.platformAccountId())
                || !Objects.equals(originalGrant.getRuleBundleId(), form.ruleBundleId())
                || !Objects.equals(originalGrant.getRuleHash(), form.expectedRuleHash())
                || !PlatformRuleTestGrantStatusEnum.ISSUED.getValue().equals(originalGrant.getStatus())
                || verification.getVerifiedAtUtc() == null || verification.getVerifiedAtUtc().isAfter(now)
                || verification.getValidUntilUtc() == null || !verification.getValidUntilUtc().isAfter(now)
                || Objects.equals(locked.getCreateUserId(), actor.userId())
                || Objects.equals(source.getEditorUserId(), actor.userId())
                || Objects.equals(source.getCreateUserId(), actor.userId())
                || Objects.equals(review.getCreateUserId(), actor.userId())
                || Objects.equals(verification.getCreateUserId(), actor.userId())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "验证范围、身份或当前版本不能用于灰度");
        }
        var account = connections.state(context(form.workspaceId(), actor.userId()), form.platformAccountId());
        String applicationHash = requireApplicationHash(scene.getPlatformKey(), account, rule);
        var currentScene = catalog.scene(form.sceneKey());
        connections.requireRuleTarget(context(form.workspaceId(), actor.userId()), form.platformAccountId(),
                currentScene, rule, originalGrant.getProtocolBindingSnapshotJson());
        var dependency = dependencies.inspect(currentScene, rule.spec());
        if (!Objects.equals(applicationHash, verification.getApplicationHash())
                || !Objects.equals(applicationHash, originalGrant.getExternalIdentityHash())
                || !Objects.equals(account.account().identityVersion(), originalGrant.getIdentityVersion())
                || !Objects.equals(account.account().authVersion(), originalGrant.getAuthVersion())
                || !Objects.equals(account.credential().credentialVersion(), originalGrant.getCredentialVersion())
                || !dependency.platformIdentitySupported() || !dependency.missingCapabilities().isEmpty()
                || !Objects.equals(dependency.adapterVersion(), verification.getAdapterVersion())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "应用身份或本实例适配器不在原验证范围");
        }
        if ("submit".equals(scene.getDeliveryAction())) {
            if (verification.getProviderStatusReceiptId() == null
                    || !"controlledSubmissionReceipt".equals(receipt.getRunType())) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "投稿验证缺少独立审核结果");
            }
            var status = publishEvidence.inspectSubmissionStatus(actor, form.workspaceId(),
                    receipt.getAttemptId(), form.ruleBundleId(), form.expectedRuleHash());
            if (!Objects.equals(status.acceptedReceiptId(), receipt.getReceiptId())
                    || !Objects.equals(status.providerReceiptId(), verification.getProviderStatusReceiptId())) {
                throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "投稿最新审核结果已变化，不能灰度");
            }
        } else if (verification.getProviderStatusReceiptId() != null
                || !"controlledDraftReceipt".equals(receipt.getRunType())) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "受控回执类型与原验证不一致");
        }
        var row = new TbPlatformRuleCanary();
        row.setSceneKey(form.sceneKey());
        row.setWorkspaceId(form.workspaceId());
        row.setPlatformAccountId(form.platformAccountId());
        row.setRuleBundleId(form.ruleBundleId());
        row.setRuleHash(form.expectedRuleHash());
        row.setVerificationId(form.verificationId());
        row.setTestGrantId(originalGrant.getId());
        row.setApplicationHash(applicationHash);
        row.setIdentityVersion(account.account().identityVersion());
        row.setAuthVersion(account.account().authVersion());
        row.setCredentialVersion(account.credential().credentialVersion());
        row.setAdapterVersion(dependency.adapterVersion());
        row.setValidUntilUtc(verification.getValidUntilUtc());
        row.setSceneVersion(form.expectedSceneVersion());
        row.setStatus(ACTIVE);
        row.setRequestId(form.requestId());
        row.setInputHash(hash);
        row.setReason(form.reason().strip());
        row.setCreateUserId(actor.userId());
        row.setUpdateUserId(actor.userId());
        if (ruleRows.advanceGovernance(form.ruleBundleId(), form.sceneKey(), form.expectedRuleHash(),
                form.expectedRuleVersion(), actor.userId(), PlatformRuleStatusEnum.VALIDATED.getValue(),
                PlatformRuleStatusEnum.CANARY.getValue()) != 1) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        if (scenes.setCanaryPointer(form.sceneKey(), form.expectedSceneVersion(),
                null, form.ruleBundleId(), actor.userId()) != 1) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        try {
            if (canaries.insert(row) != 1) {
                throw new BusinessException(Code.DB_EXCEPTION);
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        audit.recordSystemAction(actor.userId(), "platform_rule_canary", row.getId(),
                "socialPlatform.rule.canary.approve", PlatformRuleStatusEnum.VALIDATED.getValue(),
                PlatformRuleStatusEnum.CANARY.getValue(), "succeeded", String.valueOf(Code.SUCCESS.getCode()),
                JsonPayloads.objectNode().put("sceneKey", form.sceneKey())
                        .put("workspaceId", form.workspaceId()).put("accountId", form.platformAccountId())
                        .put("ruleBundleId", form.ruleBundleId()).put("verificationId", form.verificationId())
                        .put("validUntilUtc", row.getValidUntilUtc().toString())
                        .put("reason", row.getReason()));
        return ref(row);
    }

    /**
     * 撤销场景唯一灰度指针及其受众；已提交的第三方动作仍需继续查询结果。
     *
     * @param actor 值班发布管理员
     * @param form 当前受众记录、场景版本和原因
     * @return 已撤销的历史记录
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformRuleCanaryDTO revoke(CurrentUserIdentity actor, PlatformRuleCanaryRevokeForm form) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_ACTIVATE);
        requireForm(form);
        var scene = scenes.lockBySceneKey(form.sceneKey());
        var row = canaries.activeForScene(form.sceneKey());
        if (scene == null || row == null || !Objects.equals(row.getId(), form.canaryId())
                || !Objects.equals(scene.getVersion(), form.expectedSceneVersion())
                || !Objects.equals(scene.getCanaryRuleBundleId(), row.getRuleBundleId())) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        row.setStatus(REVOKED);
        row.setUpdateUserId(actor.userId());
        if (canaries.updateById(row) != 1) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        if (scenes.setCanaryPointer(form.sceneKey(), form.expectedSceneVersion(),
                row.getRuleBundleId(), null, actor.userId()) != 1) {
            throw new BusinessException(Code.PLATFORM_VERSION_CONFLICT);
        }
        audit.recordSystemAction(actor.userId(), "platform_rule_canary", row.getId(),
                "socialPlatform.rule.canary.revoke", ACTIVE, REVOKED, "succeeded",
                String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("sceneKey", form.sceneKey()).put("ruleBundleId", row.getRuleBundleId())
                        .put("workspaceId", row.getWorkspaceId()).put("accountId", row.getPlatformAccountId())
                        .put("reason", form.reason().strip()));
        return ref(row);
    }

    /**
     * 查询场景当前灰度记录；仅账号完全匹配且原验证、应用、执行器均仍有效才返回规则。
     * 账号不在受众时返回 null，目标受众失效时抛错而不回退旧规则。
     *
     * @param scene 当前场景快照
     * @param context 原操作者所属 Workspace
     * @param accountId 明确账号 ID
     * @return 受众规则，或非受众时为空
     */
    public PlatformSceneRuleRefDTO forTarget(PlatformSceneRefDTO scene, WorkspaceRequestContext context, Long accountId) {
        if (scene.canaryRuleBundleId() == null) {
            return null;
        }
        var row = canaries.activeForScene(scene.sceneKey());
        if (row == null || !Objects.equals(row.getRuleBundleId(), scene.canaryRuleBundleId())) {
            throw new BusinessException(Code.PLATFORM_RULE_INVALID);
        }
        if (!Objects.equals(row.getWorkspaceId(), context.getWorkspaceId())
                || !Objects.equals(row.getPlatformAccountId(), accountId)) {
            return null;
        }
        var verification = verifications.selectById(row.getVerificationId());
        var originalGrant = testGrants.selectById(row.getTestGrantId());
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (!Objects.equals(row.getSceneVersion(), scene.version()) || scene.emergencyDisabled()
                || verification == null || originalGrant == null
                || !Objects.equals(originalGrant.getWorkspaceId(), row.getWorkspaceId())
                || !Objects.equals(originalGrant.getPlatformAccountId(), row.getPlatformAccountId())
                || !Objects.equals(originalGrant.getRuleBundleId(), row.getRuleBundleId())
                || !Objects.equals(originalGrant.getRuleHash(), row.getRuleHash())
                || !PlatformRuleTestGrantStatusEnum.ISSUED.getValue().equals(originalGrant.getStatus())
                || !Objects.equals(verification.getWorkspaceId(), row.getWorkspaceId())
                || !Objects.equals(verification.getPlatformAccountId(), row.getPlatformAccountId())
                || !Objects.equals(verification.getRuleBundleId(), row.getRuleBundleId())
                || !Objects.equals(verification.getRuleHash(), row.getRuleHash())
                || !Objects.equals(verification.getApplicationHash(), row.getApplicationHash())
                || !Objects.equals(verification.getAdapterVersion(), row.getAdapterVersion())
                || !Objects.equals(verification.getValidUntilUtc(), row.getValidUntilUtc())
                || row.getValidUntilUtc() == null || !row.getValidUntilUtc().isAfter(now)) {
            throw new BusinessException(Code.PLATFORM_RULE_NOT_ACTIVE);
        }
        var rule = rules.rule(row.getRuleBundleId());
        if (!PlatformRuleStatusEnum.CANARY.getValue().equals(rule.status())
                || !Objects.equals(rule.sceneKey(), scene.sceneKey())
                || !Objects.equals(rule.ruleHash(), row.getRuleHash())) {
            throw new BusinessException(Code.PLATFORM_RULE_NOT_ACTIVE);
        }
        var account = connections.state(context, accountId);
        connections.requireRuleTarget(context, accountId, scene, rule, originalGrant.getProtocolBindingSnapshotJson());
        if (!Objects.equals(account.account().identityVersion(), row.getIdentityVersion())
                || !Objects.equals(account.account().authVersion(), row.getAuthVersion())
                || !Objects.equals(account.credential().credentialVersion(), row.getCredentialVersion())
                || !Objects.equals(row.getApplicationHash(), requireApplicationHash(scene.platformKey(), account, rule))) {
            throw new BusinessException(Code.PLATFORM_RULE_NOT_ACTIVE);
        }
        var dependency = dependencies.inspect(scene, rule.spec());
        if (!dependency.platformIdentitySupported() || !dependency.missingCapabilities().isEmpty()
                || !Objects.equals(dependency.adapterVersion(), row.getAdapterVersion())) {
            throw new BusinessException(Code.PLATFORM_RULE_NOT_ACTIVE);
        }
        return rule;
    }

    /**
     * Worker 短事务先锁场景，再锁当前受众与原资格；后续须重新读取场景并调用 forTarget 核对冻结包。
     * 锁只覆盖副作用前的检查，不跨越第三方网络请求。
     *
     * @param sceneKey 冻结目标场景
     * @param context 冻结目标空间
     * @param accountId 冻结目标账号
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void lockForExternalEffect(String sceneKey, WorkspaceRequestContext context, Long accountId) {
        if (sceneKey == null || context == null || context.getWorkspaceId() == null || accountId == null
                || scenes.lockForEffect(sceneKey) == null) {
            throw new BusinessException(Code.PLATFORM_RULE_NOT_ACTIVE);
        }
        var rowId = canaries.lockForEffect(sceneKey, context.getWorkspaceId(), accountId);
        if (rowId == null) {
            return;
        }
        var row = canaries.selectById(rowId);
        if (row == null || row.getTestGrantId() == null
                || !Objects.equals(testGrants.lockForEffect(context.getWorkspaceId(), row.getTestGrantId()),
                    row.getTestGrantId())) {
            throw new BusinessException(Code.PLATFORM_RULE_NOT_ACTIVE);
        }
    }

    /**
     * 管理员按原请求键回查批准记录，网络不明时不换键重试。
     *
     * @param actor 原批准人
     * @param workspaceId 原受众 Workspace
     * @param requestId 原请求 UUID
     * @return 记录原始状态或撤销后的当前状态
     */
    public PlatformRuleCanaryDTO byRequest(CurrentUserIdentity actor, Long workspaceId, String requestId) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ);
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        var row = byRequestRow(actor.userId(), requestId);
        if (row == null || !Objects.equals(row.getWorkspaceId(), workspaceId)) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID);
        }
        return ref(row);
    }

    /**
     * 管理员读取当前场景唯一灰度受众；无记录时返回空。
     *
     * @param actor 有平台读取和受众空间发布读取权的管理员
     * @param sceneKey 稳定场景键
     * @return 当前记录，过期仍可供撤销，不据此推断可投递
     */
    public PlatformRuleCanaryDTO current(CurrentUserIdentity actor, String sceneKey) {
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ);
        if (sceneKey == null || sceneKey.isBlank()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var row = canaries.activeForScene(sceneKey);
        if (row == null) {
            return null;
        }
        workspaces.requirePermission(row.getWorkspaceId(), actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        return ref(row);
    }

    private String requireApplicationHash(String platformKey, AccountConnectionStateDTO state,
            PlatformSceneRuleRefDTO rule) {
        var account = state.account();
        if (!Objects.equals(platformKey, account.platformKey())
                || !Objects.equals(rule.spec().connectionStrategyKey(), account.connectionStrategyKey())
                || !connections.verifiedAccountIdentityIsApplicationIdentity(
                    platformKey, account.connectionStrategyKey())
                || !AccountIdentityBindingEnum.PROVIDER_VERIFIED.getValue().equals(account.identityBinding())
                || !Objects.equals(account.externalAccountId(), account.verifiedExternalIdentity())
                || account.externalAccountId() == null || account.externalAccountId().isBlank()
                || !AccountAuthorizationStatusEnum.AUTHORIZED.getValue().equals(account.authStatus())
                || account.authExpiresAt() == null || !account.authExpiresAt().isAfter(LocalDateTime.now(ZoneOffset.UTC))
                || !account.scopes().containsAll(rule.spec().requiredScopes())
                || !state.connectionSupported()
                || !state.credential().canReadEncrypted() || !state.credentialCurrentlyValid()) {
            throw new BusinessException(Code.PLATFORM_REVIEW_INVALID, "当前账号应用身份或凭据证据不可核对");
        }
        return DigestUtil.sha256Hex(account.externalAccountId());
    }

    private WorkspaceRequestContext context(Long workspaceId, Long operatorId) {
        return WorkspaceRequestContext.builder().workspaceId(workspaceId).operatorUserId(operatorId)
                .requestSource("admin").build();
    }

    private TbPlatformRuleCanary byRequestRow(Long actorId, String requestId) {
        if (actorId == null || requestId == null
                || !requestId.matches("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return canaries.selectOne(Wrappers.<TbPlatformRuleCanary>lambdaQuery()
                .eq(TbPlatformRuleCanary::getCreateUserId, actorId)
                .eq(TbPlatformRuleCanary::getRequestId, requestId));
    }

    private PlatformRuleCanaryDTO replay(TbPlatformRuleCanary row, String hash) {
        if (!Objects.equals(row.getInputHash(), hash)) {
            throw new BusinessException(Code.PLATFORM_REVIEW_CONFLICT);
        }
        return ref(row);
    }

    private PlatformRuleCanaryDTO ref(TbPlatformRuleCanary row) {
        return new PlatformRuleCanaryDTO(row.getId(), row.getSceneKey(), row.getWorkspaceId(),
                row.getPlatformAccountId(), row.getRuleBundleId(), row.getRuleHash(), row.getVerificationId(),
                row.getTestGrantId(),
                row.getApplicationHash(), row.getIdentityVersion(), row.getAuthVersion(),
                row.getCredentialVersion(), row.getAdapterVersion(),
                row.getValidUntilUtc(), row.getSceneVersion(), row.getStatus(), row.getRequestId(),
                row.getReason(), row.getCreateUserId());
    }

    private void requireForm(Object form) {
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }
}
