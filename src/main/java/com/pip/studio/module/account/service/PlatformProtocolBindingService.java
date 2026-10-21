package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformProtocolBindingSnapshotDTO;
import com.pip.studio.module.account.model.dto.PlatformApplicationRuntimeDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** 解析无秘密目标与复核原部署控制；账号权限/候选期限/规则生命周期仍由动作 Owner 核查。 */
@Service
public class PlatformProtocolBindingService {
    /** 原快照格式版本，不采用最新版本回退。 */
    private static final int SNAPSHOT_VERSION = 1;
    /** 沿规则标识语法验证快照，拒绝地址/表达式伪装成内部稳定键。 */
    private static final String KEY_PATTERN = "[a-zA-Z][a-zA-Z0-9_.-]{0,127}";
    /** 原真实平台身份和 SHA-256 的固定格式。 */
    private static final String PLATFORM_PATTERN = "[a-z][a-z0-9_]{0,63}";
    private static final String HASH_PATTERN = "[a-f0-9]{64}";
    private final PlatformRuleValidationService validation;
    private final PlatformConfigDependencyQueryService dependencies;
    private final PlatformConfigPackageCodec codec;
    private final PlatformProtocolEndpointRegistry endpoints;
    private final PlatformApplicationRuntimeService applications;

    /** 历史单元测试和旧调用的构造兼容；真实 Spring Bean 使用带应用 Owner 的构造。 */
    public PlatformProtocolBindingService(PlatformRuleValidationService validation,
            PlatformConfigDependencyQueryService dependencies, PlatformConfigPackageCodec codec,
            PlatformProtocolEndpointRegistry endpoints) {
        this(validation, dependencies, codec, endpoints, null);
    }

    @Autowired
    public PlatformProtocolBindingService(PlatformRuleValidationService validation,
            PlatformConfigDependencyQueryService dependencies, PlatformConfigPackageCodec codec,
            PlatformProtocolEndpointRegistry endpoints, PlatformApplicationRuntimeService applications) {
        this.validation = validation;
        this.dependencies = dependencies;
        this.codec = codec;
        this.endpoints = endpoints;
        this.applications = applications;
    }

    /**
     * 从 Owner 已授权的精确场景/规则构造快照，不选择任意 active 规则、不读秘密、不授予发布许可。
     * 本方法无数据库/外部写入；依赖桥只读注册表，禁止反调此服务或账号连接编排。
     */
    public PlatformProtocolBindingSnapshotDTO resolve(PlatformSceneRefDTO scene, Long ruleBundleId,
            String expectedRuleHash, PlatformRuleSpecDTO rule) {
        if (scene == null || !matches(scene.platformKey(), PLATFORM_PATTERN) || scene.sceneKey() == null
                || !scene.sceneKey().startsWith(scene.platformKey() + ".")
                || ruleBundleId == null || ruleBundleId <= 0 || !matches(expectedRuleHash, HASH_PATTERN)) throw invalid();
        var compiled = validation.compile(rule);
        if (!compiled.ruleHash().equals(expectedRuleHash)) throw new BusinessException(Code.PLATFORM_PROTOCOL_BINDING_CHANGED);
        if (compiled.spec().protocolBinding() == null) return null;
        var dependency = dependencies.inspect(scene, ruleBundleId, compiled.spec());
        if (dependency == null) throw invalid();
        if (!dependency.platformIdentitySupported() || !dependency.missingCapabilities().isEmpty()) {
            if (dependency.missingCapabilities().contains(PublishCapabilityReasonEnum.PROTOCOL_APPLICATION_UNAVAILABLE)) {
                throw new BusinessException(Code.PROTOCOL_APPLICATION_UNAVAILABLE);
            }
            throw invalid();
        }
        var binding = compiled.spec().protocolBinding();
        var endpoint = endpoints.describe(binding.endpointProfileKey());
        if (!endpoint.enabled() || !endpoint.protocolKey().equals(binding.protocolKey())
                || endpoint.contractVersion() != binding.protocolContractVersion()) throw invalid();
        PlatformApplicationRuntimeDTO application = null;
        if (binding.applicationKey() != null) {
            if (applications == null) throw invalid();
            application = applications.resolveActive(scene.platformKey(), binding.applicationKey());
        }
        String hash = bindingHash(scene.platformKey(), rule.connectionStrategyKey(), binding.protocolKey(),
                binding.protocolContractVersion(), binding.endpointProfileKey(),
                application == null ? null : application.applicationKey(),
                application == null ? null : application.applicationHash());
        return new PlatformProtocolBindingSnapshotDTO(SNAPSHOT_VERSION, scene.platformKey(), rule.connectionStrategyKey(),
                binding.protocolKey(), binding.protocolContractVersion(), binding.endpointProfileKey(), hash,
                endpoint.endpointProfileHash(), scene.sceneKey(), ruleBundleId, compiled.ruleHash(),
                application == null ? null : application.applicationKey(),
                application == null ? null : application.applicationHash());
    }

