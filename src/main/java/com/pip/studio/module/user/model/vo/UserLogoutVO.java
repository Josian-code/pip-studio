package com.pip.studio.module.user.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 退出登录响应。
 */
@Value
@Builder
@Schema(name = "UserLogoutVO", description = "退出登录响应")
public class UserLogoutVO {

    @Schema(description = "是否退出成功")
    Boolean ok;
}
