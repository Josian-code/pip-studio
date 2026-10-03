package com.pip.studio.module.account.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountAuthorizationStatusEnum;
import com.pip.studio.common.enums.AccountIdentityBindingEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.enums.PlatformRuleStatusEnum;
import com.pip.studio.common.enums.PlatformRuleTestGrantStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.entity.TbPlatformRuleTestGrant;
import com.pip.studio.module.account.mapper.TbPlatformRuleBundleMapper;
import com.pip.studio.module.account.mapper.TbPlatformRuleTestGrantMapper;
import com.pip.studio.module.account.mapper.TbPlatformSceneMapper;
import com.pip.studio.module.account.model.dto.PlatformRuleTestGrantDTO;
import com.pip.studio.module.account.model.form.PlatformRuleTestGrantIssueForm;
import com.pip.studio.module.account.model.form.PlatformRuleTestGrantRevokeForm;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.regex.Pattern;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_EVIDENCE_EDIT;

/** account Owner 签发可撤销的受限联调资格；资格本身不开放草稿规则或触发投递。 */
@Service
@RequiredArgsConstructor
public class PlatformRuleTestGrantService {
    /** 生产受控资格只允许服务端草稿动作，不能借资格提交真实公开投稿。 */
    private static final String TEST_ACTION = PlatformDeliveryActionEnum.SAVE_DRAFT.getValue();
    /** 异构投稿模拟只在 test profile 下对精确平台和适配器开放。 */
    private static final String REVIEW_PLATFORM = "test_review";
    private static final String REVIEW_ADAPTER = "test_review_adapter";
    /** 无远端授权的接力资格仅用于精确隔离材料协议，不能开放真实平台。 */
    private static final String HANDOFF_PLATFORM = "test_handoff";
    private static final String HANDOFF_ADAPTER = "test_handoff_adapter";
    private static final String HANDOFF_STRATEGY = "test_handoff_manual";
    /** 一个测试资格最短提前量，单位分钟。 */
    private static final int MIN_VALID_MINUTES = 5;
    /** 一个测试资格最长有效期，单位小时。 */
    private static final int MAX_VALID_HOURS = 24;
    /** 单页最大物理查询记录数。 */
    private static final int MAX_PAGE_SIZE = 50;
    /** 请求键只接受小写 UUID；与现有验证记录一致。 */
    private static final Pattern REQUEST_ID = Pattern.compile(
            "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");
    /** 账号外部身份只存摘要，不在管理员资格记录中复制明文。 */
    private static final String HASH_PATTERN = "[a-f0-9]{64}";
    /** 签发、撤销均为短事务，单位秒。 */
    private static final int TRANSACTION_TIMEOUT_SECONDS = 30;

    private final AdminPermissionService permissions;
    private final WorkspaceService workspaces;
    private final AccountConnectionService connections;
    private final TbPlatformSceneMapper scenes;
    private final SocialPlatformCatalogService catalog;
    private final PlatformConfigDependencyQueryService dependencies;
    private final PlatformRuleService rules;
    private final TbPlatformRuleBundleMapper ruleRows;
    private final TbPlatformRuleTestGrantMapper grants;
    private final AuditLogService audit;
    private final Validator validator;
    private final ObjectMapper mapper;
    private final Environment environment;
    private final PlatformProtocolBindingService bindings;
    private final AccountConnectionStateQueryService connectionState;
    private final PlatformAccountIdentityService identities;