    /** 每次取凭据或外部调用前核对原身份与当前端点控制；不替代 Owner 的权限/规则/租约检查。 */
    public void requireUnchanged(PlatformProtocolBindingSnapshotDTO snapshot) {
        requireSnapshot(snapshot);
        endpoints.requireTarget(snapshot.endpointProfileKey(), snapshot.protocolKey(),
                snapshot.protocolContractVersion(), snapshot.endpointProfileHash());
        if (applications != null) applications.requireUnchanged(snapshot);
    }

    /** 验证原快照的结构和目标摘要；无当前端点查询或副作用，供历史包预览读取使用。 */
    public void requireSnapshot(PlatformProtocolBindingSnapshotDTO snapshot) {
        if (snapshot == null || snapshot.schemaVersion() != SNAPSHOT_VERSION
                || !matches(snapshot.platformKey(), PLATFORM_PATTERN)
                || !matches(snapshot.connectionStrategyKey(), KEY_PATTERN) || !matches(snapshot.protocolKey(), KEY_PATTERN)
                || !matches(snapshot.endpointProfileKey(), KEY_PATTERN) || snapshot.protocolContractVersion() <= 0
                || !matches(snapshot.bindingHash(), HASH_PATTERN) || !matches(snapshot.endpointProfileHash(), HASH_PATTERN)
                || !matches(snapshot.sourceRuleHash(), HASH_PATTERN) || snapshot.sourceRuleBundleId() == null
                || snapshot.sourceRuleBundleId() <= 0 || snapshot.sourceSceneKey() == null
                || !snapshot.sourceSceneKey().startsWith(snapshot.platformKey() + ".")
                || snapshot.applicationKey() != null && !matches(snapshot.applicationKey(), KEY_PATTERN)
                || snapshot.applicationKey() == null && snapshot.applicationHash() != null
                || snapshot.applicationKey() != null && !matches(snapshot.applicationHash(), HASH_PATTERN)) throw invalid();
        String expected = bindingHash(snapshot.platformKey(), snapshot.connectionStrategyKey(),
                snapshot.protocolKey(), snapshot.protocolContractVersion(), snapshot.endpointProfileKey(),
                snapshot.applicationKey(), snapshot.applicationHash());
        if (!expected.equals(snapshot.bindingHash())) throw invalid();
    }

    private BusinessException invalid() { return new BusinessException(Code.PLATFORM_PROTOCOL_BINDING_INVALID); }

    private boolean matches(String value, String pattern) { return value != null && value.matches(pattern); }

    /** 无应用的历史快照继续使用旧摘要；应用绑定目标使用包含应用配置摘要的新摘要。 */
    private String bindingHash(String platformKey, String connectionStrategyKey, String protocolKey,
            int protocolContractVersion, String endpointProfileKey, String applicationKey, String applicationHash) {
        if (applicationKey == null && applicationHash == null) {
            return codec.hash(new LegacyBindingIdentity(platformKey, connectionStrategyKey, protocolKey,
                    protocolContractVersion, endpointProfileKey));
        }
        return codec.hash(new BindingIdentity(platformKey, connectionStrategyKey, protocolKey,
                protocolContractVersion, endpointProfileKey, applicationKey, applicationHash));
    }

    /** 只包含连接目标，不把普通规则/标题改动混入重新授权语义。 */
    private record LegacyBindingIdentity(String platformKey, String connectionStrategyKey, String protocolKey,
            int protocolContractVersion, String endpointProfileKey) {}

    /** 应用绑定目标摘要；应用配置变化会使原连接/发布目标失效。 */
    private record BindingIdentity(String platformKey, String connectionStrategyKey, String protocolKey,
            int protocolContractVersion, String endpointProfileKey, String applicationKey,
            String applicationHash) {}
}
