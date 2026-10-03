package com.pip.studio.module.publish.service.adapter;

import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.publish.model.dto.PublishAdapterCompatibilityDTO;
import com.pip.studio.module.publish.model.dto.PublishAdapterDescriptorDTO;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 不可变代码索引；不缓存账号、规则、运行健康或租户能力事实。 */
@Service
public class PublishAdapterRegistry {
    /** 后台代码声明查询窗口上限，包含用于判断下一页的额外一条。 */
    private static final int MAX_QUERY_WINDOW = 101;
    /** 受限 Schema 的属性键。 */
    private static final String SCHEMA_PROPERTIES = "properties";
    /** 受限 Schema 的类型键。 */
    private static final String SCHEMA_TYPE = "type";
    /** 测试协议及测试平台身份只允许在独立测试环境注册。 */
    private static final String TEST_KEY_PREFIX = "test_";
    /** 原固定规则版本，不接受协议绑定字段。 */
    private static final int FIXED_RULE_VERSION = 1;
    /** 受控协议规则版本与其引用版本。 */
    private static final int CONFIGURED_RULE_VERSION = 2;
    private static final int BINDING_VERSION = 1;
    /** 协议声明仅允许稳定键，不能作为 URL 或模板。 */
    private static final String PROTOCOL_KEY_PATTERN = "[a-zA-Z][a-zA-Z0-9_.-]{0,127}";
    private final Map<String, PublishAdapterDescriptorDTO> descriptors;

    /** 从已部署 Spring Bean 建立索引；重复键或非法组合拒绝启动，不选择任意一个兜底。 */
    public PublishAdapterRegistry(List<PublishAdapterDefinition> definitions, Environment environment) {
        Map<String, PublishAdapterDescriptorDTO> index = new LinkedHashMap<>();
        for (PublishAdapterDefinition definition : definitions) {
            var descriptor = Objects.requireNonNull(definition.descriptor(), "适配器声明缺失");
            if (descriptor.adapterKey() == null || descriptor.adapterKey().isBlank() || descriptor.version() <= 0
                    || descriptor.combinations().isEmpty()
                    || index.putIfAbsent(descriptor.adapterKey(), descriptor) != null) {
                throw new IllegalStateException("发布适配器标识、版本或能力组合无效或重复");
            }
            boolean testIdentity = descriptor.adapterKey().startsWith(TEST_KEY_PREFIX)
                    || descriptor.combinations().stream().anyMatch(combination ->
                        combination.platformKeys().stream().anyMatch(key -> key.startsWith(TEST_KEY_PREFIX))
                        || (combination.protocolKey() != null && combination.protocolKey().startsWith(TEST_KEY_PREFIX)));
            if (testIdentity && (!environment.acceptsProfiles(Profiles.of("test"))
                    || environment.acceptsProfiles(Profiles.of("prod")))) {
                throw new IllegalStateException("测试发布协议不能在非测试环境注册");
            }
            for (var combination : descriptor.combinations()) {
                boolean configured = combination.identityMode() == PlatformProtocolIdentityModeEnum.CONFIGURED;
                boolean identityValid = configured
                        ? combination.platformKeys().isEmpty() && combination.protocolKey() != null
                            && combination.protocolKey().matches(PROTOCOL_KEY_PATTERN)
                            && combination.minProtocolContractVersion() > 0
                            && combination.maxProtocolContractVersion() >= combination.minProtocolContractVersion()
                        : !combination.platformKeys().isEmpty();
                if (!identityValid || combination.contentType() == null
                        || combination.deliveryAction() == null
                        || combination.deliveryAction().getDeliveryMode() != combination.deliveryMode()) {
                    throw new IllegalStateException("发布适配器交付组合无效");
                }
            }
        }
        descriptors = Map.copyOf(index);
    }

    /**
     * 读取当前实例的完整代码声明，供规则治理展示；不是线上可用平台清单。
     *
     * @return 按稳定键排序的已部署声明，无数据库和外部副作用
     */
    public List<PublishAdapterDescriptorDTO> descriptors() {
        return descriptors.values().stream().sorted(java.util.Comparator.comparing(
                PublishAdapterDescriptorDTO::adapterKey)).toList();
    }

    /**
     * 按明确连接器键读取已部署声明；未知键为空，不创建占位能力。
     *
     * @param adapterKey 受支持的代码标识
     * @return 当前实例只读声明；不代表 Worker 部署或平台健康
     */
    public PublishAdapterDescriptorDTO descriptor(String adapterKey) {
        return descriptors.get(adapterKey);
    }

