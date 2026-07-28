package com.pip.studio.module.user.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 用户资料更新响应。
 */
@Value
@Builder
@Schema(name = "UserProfileUpdateVO", description = "用户资料更新响应")
public class UserProfileUpdateVO {

    @Schema(description = "是否更新成功")
    Boolean ok;

    @Schema(description = "用户 ID")
    Long userId;

    @Schema(description = "登录用户名")
    String name;
}
