package com.pip.studio.module.user.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 用户登录设备响应。
 */
@Value
@Builder
@Schema(name = "UserDeviceVO", description = "用户登录设备响应")
public class UserDeviceVO {

    @Schema(description = "设备记录 ID")
    Long id;

    @Schema(description = "设备名称")
    String deviceName;

    @Schema(description = "客户端 IP")
    String ipAddress;

    @Schema(description = "是否当前会话")
    Boolean current;

    @Schema(description = "设备状态")
    String status;

    @Schema(description = "最近活跃时间")
    String lastActiveAt;
}
