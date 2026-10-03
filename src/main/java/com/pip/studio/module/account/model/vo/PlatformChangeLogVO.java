package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformChangeLogDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 平台详情中的版本与变更摘要。 */
public record PlatformChangeLogVO(
        @Schema(description = "变更时间，UTC") LocalDateTime occurredAt,
        @Schema(description = "变更类型") String changeType,
        @Schema(description = "稳定资源标识") String resourceKey,
        @Schema(description = "变更前状态") String beforeStatus,
        @Schema(description = "变更后状态") String afterStatus,
        @Schema(description = "操作结果") String result,
        @Schema(description = "操作编号") String requestId,
        @Schema(description = "规则摘要") String ruleHash,
        @Schema(description = "操作者用户 ID") String operatorUserId
) {
    public static PlatformChangeLogVO from(PlatformChangeLogDTO value) {
        return new PlatformChangeLogVO(value.occurredAt(), value.changeType(), value.resourceKey(),
                value.beforeStatus(), value.afterStatus(), value.result(), value.requestId(), value.ruleHash(),
                value.operatorUserId() == null ? null : String.valueOf(value.operatorUserId()));
    }
}
