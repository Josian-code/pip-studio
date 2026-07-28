package com.pip.studio.module.user.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 我的账户社交账号绑定请求。
 */
@Data
@Schema(name = "UserSocialBindForm", description = "我的账户社交账号绑定请求")
public class UserSocialBindForm {

    @Schema(description = "社交平台：wechat / qq")
    private String provider;

    @Schema(description = "是否绑定，false 表示解绑")
    private Boolean bind;

    @Schema(description = "第三方 OpenID，正式 OAuth 接入后由后端外部适配模块写入")
    private String openId;

    @Schema(description = "第三方昵称")
    private String displayName;
}
