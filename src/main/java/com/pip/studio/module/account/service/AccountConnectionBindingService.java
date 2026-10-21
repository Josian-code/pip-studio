package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AdminPermissionEnum;
import com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum;
import com.pip.studio.common.enums.PlatformRuleStatusEnum;
import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.account.entity.TbPlatformAccount;
import com.pip.studio.module.account.mapper.TbPlatformRuleBundleMapper;
import com.pip.studio.module.account.model.dto.AccountConnectionOptionDTO;
import com.pip.studio.module.account.model.dto.AccountConnectionRuleSnapshotDTO;
import com.pip.studio.module.account.model.dto.PlatformProtocolBindingSnapshotDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.external.account.client.AccountConnectionClient;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointRegistry;
import com.pip.studio.module.external.publish.model.dto.PlatformProtocolTargetDTO;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;

/** 连接方案及其运行资格；不读取秘密、不创建 Command、不写账号、也不授予发布权限。 */
@Service
@RequiredArgsConstructor
public class AccountConnectionBindingService {
    /** 与既有凭据/连接 Command 首次执行窗口相同，单位分钟。 */
    private static final int CONFIRMATION_MINUTES = 15;
    /** 选择证据固定格式，不能携地址、表达式或不完整字段。 */
    private static final String SCENE_PATTERN = "[a-zA-Z][a-zA-Z0-9_.-]{0,127}";
    private static final String HASH_PATTERN = "[a-f0-9]{64}";
    private final SocialPlatformCatalogService catalog;
    private final PlatformRuleService rules;
    private final PlatformRuleSelectionService selections;
    private final TbPlatformRuleBundleMapper ruleRows;
    private final PlatformProtocolBindingService bindings;
    private final PlatformProtocolEndpointRegistry endpoints;
    private final AdminPermissionService admins;
    private final WorkspaceService workspaces;
    private final PlatformAccountIdentityService identities;
    private final AccountConnectionStateQueryService stateQuery;
    private final List<AccountConnectionClient> clients;

    /** 当前明确连接选择，仅同模块 Owner 使用，不允许持久化 client 对象。 */
    record Selection(AccountConnectionClient client, AccountConnectionRuleSnapshotDTO rule,
                     PlatformProtocolBindingSnapshotDTO binding) {}

    /**
     * 事务内准备精确方案；成组参数由服务器重新核对，候选权限独立于普通生效规则。
     * @param context 真实空间及操作者
     * @param account 已有 Owner 锁定的账号
     * @param sceneKey 用户审阅场景，可与另外两项同时为空用于旧 fixed 路径
     * @param ruleId 原规则版本
     * @param hash 原规则摘要
     * @return 无秘密选择及已部署协议，不产生外部或持久化副作用
     */
    Selection prepare(WorkspaceRequestContext context, TbPlatformAccount account, String sceneKey, Long ruleId, String hash) {
        boolean any = sceneKey != null || ruleId != null || hash != null;
        if (!any) return new Selection(fixedClient(account), null, null);
        requireFields(sceneKey, ruleId, hash);
        var scene = catalog.scene(sceneKey);
        var rule = rules.lockEvidenceRule(ruleId);
        requireTarget(account.getPlatformKey(), scene, rule, hash);
        boolean bootstrap = PlatformRuleStatusEnum.DRAFT.getValue().equals(rule.status());
        if (bootstrap) requireIndependent(context, ruleId);
        else requireEffective(context, account.getId(), scene, rule);
        var binding = bindings.resolve(scene, ruleId, hash, rule.spec());
        var client = client(account.getPlatformKey(), rule.spec().connectionStrategyKey(), binding);
        var evidence = new AccountConnectionRuleSnapshotDTO(sceneKey, ruleId, hash,
                bootstrap ? LocalDateTime.now(ZoneOffset.UTC).plusMinutes(CONFIRMATION_MINUTES) : null);
        return new Selection(client, evidence, binding);
    }

