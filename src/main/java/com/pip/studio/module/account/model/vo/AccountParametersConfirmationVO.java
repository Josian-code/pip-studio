package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.AccountParametersConfirmationDTO;
import com.pip.studio.module.account.model.dto.PlatformConnectionConfigSpecDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 可恢复的原确认；不带执行时秘密。 */
public record AccountParametersConfirmationVO(
        @Schema(description = "Command ID") String commandId,
        @Schema(description = "原空间 ID") String workspaceId,
        @Schema(description = "原账号 ID") String accountId,
        @Schema(description = "原 Command 状态") String status,
        @Schema(description = "原确认首次执行截止时间") LocalDateTime confirmationExpiresAt,
        @Schema(description = "冻结方式键") String methodKey,
        @Schema(description = "冻结方式名称") String methodName,
        @Schema(description = "冻结的非秘密参数") Map<String, String> values,
        @Schema(description = "原字段定义，不能用当前新版替换原审阅") List<PlatformConnectionConfigSpecDTO.FieldDTO> fields) {
    public static AccountParametersConfirmationVO from(AccountParametersConfirmationDTO value) {
        return new AccountParametersConfirmationVO(value.commandId().toString(), value.workspaceId().toString(),
                value.accountId().toString(), value.status(), value.confirmationExpiresAt(), value.methodKey(),
                value.methodName(), value.values(), value.fields());
    }
}
