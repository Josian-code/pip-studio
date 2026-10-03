package com.pip.studio.module.publish.model.dto;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 已部署代码的只读声明，不是平台规则、运行时健康或全实例部署事实。
 *
 * @param adapterKey 连接器稳定键，可被多个兼容平台配置引用
 * @param version 连接器整数契约版本
 * @param combinations 真实平台/形式/子型/通道/动作组合，不做笛卡尔积
 * @param resultQuerySupported 是否已实现结果查询，不等同于旧发布记录本地查询
 * @param providerIdempotencySupported 供应商是否提供且本实现已使用投递幂等
 * @param revokeSupported 是否已实现平台侧撤回
 */
public record PublishAdapterDescriptorDTO(String adapterKey, int version, List<CombinationDTO> combinations,
        boolean resultQuerySupported, boolean providerIdempotencySupported, boolean revokeSupported) {
    public PublishAdapterDescriptorDTO {
        combinations = List.copyOf(combinations);
    }

    /**
     * 精确兼容组合；字段为内部 camelCase，不允许借配置添加原始第三方字段。
     *
     * @param platformKeys 经代码约束的真实平台身份集合，不接受任意品牌别名
     * @param contentType 成品形式
     * @param presentationSubtype 表现子型
     * @param deliveryMode 通道
     * @param deliveryAction 动作
     * @param connectionStrategyKeys 已实现的连接策略集合
     * @param fields 内部字段到 JSON 类型的只读描述，不代表字段绑定器已经接入
     * @param mediaRoles 内部媒体角色到允许 MIME 的只读描述
     * @param stylePolicies 已注册样式策略及其支持版本；版本必须由已部署代码明确声明，
     *                      空集合不表示任意样式可用
     * @param versionedPreparationSupported 是否已连接版本化准备服务
     * @param frozenSubmissionSupported 是否已连接冻结包的受控执行服务
     */
    public record CombinationDTO(Set<String> platformKeys, CreationContentTypeEnum contentType,
            String presentationSubtype, PlatformDeliveryModeEnum deliveryMode,
            PlatformDeliveryActionEnum deliveryAction, Set<String> connectionStrategyKeys,
            Map<String, String> fields, Map<String, Set<String>> mediaRoles,
            Map<String, Set<Integer>> stylePolicies, boolean versionedPreparationSupported,
            boolean frozenSubmissionSupported, PlatformProtocolIdentityModeEnum identityMode,
            String protocolKey, int minProtocolContractVersion, int maxProtocolContractVersion) {
        /** 历史声明显式保持 fixed，不以空平台集合推断动态支持。 */
        public CombinationDTO(Set<String> platformKeys, CreationContentTypeEnum contentType,
                String presentationSubtype, PlatformDeliveryModeEnum deliveryMode, PlatformDeliveryActionEnum deliveryAction,
                Set<String> connectionStrategyKeys, Map<String, String> fields, Map<String, Set<String>> mediaRoles,
                Map<String, Set<Integer>> stylePolicies, boolean versionedPreparationSupported,
                boolean frozenSubmissionSupported) {
            this(platformKeys, contentType, presentationSubtype, deliveryMode, deliveryAction, connectionStrategyKeys,
                    fields, mediaRoles, stylePolicies, versionedPreparationSupported, frozenSubmissionSupported,
                    PlatformProtocolIdentityModeEnum.FIXED, null, 0, 0);
        }

        public CombinationDTO {
            identityMode = identityMode == null ? PlatformProtocolIdentityModeEnum.FIXED : identityMode;
            platformKeys = Set.copyOf(platformKeys);
            connectionStrategyKeys = Set.copyOf(connectionStrategyKeys);
            fields = Map.copyOf(fields);
            mediaRoles = mediaRoles.entrySet().stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                    Map.Entry::getKey, entry -> Set.copyOf(entry.getValue())));
            stylePolicies = stylePolicies.entrySet().stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                    Map.Entry::getKey, entry -> Set.copyOf(entry.getValue())));
        }
    }
}
