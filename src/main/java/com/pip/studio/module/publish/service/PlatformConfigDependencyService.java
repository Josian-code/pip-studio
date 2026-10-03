package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformConfigDependencyDTO;
import com.pip.studio.module.account.model.dto.PlatformConfigManifestDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.service.PlatformConfigDependencyQueryService;
import com.pip.studio.module.account.service.PlatformSceneResourceQueryService;
import com.pip.studio.module.external.account.client.AccountConnectionClient;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointRegistry;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutorRegistry;
import com.pip.studio.module.publish.service.adapter.PublishPackageProjectorRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;

/** 配置导入依赖桥接；只依赖发布代码声明及投影注册，不引入 account/publish 业务服务循环。 */
@Service
@RequiredArgsConstructor
public class PlatformConfigDependencyService implements PlatformConfigDependencyQueryService {
    private final PublishAdapterRegistry registry;
    private final PublishPackageProjectorRegistry projectorRegistry;
    private final PublishDeliveryExecutorRegistry executorRegistry;
    private final PublishMediaManifestValidationService mediaValidation;
    private final SyntheticPublishProjectionService syntheticProjection;
    private final java.util.List<AccountConnectionClient> connectionClients;
    private final PlatformProtocolEndpointRegistry endpoints;
    private final PlatformSceneResourceQueryService resources;
    private final PlatformApplicationOperationalService applications;

    /** 按明确组合检查代码能力；未知或错绑平台不可因更换显示名称而被认可。 */
    @Override
    public PlatformConfigDependencyDTO inspect(PlatformSceneRefDTO scene, Long ruleBundleId,
            PlatformRuleSpecDTO rule) {
        return inspect(scene, ruleBundleId, rule, null);
    }

    @Override
    public PlatformConfigDependencyDTO inspect(PlatformSceneRefDTO scene, Long ruleBundleId,
            PlatformRuleSpecDTO rule, PlatformConfigManifestDTO.ResourcesDTO incomingResources) {
        var compatibility = registry.compatibility(scene, rule);
        var descriptor = compatibility.descriptor();
        boolean identity = registry.supportsIdentity(scene, rule);
        var reasons = new ArrayList<>(compatibility.blockedReasons());
        boolean localHandoff = PlatformDeliveryModeEnum.CLIENT_HANDOFF.getValue().equals(scene.deliveryMode())
                && PlatformDeliveryActionEnum.HANDOFF.getValue().equals(scene.deliveryAction())
                && rule.protocolBinding() == null;
        if (!localHandoff && connectionClients.stream()
                .filter(client -> connectionMatches(client, scene, rule)).limit(2).count() != 1) {
            reasons.add(PublishCapabilityReasonEnum.CONNECTION_UNSUPPORTED);
        }
        var combination = compatibility.combination();
        var binding = rule.protocolBinding();
        if (binding != null) {
            try {
                var endpoint = endpoints.describe(binding.endpointProfileKey());
                if (!endpoint.enabled() || !endpoint.protocolKey().equals(binding.protocolKey())
                        || endpoint.contractVersion() != binding.protocolContractVersion()) {
                    reasons.add(PublishCapabilityReasonEnum.PROTOCOL_ENDPOINT_UNAVAILABLE);
                }
            } catch (BusinessException unavailable) {
                reasons.add(PublishCapabilityReasonEnum.PROTOCOL_ENDPOINT_UNAVAILABLE);
            }
            if (combination != null
                    && combination.identityMode() == PlatformProtocolIdentityModeEnum.CONFIGURED
                    && (binding.applicationKey() == null || binding.applicationKey().isBlank())) {
                reasons.add(PublishCapabilityReasonEnum.PROTOCOL_BINDING_INVALID);
            } else if (binding.applicationKey() != null) {
                try {
                    applications.requireOperational(scene.platformKey(), binding.applicationKey(), scene.deliveryMode());
                } catch (BusinessException unavailable) {
                    reasons.add(unavailable.getCodeInt() == Code.PLATFORM_APPLICATION_UNAVAILABLE.getCode()
                            ? PublishCapabilityReasonEnum.PROTOCOL_APPLICATION_UNAVAILABLE
                            : PublishCapabilityReasonEnum.PROTOCOL_BINDING_INVALID);
                }
            }
        }
        if (combination != null) {
            if (!combination.versionedPreparationSupported()
                    || !projectorRegistry.available(rule.adapterKey(), scene)) {
                reasons.add(PublishCapabilityReasonEnum.PREPARATION_PIPELINE_UNIMPLEMENTED);
            }
            if (!combination.frozenSubmissionSupported()
                    || !executorRegistry.available(rule.adapterKey(), scene)) {
                reasons.add(PublishCapabilityReasonEnum.SUBMISSION_PIPELINE_UNIMPLEMENTED);
            }
        }
        // 新配置包尚未落库时使用场景默认资源；已落库规则使用版本级资源。
        reasons.addAll(resources.inspect(scene, ruleBundleId, rule, incomingResources).blockers());
        return new PlatformConfigDependencyDTO(identity, descriptor == null ? null : descriptor.version(),
                java.util.List.copyOf(reasons));
    }

    /** 只走发布 Owner 的本地媒体规格判断，不读素材/凭据也不执行投影或协议调用。 */
    @Override
    public boolean acceptsSyntheticMedia(PlatformRuleSpecDTO rule, JsonNode manifest) {
        return mediaValidation.acceptsSyntheticMedia(rule, manifest);
    }

    /** 调用真实投影器注册表的合成路径；失败只返回不可用，不泄露异常正文。 */
    @Override
    public boolean supportsSyntheticProjection(PlatformSceneRefDTO scene, PlatformRuleSpecDTO rule) {
        return syntheticProjection.supported(scene, rule);
    }

    /** 静态声明匹配，不反调连接编排或要求账号已经通过连接验证。 */
    private boolean connectionMatches(AccountConnectionClient client, PlatformSceneRefDTO scene, PlatformRuleSpecDTO rule) {
        if (!java.util.Objects.equals(client.strategyKey(), rule.connectionStrategyKey())) return false;
        var binding = rule.protocolBinding();
        if (client.identityMode() == PlatformProtocolIdentityModeEnum.FIXED) {
            return binding == null && client.platformKeys().contains(scene.platformKey());
        }
        return client.identityMode() == PlatformProtocolIdentityModeEnum.CONFIGURED && client.platformKeys().isEmpty()
                && binding != null && java.util.Objects.equals(client.protocolKey(), binding.protocolKey())
                && client.minProtocolContractVersion() > 0
                && binding.protocolContractVersion() >= client.minProtocolContractVersion()
                && binding.protocolContractVersion() <= client.maxProtocolContractVersion();
    }
}
