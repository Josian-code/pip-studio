package com.pip.studio.module.account.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 平台账号详情响应。
 */
@Value
@Builder
@Schema(name = "PlatformAccountDetailVO", description = "平台账号详情响应")
public class PlatformAccountDetailVO {

    @Schema(description = "是否请求成功")
    Boolean ok;

    @Schema(description = "账号详情")
    PlatformAccountVO account;

    @Schema(description = "账号 ID")
    Long selectedAccountId;

    @Schema(description = "账号表单模式，new 或 edit")
    String accountFormMode;

}
