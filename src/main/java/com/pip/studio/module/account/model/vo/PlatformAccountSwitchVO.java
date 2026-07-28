package com.pip.studio.module.account.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 切换当前平台账号响应。
 */
@Value
@Builder
@Schema(name = "PlatformAccountSwitchVO", description = "切换当前平台账号响应")
public class PlatformAccountSwitchVO {

    @Schema(description = "是否切换成功")
    Boolean ok;

    @Schema(description = "当前平台账号 ID")
    Long activePlatformAccountId;

    @Schema(description = "当前平台标识")
    String activePlatformKey;
}
