package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.AccountConnectionActionDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** ID 以字符串输出；只表示确认和执行状态，不声称已获得平台发送权限。 */
public record AccountConnectionActionVO(
        @Schema(description = "Command ID") String commandId,
        @Schema(description = "账号 ID") String accountId,
        @Schema(description = "verify/refresh/disconnect；后者仅在本系统断开") String operation,
        @Schema(description = "Command 或已创建 Job 的当前状态") String status,
        @Schema(description = "Job ID；尚未创建任务或同步断开时为空") String jobId,
        @Schema(description = "确认可用于首次执行的截止时间") LocalDateTime confirmationExpiresAt,
        @Schema(description = "原确认的无秘密连接目标") AccountConnectionConfirmationTargetVO target) {
    public static AccountConnectionActionVO from(AccountConnectionActionDTO value) {
        return new AccountConnectionActionVO(value.commandId().toString(), value.accountId().toString(),
                value.operation(), value.status(), value.jobId() == null ? null : value.jobId().toString(),
                value.confirmationExpiresAt(), AccountConnectionConfirmationTargetVO.from(value.target()));
    }
}