    /** 执行前复核原选择、候选权限/期限及端点；没有选择仅允许真实 fixed 旧命令。 */
    Selection requireOriginal(WorkspaceRequestContext context, TbPlatformAccount account, String strategy,
            AccountConnectionRuleSnapshotDTO original, PlatformProtocolBindingSnapshotDTO binding) {
        if (original == null) {
            if (binding != null) throw invalid();
            return new Selection(client(account.getPlatformKey(), strategy, null), null, null);
        }
        requireFields(original.sceneKey(), original.ruleBundleId(), original.ruleHash());
        var scene = catalog.scene(original.sceneKey());
        var rule = rules.lockEvidenceRule(original.ruleBundleId());
        requireTarget(account.getPlatformKey(), scene, rule, original.ruleHash());
        if (original.bootstrapValidUntil() != null) {
            if (!original.bootstrapValidUntil().isAfter(LocalDateTime.now(ZoneOffset.UTC))
                    || !PlatformRuleStatusEnum.DRAFT.getValue().equals(rule.status())) throw changed();
            requireIndependent(context, rule.ruleBundleId());
        } else requireEffective(context, account.getId(), scene, rule);
        var current = bindings.resolve(scene, rule.ruleBundleId(), original.ruleHash(), rule.spec());
        if (!sameTarget(current, binding) || !Objects.equals(strategy, rule.spec().connectionStrategyKey())) throw changed();
        if (binding != null) bindings.requireUnchanged(binding);
        return new Selection(client(account.getPlatformKey(), strategy, binding), original, binding);
    }

