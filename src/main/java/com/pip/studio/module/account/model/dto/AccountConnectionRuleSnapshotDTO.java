package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** Command 的精确规则选择证据；候选期限由服务端冻结，不表示发布资格。 */
public record AccountConnectionRuleSnapshotDTO(
        @Schema(description = "原明确场景键") String sceneKey,
        @Schema(description = "原规则版本 ID") Long ruleBundleId,
        @Schema(description = "原规则规范摘要") String ruleHash,
        @Schema(description = "候选连接首次执行截止时间，UTC；普通路径为空") LocalDateTime bootstrapValidUntil) {}
