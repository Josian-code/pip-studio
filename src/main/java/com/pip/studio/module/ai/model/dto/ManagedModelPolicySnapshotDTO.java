package com.pip.studio.module.ai.model.dto;

import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;

/**
 * AI Owner 的不可变模型条件与当前控制状态；不包含任何密钥、原始响应或运行许可。
 *
 * @param id 不可变策略 ID
 * @param policyKey 全局永久策略键和创建幂等键
 * @param name 随策略冻结的展示名称
 * @param role strategy/executor/image
 * @param protocol 本地已实现协议；不表示供应商已验证
 * @param spec 非秘密调用条件；生成执行器仍需落实限制
 * @param endpointIdentityHash 部署引用、协议和规范化目标地址摘要，不包含秘密
 * @param configurationHash 不可变条件摘要，不是整个创作 inputHash
 * @param enabled 当前控制开关；不代表预算批准或生成就绪
 * @param selectedDefault 是否当前角色默认；停用仍保留
 * @param version 启停与默认控制 CAS 版本，非可改写的条件版本
 */
public record ManagedModelPolicySnapshotDTO(Long id, String policyKey, String name,
        CreationModelRoleEnum role, ModelConnectionProtocolEnum protocol, ManagedModelSpecDTO spec,
        String endpointIdentityHash, String configurationHash, boolean enabled, boolean selectedDefault, Long version) {
}
