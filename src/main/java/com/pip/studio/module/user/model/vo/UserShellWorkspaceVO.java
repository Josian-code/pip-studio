package com.pip.studio.module.user.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 应用 Shell 工作空间快照。
 */
@Value
@Builder
@Schema(name = "UserShellWorkspaceVO", description = "应用 Shell 工作空间快照")
public class UserShellWorkspaceVO {

    @Schema(description = "工作空间 ID")
    @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING)
    Long id;

    @Schema(description = "工作空间名称")
    String name;

    @Schema(description = "工作空间状态")
    String status;

    @Schema(description = "默认时区")
    String defaultTimezone;
}
