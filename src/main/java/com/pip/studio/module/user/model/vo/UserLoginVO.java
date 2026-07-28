package com.pip.studio.module.user.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 登录响应。
 */
@Value
@Builder
@Schema(name = "UserLoginVO", description = "登录响应")
public class UserLoginVO {

    @Schema(description = "是否登录成功")
    Boolean ok;

    @Schema(description = "登录 token 请求头名称")
    String tokenName;

    @Schema(description = "登录 token 值，前端存入本地缓存后通过请求头提交")
    String tokenValue;

    @Schema(description = "登录后的会话快照")
    UserSessionVO session;
}
