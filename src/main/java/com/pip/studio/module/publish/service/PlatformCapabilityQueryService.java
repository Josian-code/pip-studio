package com.pip.studio.module.publish.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountAuthorizationStatusEnum;
import com.pip.studio.common.enums.AccountIdentityBindingEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.enums.WorkspaceRoleEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.AccountConnectionStateDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleTestGrantDTO;
import com.pip.studio.module.account.model.dto.SocialPlatformRefDTO;
import com.pip.studio.module.account.service.AccountConnectionService;
import com.pip.studio.module.account.service.PlatformRuleService;
import com.pip.studio.module.account.service.PlatformRuleSelectionService;
import com.pip.studio.module.account.service.PlatformRuleTestGrantService;
import com.pip.studio.module.account.service.PlatformSceneResourceQueryService;
import com.pip.studio.module.publish.service.PlatformApplicationOperationalService;
import com.pip.studio.module.account.service.SocialPlatformCatalogService;
import com.pip.studio.module.content.model.dto.ContentBodyCapabilityRefDTO;
import com.pip.studio.module.content.model.dto.ContentCreationCapabilityDTO;
import com.pip.studio.module.content.service.ContentCapabilityService;
import com.pip.studio.module.publish.model.dto.PublishAdapterCompatibilityDTO;
import com.pip.studio.module.publish.model.dto.PublishCapabilityDetailDTO;
import com.pip.studio.module.publish.model.dto.PublishCapabilityDetailDTO.AdapterDTO;
import com.pip.studio.module.publish.model.dto.PublishCapabilityDetailDTO.CheckDTO;
import com.pip.studio.module.publish.model.dto.PublishCapabilityDetailDTO.SceneDTO;
import com.pip.studio.module.publish.model.dto.PublishSceneDependencyDTO;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutorRegistry;
import com.pip.studio.module.publish.service.adapter.PublishPackageProjectorRegistry;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** publish Owner 汇总各模块的公开只读事实，不解密、不调用平台、不创建 Command/Job。 */
@Service
@RequiredArgsConstructor
public class PlatformCapabilityQueryService {
    /** 单次最多计算 50 个真实场景，避免规模化目录无界读取。 */
    private static final int MAX_PAGE_SIZE = 50;
    /** 稳定场景键长度限制，与平台目录一致。 */
    private static final int MAX_SCENE_KEY_LENGTH = 128;

    private final WorkspaceService workspaceService;
    private final AccountConnectionService accountConnectionService;
    private final SocialPlatformCatalogService catalogService;
    private final PlatformRuleService ruleService;
    private final PlatformRuleSelectionService ruleSelection;
    private final PlatformRuleTestGrantService testGrants;
    private final ContentCapabilityService contentCapabilityService;
    private final PublishAdapterRegistry adapterRegistry;
    private final PublishPackageProjectorRegistry projectorRegistry;
    private final PublishDeliveryExecutorRegistry executorRegistry;
    private final PublishAdapterRuntimeStatusService runtimeStatus;
    private final PlatformSceneResourceQueryService sceneResources;
    private final PlatformApplicationOperationalService applications;

