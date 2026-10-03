package com.pip.studio.module.admin.model.vo;

import com.pip.studio.module.admin.model.dto.AdminPermissionSubjectDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 明确授权对象的有限快照，原显式标记不代表用户当前有效能力。 */
public record AdminPermissionSubjectVO(
        @Schema(description = "目标用户 ID，十进制字符串") String userId,
        @Schema(description = "当前显示名，删除后为空") String name,
        @Schema(description = "用户当前是否有效；失效用户只能撤销") boolean active,
        @Schema(description = "六项可维护职责，不含授权管理员自身") List<GrantVO> grants
) {
    /** 原 ID/CAS 均保持字符串，缺记录和删除记录严格区分。 */
    public record GrantVO(
            @Schema(description = "稳定社交平台权限码") String permission,
            @Schema(description = "中文职责名称") String name,
            @Schema(description = "原授予 ID，不存在为 null") String grantId,
            @Schema(description = "原 CAS，不存在为 null") String version,
            @Schema(description = "记录中的启用标记，不替代用户有效性检查") boolean enabled,
            @Schema(description = "已删除记录不可覆盖或复活") boolean deleted
    ) {}

    /** 转换有限引用，不暴露变更原因或用户联系方式。 */
    public static AdminPermissionSubjectVO from(AdminPermissionSubjectDTO value) {
        return new AdminPermissionSubjectVO(value.userId().toString(), value.name(), value.active(),
                value.grants().stream().map(row -> new GrantVO(row.permission().getValue(), row.permission().getDesc(),
                        row.grantId() == null ? null : row.grantId().toString(),
                        row.version() == null ? null : row.version().toString(), row.enabled(), row.deleted())).toList());
    }
}