    /**
     * 由非原规则编辑者为自己的真实 Workspace/账号签发短期资格；不创建包、Job 或平台动作。
     *
     * @param actor 当前评审管理员，也是后续测试操作人
     * @param form 明确账号与场景/规则快照及失效时间
     * @return 可按原请求恢复的资格事实；不表示该规则已验证或可以发稿
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformRuleTestGrantDTO issue(CurrentUserIdentity actor, PlatformRuleTestGrantIssueForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_REVIEW);
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(form.workspaceId(), actor.userId(), WorkspacePermissionEnum.PUBLISH_WRITE);
        String inputHash = inputHash(form);
        var existing = grants.selectOne(Wrappers.<TbPlatformRuleTestGrant>lambdaQuery()
                .eq(TbPlatformRuleTestGrant::getCreateUserId, actor.userId())
                .eq(TbPlatformRuleTestGrant::getRequestId, form.requestId()));
        if (existing != null) {
            if (!Objects.equals(existing.getInputHash(), inputHash)) {
                throw new BusinessException(Code.PLATFORM_TEST_GRANT_REQUEST_CONFLICT);
            }
            return ref(existing, form.workspaceId());
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (form.validUntil().isBefore(now.plusMinutes(MIN_VALID_MINUTES))
                || form.validUntil().isAfter(now.plusHours(MAX_VALID_HOURS))) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID, "测试资格只能指定未来 5 分钟至 24 小时");
        }
        var scene = scenes.lockBySceneKey(form.sceneKey());
        var rule = rules.lockEvidenceRule(form.ruleBundleId());
        var author = ruleRows.selectById(form.ruleBundleId());
        if (scene == null || !Objects.equals(scene.getVersion(), form.expectedSceneVersion())
                || scene.getEmergencyDisabled() == null || scene.getEmergencyDisabled()
                || !allowedMode(scene.getDeliveryMode(), scene.getDeliveryAction())
                || !allowedTestAction(scene.getPlatformKey(), scene.getDeliveryAction(), rule.spec().adapterKey())
                || !Objects.equals(rule.sceneKey(), form.sceneKey())
                || !Objects.equals(rule.version(), form.expectedRuleVersion())
                || !Objects.equals(rule.ruleHash(), form.expectedRuleHash())
                || !PlatformRuleStatusEnum.DRAFT.getValue().equals(rule.status())
                || author == null || Objects.equals(author.getCreateUserId(), actor.userId())
                || Objects.equals(author.getUpdateUserId(), actor.userId())) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID, "场景、草稿规则或独立评审身份不符合条件");
        }
        var dependency = dependencies.inspect(catalog.scene(form.sceneKey()), rule.ruleBundleId(), rule.spec());
        if (!dependency.platformIdentitySupported() || dependency.adapterVersion() == null
                || !dependency.missingCapabilities().isEmpty()) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID, "本实例缺少该场景的准备或冻结投递代码能力");
        }
        var context = WorkspaceRequestContext.builder()
                .workspaceId(form.workspaceId()).operatorUserId(actor.userId()).requestSource("admin").build();
        boolean handoff = PlatformDeliveryActionEnum.HANDOFF.getValue().equals(scene.getDeliveryAction());
        var connection = handoff ? null : connections.state(context, form.platformAccountId());
        var account = handoff ? identities.snapshot(context, form.platformAccountId()) : connection.account();
        var binding = handoff ? null : bindings.resolve(catalog.scene(form.sceneKey()),
                rule.ruleBundleId(), rule.ruleHash(), rule.spec());
        if (!handoff && !AccountConnectionBindingService.sameTarget(binding,
                connectionState.binding(context, form.platformAccountId()))) {
            throw new BusinessException(Code.PLATFORM_PROTOCOL_BINDING_CHANGED);
        }
        if (handoff && (!Objects.equals(account.platformKey(), scene.getPlatformKey())
                || !HANDOFF_STRATEGY.equals(rule.spec().connectionStrategyKey())
                || !rule.spec().requiredScopes().isEmpty() || rule.spec().protocolBinding() != null)) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID);
        }
        if (!handoff && (!Objects.equals(account.platformKey(), scene.getPlatformKey())
                || !Objects.equals(account.connectionStrategyKey(), rule.spec().connectionStrategyKey())
                || !connection.connectionSupported() || !connection.credential().canReadEncrypted()
                || connection.credential().credentialVersion() == null
                || !connection.credentialCurrentlyValid()
                || connection.credentialValidUntil() == null
                || !connection.credentialValidUntil().isAfter(form.validUntil())
                || !AccountIdentityBindingEnum.PROVIDER_VERIFIED.getValue().equals(account.identityBinding())
                || account.verifiedExternalIdentity() == null || account.verifiedExternalIdentity().isBlank()
                || !Objects.equals(account.verifiedExternalIdentity(), account.externalAccountId())
                || !AccountAuthorizationStatusEnum.AUTHORIZED.getValue().equals(account.authStatus())
                || account.authExpiresAt() == null || !account.authExpiresAt().isAfter(form.validUntil())
                || !account.scopes().containsAll(rule.spec().requiredScopes()))) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID, "测试账号身份、连接与授权范围不符合规则");
        }
        var row = new TbPlatformRuleTestGrant();
        row.setWorkspaceId(form.workspaceId());
        row.setPlatformAccountId(account.id());
        row.setOperatorUserId(actor.userId());
        row.setPlatformKey(account.platformKey());
        row.setSceneKey(scene.getSceneKey());
        row.setSceneVersion(scene.getVersion());
        row.setRuleBundleId(rule.ruleBundleId());
        row.setRuleVersion(rule.version());
        row.setRuleHash(rule.ruleHash());
        row.setAdapterKey(rule.spec().adapterKey());
        row.setDeliveryAction(scene.getDeliveryAction());
        row.setIdentityVersion(account.identityVersion());
        row.setAuthVersion(account.authVersion());
        row.setCredentialVersion(handoff ? null : connection.credential().credentialVersion());
        row.setConnectionStrategyKey(handoff ? HANDOFF_STRATEGY : account.connectionStrategyKey());
        row.setProtocolBindingSnapshotJson(binding == null ? null : JsonPayloads.toJsonString(binding));
        row.setAuthorizedScopesJson(handoff ? "[]" : scopesJson(account.scopes()));
        row.setExternalIdentityHash(handoff ? null : DigestUtil.sha256Hex(account.verifiedExternalIdentity()));
        row.setAuthExpiresAt(handoff ? null : account.authExpiresAt());
        row.setValidUntil(form.validUntil());
        row.setStatus(PlatformRuleTestGrantStatusEnum.ISSUED.getValue());
        row.setRequestId(form.requestId());
        row.setInputHash(inputHash);
        row.setCreateUserId(actor.userId());
        row.setUpdateUserId(actor.userId());
        try {
            if (grants.insert(row) != 1) {
                throw new BusinessException(Code.DB_EXCEPTION);
            }
        } catch (DuplicateKeyException exception) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_CONFLICT,
                    "同一账号及规则已有未撤销的资格，或原请求键已使用");
        }
        audit.recordSystemAction(actor.userId(), "platform_rule_test_grant", row.getId(),
                "socialPlatform.rule.issueTestGrant", "missing", row.getStatus(),
                "succeeded", String.valueOf(Code.SUCCESS.getCode()), JsonPayloads.objectNode()
                        .put("workspaceId", row.getWorkspaceId()).put("platformAccountId", row.getPlatformAccountId())
                        .put("sceneKey", row.getSceneKey()).put("ruleBundleId", row.getRuleBundleId())
                        .put("ruleHash", row.getRuleHash()).put("requestId", row.getRequestId())
                        .put("validUntil", row.getValidUntil().toString()).put("reason", form.reason()));
        return ref(grants.selectById(row.getId()), form.workspaceId());
    }

    /**
     * 按原评审者的请求键只读恢复；须仍属于原 Workspace，不创建第二条资格或发稿。
     *
     * @param actor 当前读取管理员
     * @param workspaceId 原测试 Workspace
     * @param requestId 原请求 UUID
     * @return 脱敏资格事实
     */
    public PlatformRuleTestGrantDTO byRequest(CurrentUserIdentity actor, Long workspaceId, String requestId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || requestId == null || !REQUEST_ID.matcher(requestId).matches()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        var row = grants.selectOne(Wrappers.<TbPlatformRuleTestGrant>lambdaQuery()
                .eq(TbPlatformRuleTestGrant::getCreateUserId, actor.userId())
                .eq(TbPlatformRuleTestGrant::getRequestId, requestId));
        return ref(row, workspaceId);
    }

