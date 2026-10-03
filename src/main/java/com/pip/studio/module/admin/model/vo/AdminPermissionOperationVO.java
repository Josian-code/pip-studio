package com.pip.studio.module.admin.model.vo;

import com.pip.studio.module.admin.model.dto.AdminPermissionOperationDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.ZoneOffset;

/** 原授权变更及其历史执行结果；不是当前权限快照。 */
public record AdminPermissionOperationVO(
        @Schema(description = "原 Command ID") String commandId,
        @Schema(description = "原小写 UUID，不得因超时换键") String requestId,
        @Schema(description = "awaitingConfirmation/succeeded/canceled") String status,
        @Schema(description = "原冻结授权摘要，确认/取消必须原样携带") String scopeHash,
        @Schema(description = "原请求创建时间，UTC ISO-8601") Instant createdAt,
        @Schema(description = "确认截止，过期仍可查询/取消，不释放永久请求键") Instant expiresAt,
        @Schema(description = "原成功确认时间，未成功为空") Instant confirmedAt,
        @Schema(description = "用户须查看的原冻结变更") ChangeVO change,
        @Schema(description = "原成功结果，未成功为空；不反映后来撤权") ResultVO result
) {
    /** 授权内容只在准备时冻结，确认请求不能改换任一字段。 */
    public record ChangeVO(
            @Schema(description = "原目标用户 ID") String subjectUserId,
            @Schema(description = "原目标显示名") String subjectName,
            @Schema(description = "原权限码") String permission,
            @Schema(description = "职责说明") String permissionName,
            @Schema(description = "原授予 ID，可空") String grantId,
            @Schema(description = "原 CAS，可空") String expectedVersion,
            @Schema(description = "原启用标记") boolean previousEnabled,
            @Schema(description = "将写入的启用标记") boolean enabled,
            @Schema(description = "原变更原因") String reason
    ) {}

    /** 原结果与当前查询分开，避免重放旧成功时覆盖后来的变更。 */
    public record ResultVO(
            @Schema(description = "原写入记录 ID") String grantId,
            @Schema(description = "原对象 ID") String subjectUserId,
            @Schema(description = "原职责") String permission,
            @Schema(description = "原写入标记") boolean enabled,
            @Schema(description = "原结果 CAS") String version
    ) {}

    /** 显式投影不输出执行内部 JSON 或其他人的权限。 */
    public static AdminPermissionOperationVO from(AdminPermissionOperationDTO value) {
        var command = value.command();
        var change = value.change();
        var result = value.result();
        return new AdminPermissionOperationVO(command.commandId().toString(), command.requestId(), command.status(),
                command.scopeHash(), command.createdAt().toInstant(ZoneOffset.UTC),
                command.expiresAt().toInstant(ZoneOffset.UTC),
                command.confirmedAt() == null ? null : command.confirmedAt().toInstant(ZoneOffset.UTC),
                new ChangeVO(change.subjectUserId().toString(), change.subjectName(), change.permission().getValue(),
                        change.permission().getDesc(), change.grantId() == null ? null : change.grantId().toString(),
                        change.expectedVersion() == null ? null : change.expectedVersion().toString(),
                        change.previousEnabled(), change.enabled(), change.reason()),
                result == null ? null : new ResultVO(result.grantId().toString(), result.subjectUserId().toString(),
                        result.permission().getValue(), result.enabled(), result.version().toString()));
    }
}
