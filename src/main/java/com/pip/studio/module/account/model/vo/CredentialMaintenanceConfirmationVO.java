package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.CredentialMaintenanceConfirmationDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 凭据维护确认摘要，确认成功后仍需调用维护执行接口。 */
public record CredentialMaintenanceConfirmationVO(
        @Schema(description = "Command ID，十进制字符串") String commandId,
        @Schema(description = "目标账号 ID，十进制字符串") String accountId,
        @Schema(description = "Command 当前状态") String status,
        @Schema(description = "migrate 或 rotate") String operation,
        @Schema(description = "本次冻结的非秘密目标密钥标识") String targetKeyId,
        @Schema(description = "动作过期时间，沿用系统 Command 时间口径") LocalDateTime expiresAt) {
    /** 只转换确认摘要，不执行迁移或轮换。 */
    public static CredentialMaintenanceConfirmationVO from(CredentialMaintenanceConfirmationDTO dto) {
        return new CredentialMaintenanceConfirmationVO(String.valueOf(dto.commandId()), String.valueOf(dto.accountId()),
                dto.status(), dto.operation(), dto.targetKeyId(), dto.expiresAt());
    }
}