    /**
     * 查询后台场景当前规则与代码依赖，不需要账号、正文或外部平台调用。
     *
     * @param sceneKey 场景稳定键
     * @return 当前规则、适配器、资源和应用依赖摘要
     */
    public PublishSceneDependencyDTO sceneDependency(String sceneKey) {
        var scene = catalogService.scene(sceneKey);
        var selected = scene.currentRuleBundleId() == null
                ? null
                : ruleService.rule(scene.currentRuleBundleId());
        if (selected == null) {
            return new PublishSceneDependencyDTO(scene.sceneKey(), scene.platformKey(), null, null, null,
                    null, null, false, false, false, false, false, false, false,
                    List.of(PublishCapabilityReasonEnum.RULE_MISSING));
        }
        var rule = selected.spec();
        var compatibility = adapterRegistry.compatibility(scene, rule);
        var dependency = new ArrayList<>(compatibility.blockedReasons());
        var descriptor = compatibility.descriptor();
        boolean workerReady = descriptor != null && runtimeStatus.isReady(rule.adapterKey(), descriptor.version());
        if (!workerReady) dependency.add(PublishCapabilityReasonEnum.WORKER_READINESS_UNVERIFIED);
        boolean preparation = compatibility.combination() != null
                && compatibility.combination().versionedPreparationSupported()
                && projectorRegistry.available(rule.adapterKey(), scene);
        boolean submission = compatibility.combination() != null
                && compatibility.combination().frozenSubmissionSupported()
                && executorRegistry.available(rule.adapterKey(), scene);
        if (!preparation) dependency.add(PublishCapabilityReasonEnum.PREPARATION_PIPELINE_UNIMPLEMENTED);
        if (!submission) dependency.add(PublishCapabilityReasonEnum.SUBMISSION_PIPELINE_UNIMPLEMENTED);
        var resourcesResult = sceneResources.inspect(scene, selected.ruleBundleId(), rule);
        dependency.addAll(resourcesResult.blockers());
        boolean resourcesAvailable = resourcesResult.blockers().isEmpty();
        boolean applicationRequired = rule.protocolBinding() != null
                && rule.protocolBinding().applicationKey() != null
                && !rule.protocolBinding().applicationKey().isBlank();
        boolean applicationAvailable = !applicationRequired;
        if (applicationRequired) {
            try {
                applications.requireOperational(scene.platformKey(), rule.protocolBinding().applicationKey(),
                        scene.deliveryMode());
                applicationAvailable = true;
            } catch (BusinessException unavailable) {
                dependency.add(PublishCapabilityReasonEnum.PROTOCOL_APPLICATION_UNAVAILABLE);
            }
        }
        return new PublishSceneDependencyDTO(scene.sceneKey(), scene.platformKey(), selected.ruleBundleId(),
                selected.versionNo(), selected.ruleHash(), rule.adapterKey(),
                descriptor == null ? null : descriptor.version(),
                compatibility.descriptor() != null, workerReady, preparation, submission, applicationRequired,
                applicationAvailable, resourcesAvailable, dependency);
    }

    /**
     * 查询明确账号及可选作品的真实能力；结果仅供引导，不能传入执行接口作为授权依据。
     *
     * @param context 明确空间和真实操作者，不从激活账号或默认空间推断
     * @param accountId 账号 ID
     * @param sceneKey 可选场景，必须属于该账号真实平台；空值读取分页
     * @param contentBodyId 可选当前正文 ID，不是冻结版本
     * @param page 场景页码，从 1 开始；指定场景时必须为 1
     * @param size 每页 1 至 50
     * @return 无秘密、无缓存的能力与缺口；不写业务事实或访问外部系统
     */
    public PublishCapabilityDetailDTO detail(WorkspaceRequestContext context, Long accountId, String sceneKey,
            Long contentBodyId, Long testGrantId, int page, int size) {
        return detail(context, accountId, sceneKey, contentBodyId, testGrantId, null, page, size);
    }

