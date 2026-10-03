package com.pip.studio.module.publish.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.enums.PlatformRuleStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.service.PlatformAccountIdentityService;
import com.pip.studio.module.account.service.PlatformRuleService;
import com.pip.studio.module.account.service.PlatformRuleSelectionService;
import com.pip.studio.module.account.service.PlatformRuleCanaryService;
import com.pip.studio.module.account.service.PlatformRuleTestGrantService;
import com.pip.studio.module.account.service.SocialPlatformCatalogService;
import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.publish.mapper.TbPublishPackageVersionMapper;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Objects;

/** 外部发布步骤前的实时资格复核；只读各 Owner 公开事实，不拥有账号或平台状态。 */
@Service
@RequiredArgsConstructor
public class PublishExecutionEligibilityService {
    private final WorkspaceService workspaceService;
    private final PlatformAccountIdentityService identityService;
    private final SocialPlatformCatalogService catalogService;
    private final PlatformRuleService ruleService;
    private final PlatformRuleSelectionService ruleSelection;
    private final PlatformRuleCanaryService canaries;
    private final PlatformRuleTestGrantService testGrants;
    private final PublishAdapterRegistry adapterRegistry;
    private final PublishAdapterRuntimeStatusService adapterRuntimeStatus;
    private final PublishProtocolExecutionService protocolExecution;
    private final TbPublishPackageVersionMapper packageVersions;

    /**
     * 复核当前操作者、账号身份、平台与场景仍允许执行冻结动作。
     *
     * @param request 已由 Attempt Owner 从冻结计划构造的内部请求
     * @param externalEffect 上传/提交等外部副作用前须锁住资格直至检查时间落库
     */
    public void requireEligible(PublishDeliveryRequestDTO request, boolean externalEffect) {
        if (request == null || request.workspaceId() == null || request.operatorUserId() == null
                || request.platformAccountId() == null || request.identityVersion() == null) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        workspaceService.requirePermission(request.workspaceId(), request.operatorUserId(),
                WorkspacePermissionEnum.PUBLISH_WRITE);
        protocolExecution.requireRequest(packageVersions.selectById(request.packageVersionId()), request);
        var context = WorkspaceRequestContext.builder().workspaceId(request.workspaceId())
                .operatorUserId(request.operatorUserId()).requestSource("job").build();
        if (externalEffect && request.testGrantId() == null) {
            canaries.lockForExternalEffect(request.sceneKey(), context, request.platformAccountId());
        }
        var identity = identityService.snapshot(context, request.platformAccountId());
        var platform = catalogService.platform(request.platformKey());
        var scene = catalogService.scene(request.sceneKey());
        var rule = ruleService.rule(request.ruleBundleId());
        var selectedRule = request.testGrantId() == null
                ? ruleSelection.forTarget(scene, context, request.platformAccountId()) : null;
        boolean canary = selectedRule != null && selectedRule.canary();
        if (!Objects.equals(identity.platformKey(), request.platformKey())
                || !Objects.equals(identity.identityVersion(), request.identityVersion())
                || !SocialPlatformStatusEnum.ACTIVE.getValue().equals(platform.status())
                || scene.emergencyDisabled()
                || request.testGrantId() == null && !canary && (!platform.allowSubmit() || scene.disabled())
                || !Objects.equals(scene.platformKey(), request.platformKey())
                || !Objects.equals(scene.version(), request.sceneVersion())
                || request.testGrantId() == null && (selectedRule.rule() == null
                        || !canary && !ruleSelection.isActive(scene, selectedRule.rule())
                        || !Objects.equals(selectedRule.rule().ruleBundleId(), request.ruleBundleId())
                        || !Objects.equals(selectedRule.rule().ruleHash(), request.ruleHash()))
                || !Objects.equals(scene.contentType(), request.contentType())
                || !Objects.equals(scene.presentationSubtype(), request.presentationSubtype())
                || !Objects.equals(scene.deliveryAction(), request.actionType())
                || !Objects.equals(rule.sceneKey(), request.sceneKey())
                || !Objects.equals(rule.ruleHash(), request.ruleHash())
                || request.testGrantId() != null && !PlatformRuleStatusEnum.DRAFT.getValue().equals(rule.status())) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        if (request.testGrantId() != null) {
            if (externalEffect) {
                testGrants.requireForExternalEffect(context, request.testGrantId(), request.platformAccountId(),
                        request.sceneKey(), request.ruleBundleId(), request.ruleHash(), request.actionType());
            } else {
                testGrants.requireUsable(context, request.testGrantId(), request.platformAccountId(),
                        request.sceneKey(), request.ruleBundleId(), request.ruleHash(), request.actionType());
            }
        }
        var compatibility = adapterRegistry.compatibility(scene, rule.spec());
        if (!compatibility.blockedReasons().isEmpty() || compatibility.combination() == null
                || !compatibility.combination().frozenSubmissionSupported()
                || !Objects.equals(rule.spec().adapterKey(), request.adapterKey())) {
            throw new BusinessException(Code.PUBLISH_PLAN_TARGET_CHANGED);
        }
        if (!adapterRuntimeStatus.isReady(rule.spec().adapterKey(), compatibility.descriptor().version())) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                    "当前发布适配器没有近期可用实例，暂不能执行投递");
        }
        if ((request.executionSnapshot() == null) != (request.executionContractHash() == null)) {
            throw new BusinessException(Code.PUBLISH_EXECUTION_CONTRACT_CHANGED);
        }
        protocolExecution.requireCurrent(context, request.platformAccountId(), scene, rule,
                compatibility.descriptor().version(), request.executionSnapshot());
    }
}
