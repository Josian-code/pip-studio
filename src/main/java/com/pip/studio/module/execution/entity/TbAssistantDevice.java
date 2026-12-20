package com.pip.studio.module.execution.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/** 设备绑定、检测摘要及失效时间。 */
@Getter
@Setter
@TableName("tb_assistant_device")
public class TbAssistantDevice extends BaseEntity {
    /** 所属工作空间。 */
    @TableField("f_workspace_id")
    private Long workspaceId;
    /** 设备所有人。 */
    @TableField("f_user_id")
    private Long userId;
    /** 用户确认的设备别名。 */
    @TableField("f_alias")
    private String alias;
    /** pending / proposed / paired / revoked。 */
    @TableField("f_status")
    private String status;
    /** 一次性配对挑战摘要。 */
    @TableField("f_challenge_hash")
    private String challengeHash;
    /** 设备生成的随机密钥摘要。 */
    @TableField("f_credential_hash")
    private String credentialHash;
    /** 两端显示的短核对码。 */
    @TableField("f_verification")
    private String verification;
    /** 配对挑战或授权到期时间，毫秒。 */
    @TableField("f_expires_at")
    private Long expiresAt;
    /** 最近上报时间，毫秒。 */
    @TableField("f_last_seen_at")
    private Long lastSeenAt;
    /** 最近检测时间，毫秒。 */
    @TableField("f_checked_at")
    private Long checkedAt;
    /** 最近请求检测时间，毫秒。 */
    @TableField("f_refresh_at")
    private Long refreshAt;
    /** 已同意共享的内核状态摘要。 */
    @TableField("f_capabilities")
    private String capabilities;
}
