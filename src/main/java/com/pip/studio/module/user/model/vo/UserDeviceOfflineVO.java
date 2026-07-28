package com.pip.studio.module.user.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 用户设备下线响应。
 */
@Value
@Builder
@Schema(name = "UserDeviceOfflineVO", description = "用户设备下线响应")
public class UserDeviceOfflineVO {

    @Schema(description = "是否操作成功")
    Boolean ok;

    @Schema(description = "下线设备数量")
    Integer offlineCount;

    @Schema(description = "操作提示")
    String message;
}
