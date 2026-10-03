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
        @Schema(description = "来源规则摘要，普通字段变更不等于连接目标变化") String sourceRuleHash,
        @Schema(description = "原平台接入应用稳定键，可空") String applicationKey,
        @Schema(description = "原平台接入应用脱敏配置摘要，可空") String applicationHash
) {
    /** 兼容历史快照；旧固定/协议目标没有应用配置摘要。 */
    public PlatformProtocolBindingSnapshotDTO(int schemaVersion, String platformKey, String connectionStrategyKey,
            String protocolKey, int protocolContractVersion, String endpointProfileKey, String bindingHash,
            String endpointProfileHash, String sourceSceneKey, Long sourceRuleBundleId, String sourceRuleHash) {
        this(schemaVersion, platformKey, connectionStrategyKey, protocolKey, protocolContractVersion,
                endpointProfileKey, bindingHash, endpointProfileHash, sourceSceneKey, sourceRuleBundleId,
                sourceRuleHash, null, null);
    }
}