    /**
     * 按稳定键游标读取有界代码注册表摘要，不复制完整组合/平台身份集合到列表响应。
     *
     * @param afterKey 上页最后一项键，首屏为空
     * @param limit 1 至 101，用多一条判断下一页；此表是代码索引而不是数据库业务列表
     * @return 稳定排序的有限声明引用，不读取租户数据
     */
    public List<PublishAdapterDescriptorDTO> descriptorWindow(String afterKey, int limit) {
        if (limit < 1 || limit > MAX_QUERY_WINDOW) {
            throw new IllegalArgumentException("代码声明查询数量超出限制");
        }
        return descriptors.entrySet().stream()
                .filter(entry -> afterKey == null || entry.getKey().compareTo(afterKey) > 0)
                .sorted(Map.Entry.comparingByKey()).limit(limit).map(Map.Entry::getValue).toList();
    }
    /**
     * 检查单个实际场景与规则的兼容性；未知键、歧义、未知样式都拒绝，不回退微信。
     *
     * @param scene 账号目录提供的固定组合
     * @param rule 已完成结构校验的规则；本方法不证明其激活或验证证据
     * @return 本实例静态结论，无平台调用
     */
    public PublishAdapterCompatibilityDTO compatibility(PlatformSceneRefDTO scene, PlatformRuleSpecDTO rule) {
        var descriptor = descriptors.get(rule.adapterKey());
        if (descriptor == null) {
            return new PublishAdapterCompatibilityDTO(null, null,
                    List.of(PublishCapabilityReasonEnum.ADAPTER_MISSING));
        }
        List<PublishCapabilityReasonEnum> reasons = new ArrayList<>();
        if (descriptor.version() < rule.minAdapterVersion() || descriptor.version() > rule.maxAdapterVersion()) {
            reasons.add(PublishCapabilityReasonEnum.ADAPTER_VERSION_INCOMPATIBLE);
        }
        var matches = descriptor.combinations().stream().filter(value -> matches(scene, rule, value)).toList();
        if (matches.size() != 1) {
            reasons.add(PublishCapabilityReasonEnum.ADAPTER_COMBINATION_UNSUPPORTED);
            return new PublishAdapterCompatibilityDTO(descriptor, null, List.copyOf(reasons));
        }
        var combination = matches.getFirst();
        if (!supportsRule(combination, rule)) {
            reasons.add(PublishCapabilityReasonEnum.ADAPTER_RULE_UNSUPPORTED);
        }
        return new PublishAdapterCompatibilityDTO(descriptor, combination, List.copyOf(reasons));
    }

    private boolean matches(PlatformSceneRefDTO scene, PlatformRuleSpecDTO rule,
            PublishAdapterDescriptorDTO.CombinationDTO value) {
        return matchesIdentity(scene, rule, value)
                && value.contentType().getValue().equals(scene.contentType())
                && Objects.equals(value.presentationSubtype(), scene.presentationSubtype())
                && value.deliveryMode().getValue().equals(scene.deliveryMode())
                && value.deliveryAction().getValue().equals(scene.deliveryAction())
                && value.deliveryAction().getSuccessMeaning().equals(scene.successMeaning());
    }

    /** 查询代码是否认可精确身份或协议引用；无账号/生命周期/网络副作用，不授予执行资格。 */
    public boolean supportsIdentity(PlatformSceneRefDTO scene, PlatformRuleSpecDTO rule) {
        var descriptor = rule == null ? null : descriptors.get(rule.adapterKey());
        return scene != null && descriptor != null && descriptor.combinations().stream()
                .anyMatch(value -> matchesIdentity(scene, rule, value));
    }

    private boolean matchesIdentity(PlatformSceneRefDTO scene, PlatformRuleSpecDTO rule,
            PublishAdapterDescriptorDTO.CombinationDTO value) {
        boolean identityMatches;
        if (value.identityMode() == PlatformProtocolIdentityModeEnum.CONFIGURED) {
            var binding = rule.protocolBinding();
            identityMatches = rule.schemaVersion() == CONFIGURED_RULE_VERSION && binding != null && binding.schemaVersion() == BINDING_VERSION
                    && Objects.equals(binding.protocolKey(), value.protocolKey())
                    && binding.protocolContractVersion() >= value.minProtocolContractVersion()
                    && binding.protocolContractVersion() <= value.maxProtocolContractVersion();
        } else {
            identityMatches = rule.schemaVersion() == FIXED_RULE_VERSION && rule.protocolBinding() == null
                    && value.platformKeys().contains(scene.platformKey());
        }
        return identityMatches;
    }

    /** 规则只能收窄已声明字段、媒体和样式范围；未知字段即使没有 type 也不能放行。 */
    private boolean supportsRule(PublishAdapterDescriptorDTO.CombinationDTO value, PlatformRuleSpecDTO rule) {
        var styleVersions = value.stylePolicies().getOrDefault(rule.stylePolicyKey(), java.util.Set.of());
        boolean styleSupported = styleVersions.contains(rule.stylePolicyVersion());
        if (!value.connectionStrategyKeys().contains(rule.connectionStrategyKey()) || !styleSupported) {
            return false;
        }
        var properties = rule.fieldsSchema().path(SCHEMA_PROPERTIES);
        var fieldNames = properties.fieldNames();
        while (fieldNames.hasNext()) {
            String field = fieldNames.next();
            if (!value.fields().containsKey(field)
                    || !Objects.equals(value.fields().get(field), properties.path(field).path(SCHEMA_TYPE).asText(null))) {
                return false;
            }
        }
        return rule.mediaRules().stream().allMatch(media -> value.mediaRoles().containsKey(media.role())
                && value.mediaRoles().get(media.role()).containsAll(media.mimeTypes()));
    }
}
