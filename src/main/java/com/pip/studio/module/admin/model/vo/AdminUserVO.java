package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 管理后台用户响应。
 */
@Value
@Builder
@Schema(name = "AdminUserVO", description = "管理后台用户响应")
public class AdminUserVO {

    @Schema(description = "用户 ID")
    Long id;

    @Schema(description = "用户名称")
    String name;

    @Schema(description = "用户角色")
    String role;

    @Schema(description = "创建时间")
    String createdAt;
}