    /** 只读物理分页，不加载全库、不取秘密；不以已验证账号作为首次连接前置。 */
    public PageResponseVO<AccountConnectionOptionDTO> options(WorkspaceRequestContext context, Long accountId, int page, int size) {
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.ACCOUNT_READ);
        var account = identities.snapshot(context, accountId);
        var scenes = catalog.scenes(account.platformKey(), page, size);
        return new PageResponseVO<>(scenes.getRecords().stream()
                .map(scene -> option(context, accountId, scene)).toList(), scenes.getTotalCount());
    }

    private AccountConnectionOptionDTO option(WorkspaceRequestContext context, Long accountId, PlatformSceneRefDTO scene) {
        PlatformSceneRuleRefDTO rule = null;
        try {
            rule = selections.requireForTarget(scene, context, accountId).rule();
            requireTarget(scene.platformKey(), scene, rule, rule.ruleHash());
            requireEffective(context, accountId, scene, rule);
            var binding = bindings.resolve(scene, rule.ruleBundleId(), rule.ruleHash(), rule.spec());
            var client = client(scene.platformKey(), rule.spec().connectionStrategyKey(), binding);
            return new AccountConnectionOptionDTO(scene.sceneKey(), scene.name(), rule.ruleBundleId(), rule.ruleHash(), client.strategyKey(),
                    binding == null ? null : binding.protocolKey(), binding == null ? null : binding.protocolContractVersion(),
                    binding == null ? null : binding.endpointProfileKey(), binding == null ? null : binding.bindingHash(),
                    client.supportsManualSecret(), true, List.of(), client.productDescription());
        } catch (BusinessException exception) {
            var reason = Objects.equals(exception.getCodeInt(), Code.PLATFORM_PROTOCOL_ENDPOINT_UNAVAILABLE.getCode())
                    ? PublishCapabilityReasonEnum.PROTOCOL_ENDPOINT_UNAVAILABLE
                    : Objects.equals(exception.getCodeInt(), Code.ACCOUNT_PLATFORM_DISABLED.getCode())
                        ? PublishCapabilityReasonEnum.PLATFORM_DISABLED
                        : scene.emergencyDisabled() || scene.disabled() ? PublishCapabilityReasonEnum.SCENE_DISABLED
                        : rule == null ? PublishCapabilityReasonEnum.RULE_INACTIVE : PublishCapabilityReasonEnum.PROTOCOL_BINDING_INVALID;
            return new AccountConnectionOptionDTO(scene.sceneKey(), scene.name(), rule == null ? null : rule.ruleBundleId(),
                    rule == null ? null : rule.ruleHash(), rule == null ? null : rule.spec().connectionStrategyKey(),
                    rule == null || rule.spec().protocolBinding() == null ? null : rule.spec().protocolBinding().protocolKey(),
                    rule == null || rule.spec().protocolBinding() == null ? null : rule.spec().protocolBinding().protocolContractVersion(),
                    rule == null || rule.spec().protocolBinding() == null ? null : rule.spec().protocolBinding().endpointProfileKey(),
                    null, false, false, List.of(reason), null);
        }
    }

    /** 原账号绑定可核验时返回原目标；损坏或端点变化绝不按当前配置替换。 */
    PlatformProtocolBindingSnapshotDTO accountBinding(TbPlatformAccount account) {
        return stateQuery.binding(account);
    }

    void requireAccountTarget(TbPlatformAccount account, PlatformProtocolBindingSnapshotDTO expected) {
        if (!sameTarget(accountBinding(account), expected)) throw changed();
    }

    PlatformProtocolTargetDTO target(PlatformProtocolBindingSnapshotDTO binding) {
        if (binding == null) return null;
        bindings.requireUnchanged(binding);
        return endpoints.requireTarget(binding.endpointProfileKey(), binding.protocolKey(),
                binding.protocolContractVersion(), binding.endpointProfileHash());
    }

    AccountConnectionClient client(String platform, String strategy, PlatformProtocolBindingSnapshotDTO binding) {
        var matches = clients.stream().filter(value -> Objects.equals(value.strategyKey(), strategy))
                .filter(value -> binding == null
                        ? value.identityMode() == PlatformProtocolIdentityModeEnum.FIXED && value.platformKeys().contains(platform)
                        : value.identityMode() == PlatformProtocolIdentityModeEnum.CONFIGURED && value.platformKeys().isEmpty()
                            && Objects.equals(value.protocolKey(), binding.protocolKey())
                            && binding.protocolContractVersion() >= value.minProtocolContractVersion()
                            && binding.protocolContractVersion() <= value.maxProtocolContractVersion())
                .limit(2).toList();
        if (matches.size() != 1) throw new BusinessException(Code.ACCOUNT_CONNECTION_UNSUPPORTED);
        return matches.getFirst();
    }

    private AccountConnectionClient fixedClient(TbPlatformAccount account) {
        var candidates = clients.stream().filter(value -> value.identityMode() == PlatformProtocolIdentityModeEnum.FIXED)
                .filter(value -> value.platformKeys().contains(account.getPlatformKey()) && value.supportsManualSecret())
                .filter(value -> account.getConnectionStrategyKey() == null
                        || Objects.equals(value.strategyKey(), account.getConnectionStrategyKey())).limit(2).toList();
        if (candidates.size() != 1) throw invalid();
        return candidates.getFirst();
    }

    private void requireIndependent(WorkspaceRequestContext context, Long ruleId) {
        admins.require(new CurrentUserIdentity(context.getOperatorUserId(), null, null),
                AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW);
        var row = ruleRows.selectById(ruleId);
        if (row == null || Objects.equals(row.getCreateUserId(), context.getOperatorUserId())
                || Objects.equals(row.getUpdateUserId(), context.getOperatorUserId())) throw invalid();
    }

    private void requireEffective(WorkspaceRequestContext context, Long accountId, PlatformSceneRefDTO scene, PlatformSceneRuleRefDTO rule) {
        if (!selections.matchesFrozenForTarget(scene, context, accountId, rule.ruleBundleId(), rule.ruleHash())
                || scene.disabled() && !selections.forTarget(scene, context, accountId).canary()) throw changed();
    }

    private void requireTarget(String platform, PlatformSceneRefDTO scene, PlatformSceneRuleRefDTO rule, String hash) {
        if (!Objects.equals(platform, scene.platformKey()) || !Objects.equals(scene.sceneKey(), rule.sceneKey())
                || !Objects.equals(hash, rule.ruleHash()) || scene.emergencyDisabled()) throw changed();
        if (!SocialPlatformStatusEnum.ACTIVE.getValue().equals(catalog.platform(platform).status())) {
            throw new BusinessException(Code.ACCOUNT_PLATFORM_DISABLED);
        }
    }

    static void requireRequestSelection(String scene, Long ruleId, String hash) {
        if (scene != null || ruleId != null || hash != null) requireFields(scene, ruleId, hash);
    }

    static boolean matchesRequest(AccountConnectionRuleSnapshotDTO original, String scene, Long ruleId, String hash) {
        return original == null ? scene == null && ruleId == null && hash == null
                : Objects.equals(original.sceneKey(), scene) && Objects.equals(original.ruleBundleId(), ruleId)
                    && Objects.equals(original.ruleHash(), hash);
    }

    private static void requireFields(String scene, Long ruleId, String hash) {
        if (scene == null || !scene.matches(SCENE_PATTERN) || ruleId == null || ruleId <= 0
                || hash == null || !hash.matches(HASH_PATTERN)) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
    }

    /** 比较两个无秘密连接目标摘要；无授权判断、规则选择、持久化或外部调用副作用。 */
    public static boolean sameTarget(PlatformProtocolBindingSnapshotDTO left, PlatformProtocolBindingSnapshotDTO right) {
        return left == null ? right == null : right != null && Objects.equals(left.bindingHash(), right.bindingHash())
                && Objects.equals(left.endpointProfileHash(), right.endpointProfileHash())
                && Objects.equals(left.applicationKey(), right.applicationKey())
                && Objects.equals(left.applicationHash(), right.applicationHash());
    }

    private BusinessException invalid() { return new BusinessException(Code.PLATFORM_PROTOCOL_BINDING_INVALID); }
    private BusinessException changed() { return new BusinessException(Code.PLATFORM_PROTOCOL_BINDING_CHANGED); }
}
