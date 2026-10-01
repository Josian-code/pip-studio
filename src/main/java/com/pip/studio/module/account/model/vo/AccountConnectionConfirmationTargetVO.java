package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.AccountConnectionConfirmationTargetDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 确认及恢复使用同一原目标摘要，前台不能以当前方案替代。 */
public record AccountConnectionConfirmationTargetVO(
        @Schema(description = "原场景，旧 fixed 无选择时为空") String sceneKey,
        @Schema(description = "原规则 ID，十进制字符串") String ruleBundleId,
        @Schema(description = "原规则摘要") String ruleHash,
        @Schema(description = "原连接策略") String connectionStrategyKey,
        @Schema(description = "原协议族，fixed 为空") String protocolKey,
        @Schema(description = "原精确协议版本，fixed 为空") Integer protocolContractVersion,
        @Schema(description = "原部署端点引用，不是地址") String endpointProfileKey,
        @Schema(description = "原候选首次执行截止，UTC；普通为空") LocalDateTime bootstrapValidUntil) {
    public static AccountConnectionConfirmationTargetVO from(AccountConnectionConfirmationTargetDTO value) {
        return value == null ? null : new AccountConnectionConfirmationTargetVO(value.sceneKey(),
                value.ruleBundleId() == null ? null : value.ruleBundleId().toString(), value.ruleHash(),
                value.connectionStrategyKey(), value.protocolKey(), value.protocolContractVersion(),
                value.endpointProfileKey(), value.bootstrapValidUntil());
    }
}
