package com.pip.studio.module.account.model.dto;

import java.time.LocalDateTime;

/** 原确认目标的脱敏摘要，不暴露地址或完整绑定快照。 */
public record AccountConnectionConfirmationTargetDTO(String sceneKey, Long ruleBundleId, String ruleHash,
        String connectionStrategyKey, String protocolKey, Integer protocolContractVersion,
        String endpointProfileKey, LocalDateTime bootstrapValidUntil) {
    public static AccountConnectionConfirmationTargetDTO from(String strategy, AccountConnectionRuleSnapshotDTO rule,
            PlatformProtocolBindingSnapshotDTO binding) {
        return new AccountConnectionConfirmationTargetDTO(rule == null ? null : rule.sceneKey(),
                rule == null ? null : rule.ruleBundleId(), rule == null ? null : rule.ruleHash(), strategy,
                binding == null ? null : binding.protocolKey(), binding == null ? null : binding.protocolContractVersion(),
                binding == null ? null : binding.endpointProfileKey(), rule == null ? null : rule.bootstrapValidUntil());
    }
}