    /** 以可选形式预过滤场景分页；明确场景不隐藏身份，形式不符作为能力阻断返回。无写入或外部调用。 */
    public PublishCapabilityDetailDTO detail(WorkspaceRequestContext context, Long accountId, String sceneKey,
            Long contentBodyId, Long testGrantId, String contentType, int page, int size) {
        String selectedScene = sceneKey == null ? "" : sceneKey.strip();
        if (context == null || context.getWorkspaceId() == null || context.getWorkspaceId() <= 0
                || accountId == null || accountId <= 0 || page < 1 || size < 1 || size > MAX_PAGE_SIZE
                || selectedScene.length() > MAX_SCENE_KEY_LENGTH || !selectedScene.isEmpty() && page != 1
                || testGrantId != null && (testGrantId <= 0 || selectedScene.isEmpty())
                || contentType != null && java.util.Arrays.stream(CreationContentTypeEnum.values())
                    .noneMatch(value -> value.getValue().equals(contentType))) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var member = workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_READ);
        var permissions = WorkspaceRoleEnum.fromValue(member.role()).orElseThrow().getPermissions();
        var connection = accountConnectionService.state(context, accountId);
        var account = connection.account();
        var creation = contentCapabilityService.creationCapabilities(context);
        var body = contentBodyId == null ? null : contentCapabilityService.bodyReference(context, contentBodyId);
        var platform = findPlatform(account.platformKey());
        var directoryBlockers = new ArrayList<PublishCapabilityReasonEnum>();
        List<PlatformSceneRefDTO> scenes;
        long total;
        if (platform == null) {
            directoryBlockers.add(PublishCapabilityReasonEnum.PLATFORM_UNREGISTERED);
            scenes = List.of();
            total = 0;
            if (!selectedScene.isEmpty()) {
                throw new BusinessException(Code.SOCIAL_PLATFORM_NOT_FOUND);
            }
        } else {
            if (!SocialPlatformStatusEnum.ACTIVE.getValue().equals(platform.status())) {
                directoryBlockers.add(PublishCapabilityReasonEnum.PLATFORM_DISABLED);
            }
            if (selectedScene.isEmpty()) {
                var result = catalogService.scenes(platform.platformKey(), contentType, page, size);
                scenes = result.getRecords();
                total = result.getTotalCount();
            } else {
                var scene = catalogService.scene(selectedScene);
                if (!Objects.equals(scene.platformKey(), account.platformKey())) {
                    throw new BusinessException(Code.SOCIAL_PLATFORM_NOT_FOUND);
                }
                scenes = List.of(scene);
                total = 1;
            }
        }
        PlatformRuleTestGrantDTO grant = testGrantId == null ? null : testGrants.requireForTarget(context,
                testGrantId, account.id(), selectedScene, scenes.getFirst().deliveryAction());
        List<SceneDTO> records = scenes.stream().map(scene -> evaluate(context, platform, scene, connection, body,
                creation, permissions, grant, contentType)).toList();
        return new PublishCapabilityDetailDTO(context.getWorkspaceId(), account.id(), account.platformKey(),
                platform == null ? null : platform.version(), account.version(), account.identityVersion(),
                account.authVersion(), connection.credential().credentialVersion(), Instant.now(),
                List.copyOf(directoryBlockers), body, creation, records, total);
    }

    /** 生成条件不依赖平台授权；准备阻断向提交传递，待完成条件不冒充已检查。 */
    private SceneDTO evaluate(WorkspaceRequestContext context, SocialPlatformRefDTO platform, PlatformSceneRefDTO scene,
            AccountConnectionStateDTO connection, ContentBodyCapabilityRefDTO body,
            List<ContentCreationCapabilityDTO> creation, List<WorkspacePermissionEnum> permissions,
            PlatformRuleTestGrantDTO grant, String requestedContentType) {
        var create = creation.stream().filter(value -> value.contentType().getValue().equals(scene.contentType()))
                .findFirst().orElse(null);
        var createCheck = CheckDTO.of(create == null
                ? List.of(PublishCapabilityReasonEnum.CONTENT_TYPE_UNIMPLEMENTED) : create.blockedReasons(), List.of());
        List<PublishCapabilityReasonEnum> prepare = new ArrayList<>();
        List<PublishCapabilityReasonEnum> submit = new ArrayList<>();
        if (requestedContentType != null && !Objects.equals(requestedContentType, scene.contentType())) {
            prepare.add(PublishCapabilityReasonEnum.CONTENT_TYPE_MISMATCH);
        }
        var selected = grant == null ? readSelectedRule(context, connection.account().id(), scene, prepare) : null;
        boolean canary = selected != null && selected.canary();
        if (!permissions.contains(WorkspacePermissionEnum.CONTENT_WRITE)
                && !permissions.contains(WorkspacePermissionEnum.PUBLISH_WRITE)) {
            prepare.add(PublishCapabilityReasonEnum.PERMISSION_MISSING);
        }
        if (!permissions.contains(WorkspacePermissionEnum.PUBLISH_WRITE)) {
            submit.add(PublishCapabilityReasonEnum.PERMISSION_MISSING);
        }
        if (!SocialPlatformStatusEnum.ACTIVE.getValue().equals(platform.status())) {
            prepare.add(PublishCapabilityReasonEnum.PLATFORM_DISABLED);
        }
        if (!platform.allowPrepare() && grant == null && !canary) {
            prepare.add(PublishCapabilityReasonEnum.PREPARATION_DISABLED);
        }
        if (!platform.allowSubmit() && grant == null && !canary) {
            submit.add(PublishCapabilityReasonEnum.SUBMISSION_DISABLED);
        }
        if (scene.emergencyDisabled() || scene.disabled() && grant == null && !canary) {
            prepare.add(PublishCapabilityReasonEnum.SCENE_DISABLED);
        }
        if (create == null || !create.productionImplemented()) {
            prepare.add(PublishCapabilityReasonEnum.CONTENT_TYPE_UNIMPLEMENTED);
        }
        var rule = grant == null ? selected == null ? null : selected.rule() : ruleService.rule(grant.ruleBundleId());
        PublishAdapterCompatibilityDTO compatibility = null;
        if (rule != null) {
            prepare.addAll(sceneResources.inspect(scene, rule.ruleBundleId(), rule.spec()).blockers());
            compatibility = adapterRegistry.compatibility(scene, rule.spec());
            prepare.addAll(compatibility.blockedReasons());
            if (compatibility.combination() != null) {
                if (compatibility.combination().identityMode() == com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum.CONFIGURED
                        && (rule.spec().protocolBinding() == null
                        || rule.spec().protocolBinding().applicationKey() == null
                        || rule.spec().protocolBinding().applicationKey().isBlank())) {
                    prepare.add(PublishCapabilityReasonEnum.PROTOCOL_BINDING_INVALID);
                }
                if (rule.spec().protocolBinding() != null
                        && rule.spec().protocolBinding().applicationKey() != null
                        && !rule.spec().protocolBinding().applicationKey().isBlank()) {
                    try {
                        applications.requireOperational(connection.account().platformKey(),
                                rule.spec().protocolBinding().applicationKey(), scene.deliveryMode());
                    } catch (BusinessException unavailable) {
                        if (unavailable.getCodeInt() == Code.PLATFORM_APPLICATION_UNAVAILABLE.getCode()) {
                            prepare.add(PublishCapabilityReasonEnum.PROTOCOL_APPLICATION_UNAVAILABLE);
                        } else {
                            prepare.add(PublishCapabilityReasonEnum.PROTOCOL_BINDING_INVALID);
                        }
                    }
                }
                if (!runtimeStatus.isReady(rule.spec().adapterKey(), compatibility.descriptor().version())) {
                    prepare.add(PublishCapabilityReasonEnum.WORKER_READINESS_UNVERIFIED);
                }
                if (!compatibility.combination().versionedPreparationSupported()) {
                    prepare.add(PublishCapabilityReasonEnum.PREPARATION_PIPELINE_UNIMPLEMENTED);
                } else if (!projectorRegistry.available(rule.spec().adapterKey(), scene)) {
                    prepare.add(PublishCapabilityReasonEnum.PREPARATION_PIPELINE_UNIMPLEMENTED);
                }
                if (!compatibility.combination().frozenSubmissionSupported()
                        || !executorRegistry.available(rule.spec().adapterKey(), scene)) {
                    submit.add(PublishCapabilityReasonEnum.SUBMISSION_PIPELINE_UNIMPLEMENTED);
                }
            }
            if (PlatformDeliveryModeEnum.SERVER_API.getValue().equals(scene.deliveryMode())) {
                checkServerAuthorization(connection, rule, submit);
            }
        }
        if (body != null && !Objects.equals(body.contentType(), scene.contentType())) {
            prepare.add(PublishCapabilityReasonEnum.CONTENT_TYPE_MISMATCH);
        }
        submit.addAll(prepare);
        List<PublishCapabilityReasonEnum> prepareConditions = List.of(body == null
                ? PublishCapabilityReasonEnum.CONTENT_REQUIRED : PublishCapabilityReasonEnum.CONTENT_VALIDATION_PENDING);
        List<PublishCapabilityReasonEnum> submitConditions = new ArrayList<>(prepareConditions);
        submitConditions.add(PublishCapabilityReasonEnum.PACKAGE_CONFIRMATION_REQUIRED);
        return new SceneDTO(scene, rule == null ? null : rule.versionNo(), rule == null ? null : rule.ruleHash(),
                rule == null ? null : rule.spec().adapterKey(), adapterRef(compatibility, scene),
                rule == null ? List.of() : sceneResources.mediaPolicies(scene, rule.ruleBundleId()),
                createCheck, CheckDTO.of(prepare, prepareConditions), CheckDTO.of(submit, submitConditions));
    }

    /** 只按生效指针读取；规则损坏转为场景缺口，数据库或其他异常不吞掉。 */
    private PlatformRuleSelectionService.Selection readSelectedRule(WorkspaceRequestContext context, Long accountId,
            PlatformSceneRefDTO scene,
            List<PublishCapabilityReasonEnum> reasons) {
        PlatformRuleSelectionService.Selection selection;
        try {
            selection = ruleSelection.forTarget(scene, context, accountId);
        } catch (BusinessException error) {
            if (Objects.equals(error.getCodeInt(), Code.PLATFORM_RULE_NOT_ACTIVE.getCode())
                    || Objects.equals(error.getCodeInt(), Code.PLATFORM_REVIEW_INVALID.getCode())) {
                reasons.add(PublishCapabilityReasonEnum.RULE_INACTIVE);
                return null;
            }
            if (!Objects.equals(error.getCodeInt(), Code.PLATFORM_RULE_NOT_FOUND.getCode())
                    && !Objects.equals(error.getCodeInt(), Code.PLATFORM_RULE_INVALID.getCode())) {
                throw error;
            }
            reasons.add(PublishCapabilityReasonEnum.RULE_INVALID);
            return null;
        }
        if (selection.rule() == null) {
            reasons.add(PublishCapabilityReasonEnum.RULE_MISSING);
            return null;
        }
        if (!selection.canary() && !ruleSelection.isActive(scene, selection.rule())) {
            reasons.add(PublishCapabilityReasonEnum.RULE_INACTIVE);
        }
        return selection;
    }

    /** 静态存储就绪、平台身份、授权期限与 scope 是独立条件，不能由 Token 成功代替。 */
    private void checkServerAuthorization(AccountConnectionStateDTO connection, PlatformSceneRuleRefDTO rule,
            List<PublishCapabilityReasonEnum> reasons) {
        var account = connection.account();
        if (!connection.connectionSupported()
                || !Objects.equals(account.connectionStrategyKey(), rule.spec().connectionStrategyKey())) {
            reasons.add(PublishCapabilityReasonEnum.CONNECTION_UNSUPPORTED);
        }
        if (!connection.credential().canReadEncrypted()) {
            reasons.add(PublishCapabilityReasonEnum.CREDENTIAL_UNAVAILABLE);
        }
        if (!AccountAuthorizationStatusEnum.AUTHORIZED.getValue().equals(account.authStatus())) {
            reasons.add(PublishCapabilityReasonEnum.AUTHORIZATION_UNVERIFIED);
        } else if (account.authExpiresAt() == null) {
            reasons.add(PublishCapabilityReasonEnum.AUTHORIZATION_UNVERIFIED);
        } else if (!account.authExpiresAt().isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            reasons.add(PublishCapabilityReasonEnum.AUTHORIZATION_EXPIRED);
        }
        if (!AccountIdentityBindingEnum.PROVIDER_VERIFIED.getValue().equals(account.identityBinding())
                || account.verifiedExternalIdentity() == null || account.verifiedExternalIdentity().isBlank()
                || !Objects.equals(account.verifiedExternalIdentity(), account.externalAccountId())) {
            reasons.add(PublishCapabilityReasonEnum.IDENTITY_UNVERIFIED);
        }
        if (!account.scopes().containsAll(rule.spec().requiredScopes())) {
            reasons.add(PublishCapabilityReasonEnum.SCOPE_MISSING);
        }
    }

    private AdapterDTO adapterRef(PublishAdapterCompatibilityDTO value, PlatformSceneRefDTO scene) {
        if (value == null || value.descriptor() == null) {
            return null;
        }
        var descriptor = value.descriptor();
        var combination = value.combination();
        return new AdapterDTO(descriptor.adapterKey(), descriptor.version(),
                combination != null && combination.versionedPreparationSupported()
                        && projectorRegistry.available(descriptor.adapterKey(), scene),
                combination != null && combination.frozenSubmissionSupported()
                        && executorRegistry.available(descriptor.adapterKey(), scene),
                combination != null && CreationContentTypeEnum.ARTICLE.getValue().equals(scene.contentType())
                        && "string".equals(combination.fields().get("title"))
                        && "string".equals(combination.fields().get("content"))
                        && projectorRegistry.available(descriptor.adapterKey(), scene)
                        && projectorRegistry.require(descriptor.adapterKey(), scene).supportsArticleHtmlPreview(),
                descriptor.resultQuerySupported(),
                descriptor.providerIdempotencySupported(), descriptor.revokeSupported());
    }

    private SocialPlatformRefDTO findPlatform(String platformKey) {
        if (platformKey == null || platformKey.isBlank()) {
            return null;
        }
        try {
            return catalogService.platform(platformKey);
        } catch (BusinessException error) {
            if (Objects.equals(error.getCodeInt(), Code.SOCIAL_PLATFORM_NOT_FOUND.getCode())) {
                return null;
            }
            throw error;
        }
    }
}
