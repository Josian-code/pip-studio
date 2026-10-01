package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.AccountCredentialConfirmationDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 凭据配置确认摘要，不含秘密、密文或凭据引用。 */
public record AccountCredentialConfirmationVO(
        @Schema(description = "Command ID，十进制字符串") String commandId,
        @Schema(description = "账号 ID，十进制字符串") String accountId,
        @Schema(description = "本次冻结的外部身份") String externalIdentity,
        @Schema(description = "Command 当前状态") String status,
        @Schema(description = "确认过期时间，沿用 Command 服务端时间") LocalDateTime expiresAt,
        @Schema(description = "原确认的无秘密连接目标") AccountConnectionConfirmationTargetVO target) {
    /** 仅转换无秘密摘要。 */
    public static AccountCredentialConfirmationVO from(AccountCredentialConfirmationDTO dto) {
        return new AccountCredentialConfirmationVO(dto.commandId().toString(), dto.accountId().toString(),
                dto.externalIdentity(), dto.status(), dto.expiresAt(), AccountConnectionConfirmationTargetVO.from(dto.target()));
    }
}
