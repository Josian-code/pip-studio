package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 服务端解析的无秘密原协议身份；规则证据与连接目标摘要分开。 */
public record PlatformProtocolBindingSnapshotDTO(
        @Schema(description = "绑定快照版本，当前为 1") int schemaVersion,
        @Schema(description = "原真实平台稳定键") String platformKey,
        @Schema(description = "原连接策略键") String connectionStrategyKey,
        @Schema(description = "已部署协议族") String protocolKey,
        @Schema(description = "原精确协议版本") int protocolContractVersion,
        @Schema(description = "原受控端点配置键，不是地址") String endpointProfileKey,
        @Schema(description = "连接目标语义摘要，不包含普通字段规则") String bindingHash,
        @Schema(description = "原端点身份摘要，端点停用不改变它") String endpointProfileHash,
        @Schema(description = "来源场景键，作为配置证据") String sourceSceneKey,
        @Schema(description = "来源规则版本 ID") Long sourceRuleBundleId,
        @Schema(description = "来源规则摘要，普通字段变更不等于连接目标变化") String sourceRuleHash
) {}
