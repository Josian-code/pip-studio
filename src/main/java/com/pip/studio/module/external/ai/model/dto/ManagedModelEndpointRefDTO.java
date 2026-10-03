package com.pip.studio.module.external.ai.model.dto;

import com.pip.studio.common.enums.ModelConnectionProtocolEnum;

/**
 * 托管端点本地部署描述，不读取网络或表示供应商验证成功。
 *
 * @param endpointRef 非秘密部署引用
 * @param protocol 已实现协议
 * @param identityHash 绑定引用、协议和完整规范化 Base URL 的摘要，不包含秘密
 * @param credentialConfigured 当前部署秘密字段完整；不是令牌有效性保证
 */
public record ManagedModelEndpointRefDTO(String endpointRef, ModelConnectionProtocolEnum protocol,
        String identityHash, boolean credentialConfigured) {
}
