package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformRuleTestGrantDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 后台短期测试资格；已签发不表示可提交，更不表示规则已验证。 */
public record PlatformRuleTestGrantVO(
        @Schema(description = "资格 ID") String id,
        @Schema(description = "Workspace ID") String workspaceId,
        @Schema(description = "账号 ID") String platformAccountId,
        @Schema(description = "实际测试操作者 ID") String operatorUserId,
        @Schema(description = "真实平台键") String platformKey,
        @Schema(description = "场景键") String sceneKey,
        @Schema(description = "场景 CAS") String sceneVersion,
        @Schema(description = "草稿规则 ID") String ruleBundleId,
        @Schema(description = "规则 CAS") String ruleVersion,
        @Schema(description = "规则摘要") String ruleHash,
        @Schema(description = "协议适配器键") String adapterKey,
        @Schema(description = "仅可用于已核实动作；生产限 saveDraft，test_review 模拟投稿仅在测试环境开放") String deliveryAction,
        @Schema(description = "账号身份版本") Integer identityVersion,
        @Schema(description = "账号授权版本") Integer authVersion,
        @Schema(description = "加密凭据存储 CAS 版本，不含凭据本身") String credentialVersion,
        @Schema(description = "账号连接策略") String connectionStrategyKey,
        @Schema(description = "授权有效期，UTC") LocalDateTime authExpiresAt,
        @Schema(description = "资格截止时间，UTC") LocalDateTime validUntil,
        @Schema(description = "issued/revoked；过期还需比较截止时间") String status,
        @Schema(description = "原请求键") String requestId,
        @Schema(description = "签发审核人 ID") String createUserId,
        @Schema(description = "CAS 版本") String version,
        @Schema(description = "创建时间") LocalDateTime createTime
) {
    public static PlatformRuleTestGrantVO from(PlatformRuleTestGrantDTO value) {
        return new PlatformRuleTestGrantVO(String.valueOf(value.id()), String.valueOf(value.workspaceId()),
                String.valueOf(value.platformAccountId()), String.valueOf(value.operatorUserId()),
                value.platformKey(), value.sceneKey(), String.valueOf(value.sceneVersion()),
                String.valueOf(value.ruleBundleId()), String.valueOf(value.ruleVersion()), value.ruleHash(),
                value.adapterKey(), value.deliveryAction(), value.identityVersion(), value.authVersion(),
                value.credentialVersion() == null ? null : value.credentialVersion().toString(),
                value.connectionStrategyKey(), value.authExpiresAt(), value.validUntil(), value.status(),
                value.requestId(), String.valueOf(value.createUserId()), String.valueOf(value.version()),
                value.createTime());
    }
}
