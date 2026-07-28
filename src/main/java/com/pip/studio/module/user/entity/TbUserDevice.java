package com.pip.studio.module.user.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 用户登录设备表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_user_device")
@Schema(name = "TbUserDevice", description = "用户登录设备表")
public class TbUserDevice extends BaseEntity {

    @Schema(description = "用户 ID")
    @TableField("f_user_id")
    private Long userId;

    @Schema(description = "设备稳定标识")
    @TableField("f_device_key")
    private String deviceKey;

    @Schema(description = "设备名称")
    @TableField("f_device_name")
    private String deviceName;

    @Schema(description = "客户端 IP")
    @TableField("f_ip_address")
    private String ipAddress;

    @Schema(description = "User-Agent")
    @TableField("f_user_agent")
    private String userAgent;

    @Schema(description = "认证 token 摘要")
    @TableField("f_token_digest")
    private String tokenDigest;

    @Schema(description = "是否当前会话")
    @TableField("f_current")
    private Boolean current;

    @Schema(description = "设备状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "最近登录时间")
    @TableField("f_last_login_time")
    private LocalDateTime lastLoginTime;

    @Schema(description = "最近活跃时间")
    @TableField("f_last_active_time")
    private LocalDateTime lastActiveTime;

    @Schema(description = "扩展元数据 JSON")
    @TableField("f_meta_json")
    private String metaJson;

    @Schema(description = "创建用户 ID")
    @TableField("f_create_user_id")
    private Long createUserId;

    @Schema(description = "更新用户 ID")
    @TableField("f_update_user_id")
    private Long updateUserId;
}
