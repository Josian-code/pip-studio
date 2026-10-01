package com.pip.studio.module.account.model.dto;

/**
 * 发布/查询 Owner 从原不可变包构造的凭据期待值，不接收客户端秘密或当前默认账号。
 *
 * @param accountId 原目标账号
 * @param identityVersion 原账号身份业务版本
 * @param authVersion 原授权业务版本
 * @param credentialVersion 原凭据存储版本，允许零，不允许缺省或读取最新
 * @param bindingSnapshot 原无秘密协议目标，非当前规则默认值
 */
public record PlatformProtocolCredentialReadDTO(Long accountId, int identityVersion, int authVersion,
        Long credentialVersion, PlatformProtocolBindingSnapshotDTO bindingSnapshot) {}