    /**
     * 供受控草稿证据登记读取原资格，不因现在已过期或随后撤销而抹去历史引用。
     *
     * @param actor 有证据维护职责的当前操作者
     * @param workspaceId 原测试空间
     * @param grantId 原受控资格 ID
     * @return 脱敏的原资格快照；不证明本次外部调用实际发生
     */
    public PlatformRuleTestGrantDTO evidenceReference(CurrentUserIdentity actor, Long workspaceId, Long grantId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_EVIDENCE_EDIT);
        if (workspaceId == null || workspaceId <= 0 || grantId == null || grantId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        return ref(grants.selectById(grantId), workspaceId);
    }

    /**
     * 只读核对原受控资格的历史身份；过期或撤销不抹去原签发事实。
     *
     * @param actor 有全局平台读取及目标空间发布读取权的管理员
     * @param workspaceId 原测试空间
     * @param grantId 原资格 ID
     * @return 不含外部身份、凭据或授权 scope 原文的历史快照
     */
    public PlatformRuleTestGrantDTO historicalReference(CurrentUserIdentity actor, Long workspaceId, Long grantId) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || grantId == null || grantId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        return ref(grants.selectById(grantId), workspaceId);
    }

    /**
     * 物理分页读取指定 Workspace 和规则版本的资格；不会跨租户枚举账号。
     *
     * @param actor 当前读取管理员
     * @param workspaceId 明确空间
     * @param sceneKey 明确场景
     * @param ruleBundleId 明确规则 ID
     * @param page 从一开始的页码
     * @param size 每页一至五十条
     * @return 脱敏历史与总数
     */
    public PageResponseVO<PlatformRuleTestGrantDTO> page(CurrentUserIdentity actor, Long workspaceId,
            String sceneKey, Long ruleBundleId, int page, int size) {
        permissions.require(actor, SOCIAL_PLATFORM_READ);
        if (workspaceId == null || workspaceId <= 0 || sceneKey == null || sceneKey.isBlank()
                || ruleBundleId == null || ruleBundleId <= 0 || page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(workspaceId, actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        var result = grants.selectPage(new Page<>(page, size), Wrappers.<TbPlatformRuleTestGrant>lambdaQuery()
                .eq(TbPlatformRuleTestGrant::getWorkspaceId, workspaceId)
                .eq(TbPlatformRuleTestGrant::getSceneKey, sceneKey)
                .eq(TbPlatformRuleTestGrant::getRuleBundleId, ruleBundleId)
                .orderByDesc(TbPlatformRuleTestGrant::getId));
        return new PageResponseVO<>(result.getRecords().stream().map(row -> ref(row, workspaceId)).toList(),
                result.getTotal());
    }

    /**
     * 目标创建或能力预览时从显式资格 ID 解析规则；由完整实时复核防止篡改规则引用。
     *
     * @param context 实际测试操作者和空间
     * @param grantId 客户端明确选择的资格 ID
     * @param accountId 指定目标账号
     * @param sceneKey 指定目标场景
     * @param action 场景声明的真实动作
     * @return 已通过实时复核的资格快照
     */
    public PlatformRuleTestGrantDTO requireForTarget(WorkspaceRequestContext context, Long grantId, Long accountId,
            String sceneKey, String action) {
        if (context == null || context.getWorkspaceId() == null || grantId == null || grantId <= 0) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID);
        }
        var row = grants.selectById(grantId);
        var grant = ref(row, context.getWorkspaceId());
        return requireUsable(context, grantId, accountId, sceneKey, grant.ruleBundleId(), grant.ruleHash(), action);
    }

    /**
     * 供后续发布 Owner 在准备、最终确认与每次外部调用前按明确 ID 复核资格；绝不凭本方法直接发稿。
     *
     * @param context 原 Workspace 和真实测试操作者
     * @param grantId 发布意图显式选中的资格 ID
     * @param accountId 冻结目标账号
     * @param sceneKey 冻结场景
     * @param ruleBundleId 冻结规则 ID
     * @param ruleHash 冻结规则摘要
     * @param action 冻结动作，当前只允许保存草稿
     * @return 同一空间内未撤销、未过期且与当前账号/规则一致的资格快照
     */
    @Transactional(readOnly = true)
    public PlatformRuleTestGrantDTO requireUsable(WorkspaceRequestContext context, Long grantId, Long accountId,
            String sceneKey, Long ruleBundleId, String ruleHash, String action) {
        return usable(context, grantId, accountId, sceneKey, ruleBundleId, ruleHash, action, false);
    }

    /**
     * Worker 的外部副作用检查事务中锁定资格，阻止并发撤销先于本次检查落库。
     *
     * @param context 原空间与实际测试操作者
     * @param grantId 冻结目标资格 ID
     * @param accountId 冻结账号 ID
     * @param sceneKey 冻结场景
     * @param ruleBundleId 冻结规则
     * @param ruleHash 冻结规则摘要
     * @param action 真实平台动作
     * @return 仍有效的资格快照；不持锁执行外部网络调用
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public PlatformRuleTestGrantDTO requireForExternalEffect(WorkspaceRequestContext context, Long grantId,
            Long accountId, String sceneKey, Long ruleBundleId, String ruleHash, String action) {
        return usable(context, grantId, accountId, sceneKey, ruleBundleId, ruleHash, action, true);
    }

    private PlatformRuleTestGrantDTO usable(WorkspaceRequestContext context, Long grantId, Long accountId,
            String sceneKey, Long ruleBundleId, String ruleHash, String action, boolean externalEffect) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null
                || grantId == null || grantId <= 0 || accountId == null || accountId <= 0
                || sceneKey == null || ruleBundleId == null || ruleHash == null || action == null) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID);
        }
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_WRITE);
        permissions.require(new CurrentUserIdentity(context.getOperatorUserId(), null, null),
                SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_REVIEW);
        if (externalEffect && !Objects.equals(grants.lockForEffect(context.getWorkspaceId(), grantId), grantId)) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID);
        }
        var row = grants.selectById(grantId);
        var grant = ref(row, context.getWorkspaceId());
        if (!PlatformRuleTestGrantStatusEnum.ISSUED.getValue().equals(grant.status())
                || !grant.validUntil().isAfter(LocalDateTime.now(ZoneOffset.UTC))
                || !Objects.equals(grant.operatorUserId(), context.getOperatorUserId())
                || !Objects.equals(grant.platformAccountId(), accountId)
                || !Objects.equals(grant.sceneKey(), sceneKey)
                || !Objects.equals(grant.ruleBundleId(), ruleBundleId)
                || !Objects.equals(grant.ruleHash(), ruleHash)
                || !Objects.equals(grant.deliveryAction(), action)
                || !allowedTestAction(grant.platformKey(), action, grant.adapterKey())) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID);
        }
        var scene = catalog.scene(sceneKey);
        var rule = rules.rule(ruleBundleId);
        if (isHandoffGrant(row)) {
            var account = identities.snapshot(context, accountId);
            if (!allowedMode(scene.deliveryMode(), action) || scene.emergencyDisabled()
                    || !Objects.equals(scene.platformKey(), grant.platformKey())
                    || !Objects.equals(scene.version(), grant.sceneVersion())
                    || !Objects.equals(scene.deliveryAction(), grant.deliveryAction())
                    || !Objects.equals(rule.sceneKey(), grant.sceneKey())
                    || !Objects.equals(rule.version(), grant.ruleVersion())
                    || !Objects.equals(rule.ruleHash(), grant.ruleHash())
                    || !PlatformRuleStatusEnum.DRAFT.getValue().equals(rule.status())
                    || !HANDOFF_ADAPTER.equals(rule.spec().adapterKey())
                    || !HANDOFF_STRATEGY.equals(rule.spec().connectionStrategyKey())
                    || rule.spec().protocolBinding() != null || !rule.spec().requiredScopes().isEmpty()
                    || !Objects.equals(account.platformKey(), grant.platformKey())
                    || account.identityVersion() != grant.identityVersion()
                    || account.authVersion() != grant.authVersion()) {
                throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID);
            }
            requireDependencies(scene, rule.spec());
            return grant;
        }
        var currentBinding = bindings.resolve(scene, rule.ruleBundleId(), rule.ruleHash(), rule.spec());
        if (!AccountConnectionBindingService.sameTarget(grant.protocolBinding(), currentBinding)
                || !AccountConnectionBindingService.sameTarget(grant.protocolBinding(), connectionState.binding(context, accountId))) {
            throw new BusinessException(Code.PLATFORM_PROTOCOL_BINDING_CHANGED);
        }
        var connection = connections.state(context, accountId);
        var account = connection.account();
        if (scene.emergencyDisabled()
                || !Objects.equals(scene.platformKey(), grant.platformKey())
                || !Objects.equals(scene.version(), grant.sceneVersion())
                || !Objects.equals(scene.deliveryAction(), grant.deliveryAction())
                || !Objects.equals(scene.deliveryMode(), PlatformDeliveryModeEnum.SERVER_API.getValue())
                || !Objects.equals(rule.sceneKey(), grant.sceneKey())
                || !Objects.equals(rule.version(), grant.ruleVersion())
                || !Objects.equals(rule.ruleHash(), grant.ruleHash())
                || !PlatformRuleStatusEnum.DRAFT.getValue().equals(rule.status())
                || !Objects.equals(rule.spec().adapterKey(), grant.adapterKey())
                || !Objects.equals(rule.spec().connectionStrategyKey(), grant.connectionStrategyKey())
                || !Objects.equals(account.platformKey(), grant.platformKey())
                || !Objects.equals(account.identityVersion(), grant.identityVersion())
                || !Objects.equals(account.authVersion(), grant.authVersion())
                || !Objects.equals(connection.credential().credentialVersion(), grant.credentialVersion())
                || !Objects.equals(account.connectionStrategyKey(), grant.connectionStrategyKey())
                || !AccountIdentityBindingEnum.PROVIDER_VERIFIED.getValue().equals(account.identityBinding())
                || account.verifiedExternalIdentity() == null
                || !Objects.equals(account.verifiedExternalIdentity(), account.externalAccountId())
                || !Objects.equals(DigestUtil.sha256Hex(account.verifiedExternalIdentity()),
                    row.getExternalIdentityHash())
                || !AccountAuthorizationStatusEnum.AUTHORIZED.getValue().equals(account.authStatus())
                || !connection.connectionSupported() || !connection.credential().canReadEncrypted()
                || !connection.credentialCurrentlyValid()
                || connection.credentialValidUntil() == null
                || !connection.credentialValidUntil().isAfter(grant.validUntil())
                || account.authExpiresAt() == null || !account.authExpiresAt().isAfter(grant.validUntil())
                || !Objects.equals(JsonPayloads.parseJson(scopesJson(account.scopes())),
                    JsonPayloads.parseJson(row.getAuthorizedScopesJson()))
                || !account.scopes().containsAll(rule.spec().requiredScopes())) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID);
        }
        var dependency = dependencies.inspect(scene, rule.ruleBundleId(), rule.spec());
        if (!dependency.platformIdentitySupported() || dependency.adapterVersion() == null
                || !dependency.missingCapabilities().isEmpty()) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID);
        }
        return grant;
    }

    private boolean allowedTestAction(String platformKey, String action, String adapterKey) {
        return TEST_ACTION.equals(action)
                || PlatformDeliveryActionEnum.SUBMIT.getValue().equals(action)
                    && REVIEW_PLATFORM.equals(platformKey) && REVIEW_ADAPTER.equals(adapterKey)
                    && environment.acceptsProfiles(Profiles.of("test"))
                    && !environment.acceptsProfiles(Profiles.of("prod"))
                || PlatformDeliveryActionEnum.HANDOFF.getValue().equals(action)
                    && HANDOFF_PLATFORM.equals(platformKey) && HANDOFF_ADAPTER.equals(adapterKey)
                    && environment.acceptsProfiles(Profiles.of("test & !prod"));
    }

    private boolean allowedMode(String mode, String action) {
        return PlatformDeliveryActionEnum.HANDOFF.getValue().equals(action)
                ? PlatformDeliveryModeEnum.CLIENT_HANDOFF.getValue().equals(mode)
                : PlatformDeliveryModeEnum.SERVER_API.getValue().equals(mode);
    }

    private boolean isHandoffGrant(TbPlatformRuleTestGrant row) {
        return row != null && HANDOFF_PLATFORM.equals(row.getPlatformKey())
                && HANDOFF_ADAPTER.equals(row.getAdapterKey())
                && HANDOFF_STRATEGY.equals(row.getConnectionStrategyKey())
                && PlatformDeliveryActionEnum.HANDOFF.getValue().equals(row.getDeliveryAction());
    }

    private void requireDependencies(com.pip.studio.module.account.model.dto.PlatformSceneRefDTO scene,
            com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO rule) {
        var dependency = dependencies.inspect(scene, null, rule);
        if (!dependency.platformIdentitySupported() || dependency.adapterVersion() == null
                || !dependency.missingCapabilities().isEmpty()) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID);
        }
    }

    /**
     * CAS 撤销仍在库中的资格，不影响已发生的发布请求与回执。
     *
     * @param actor 当前评审管理员
     * @param form 明确空间、资格、版本与原因
     * @return 保留原请求和历史的撤销后资格
     */
    @Transactional(rollbackFor = Exception.class, timeout = TRANSACTION_TIMEOUT_SECONDS)
    public PlatformRuleTestGrantDTO revoke(CurrentUserIdentity actor, PlatformRuleTestGrantRevokeForm form) {
        permissions.require(actor, SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_RULE_REVIEW);
        if (form == null || !validator.validate(form).isEmpty()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        workspaces.requirePermission(form.workspaceId(), actor.userId(), WorkspacePermissionEnum.PUBLISH_READ);
        if (grants.revoke(form.workspaceId(), form.grantId(), form.expectedVersion(), actor.userId(),
                PlatformRuleTestGrantStatusEnum.ISSUED.getValue(),
                PlatformRuleTestGrantStatusEnum.REVOKED.getValue()) != 1) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_CONFLICT);
        }
        var row = grants.selectById(form.grantId());
        audit.recordSystemAction(actor.userId(), "platform_rule_test_grant", form.grantId(),
                "socialPlatform.rule.revokeTestGrant", PlatformRuleTestGrantStatusEnum.ISSUED.getValue(),
                PlatformRuleTestGrantStatusEnum.REVOKED.getValue(), "succeeded", String.valueOf(Code.SUCCESS.getCode()),
                JsonPayloads.objectNode().put("workspaceId", form.workspaceId())
                        .put("sceneKey", row.getSceneKey()).put("ruleBundleId", row.getRuleBundleId())
                        .put("requestId", row.getRequestId()).put("reason", form.reason()));
        return ref(row, form.workspaceId());
    }

    private String inputHash(PlatformRuleTestGrantIssueForm form) {
        try {
            return DigestUtil.sha256Hex(mapper.writeValueAsString(form));
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID);
        }
    }

    private String scopesJson(java.util.List<String> scopes) {
        try {
            return mapper.writeValueAsString(scopes.stream().sorted().toList());
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID);
        }
    }

    private PlatformRuleTestGrantDTO ref(TbPlatformRuleTestGrant row, Long workspaceId) {
        var scopes = row == null ? null : JsonPayloads.parseJson(row.getAuthorizedScopesJson());
        boolean handoff = isHandoffGrant(row);
        if (row == null || !Objects.equals(row.getWorkspaceId(), workspaceId)
                || row.getValidUntil() == null
                || !handoff && (row.getAuthExpiresAt() == null
                    || !row.getAuthExpiresAt().isAfter(row.getValidUntil()))
                || row.getRuleHash() == null || !row.getRuleHash().matches(HASH_PATTERN)
                || !handoff && (row.getExternalIdentityHash() == null
                    || !row.getExternalIdentityHash().matches(HASH_PATTERN))
                || row.getInputHash() == null || !row.getInputHash().matches(HASH_PATTERN)
                || row.getIdentityVersion() == null || row.getIdentityVersion() <= 0
                || row.getAuthVersion() == null || row.getAuthVersion() <= 0
                || !handoff && (row.getCredentialVersion() == null || row.getCredentialVersion() < 0)
                || handoff && (row.getCredentialVersion() != null || row.getExternalIdentityHash() != null
                    || row.getAuthExpiresAt() != null || row.getProtocolBindingSnapshotJson() != null
                    || scopes == null || !scopes.isArray() || !scopes.isEmpty())
                || scopes == null || !scopes.isArray()
                || !scopes.isEmpty() && !java.util.stream.StreamSupport.stream(scopes.spliterator(), false)
                    .allMatch(value -> value.isTextual() && !value.asText().isBlank())
                || row.getCreateTime() == null || row.getVersion() == null
                || (!PlatformRuleTestGrantStatusEnum.ISSUED.getValue().equals(row.getStatus())
                    && !PlatformRuleTestGrantStatusEnum.REVOKED.getValue().equals(row.getStatus()))) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID);
        }
        return new PlatformRuleTestGrantDTO(row.getId(), row.getWorkspaceId(), row.getPlatformAccountId(),
                row.getOperatorUserId(), row.getPlatformKey(), row.getSceneKey(), row.getSceneVersion(),
                row.getRuleBundleId(), row.getRuleVersion(), row.getRuleHash(), row.getAdapterKey(),
                row.getDeliveryAction(), row.getIdentityVersion(), row.getAuthVersion(), row.getCredentialVersion(),
                row.getConnectionStrategyKey(), row.getAuthExpiresAt(), row.getValidUntil(), row.getStatus(),
                row.getRequestId(), row.getCreateUserId(), row.getVersion(), row.getCreateTime(), parseBinding(row));
    }

    private com.pip.studio.module.account.model.dto.PlatformProtocolBindingSnapshotDTO parseBinding(TbPlatformRuleTestGrant row) {
        if (row.getProtocolBindingSnapshotJson() == null) return null;
        try {
            return mapper.readValue(row.getProtocolBindingSnapshotJson(),
                    com.pip.studio.module.account.model.dto.PlatformProtocolBindingSnapshotDTO.class);
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.PLATFORM_TEST_GRANT_INVALID);
        }
    }
}
