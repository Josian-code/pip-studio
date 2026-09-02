package com.pip.studio.module.inspiration.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * WebSub 订阅技术状态。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_inspiration_websub_subscription", autoResultMap = true)
@Schema(name = "TbInspirationWebSubSubscription", description = "WebSub 订阅技术状态")
public class TbInspirationWebSubSubscription extends BaseEntity {

    @Schema(description = "关联的统一灵感渠道 ID")
    @TableField("f_channel_id")
    private Long channelId;

    @Schema(description = "WebSub hub 规范地址")
    @TableField("f_hub_url")
    private String hubUrl;

    @Schema(description = "WebSub hub 规范地址 SHA-256")
    @TableField("f_hub_url_hash")
    private String hubUrlHash;

    @Schema(description = "WebSub topic/self 规范地址")
    @TableField("f_topic_url")
    private String topicUrl;

    @Schema(description = "WebSub topic/self 规范地址 SHA-256")
    @TableField("f_topic_url_hash")
    private String topicUrlHash;

    @Schema(description = "不可预测的公开回调查询 key")
    @TableField("f_callback_key")
    private String callbackKey;

    @Schema(description = "回调签名密钥引用，只保存派生密钥版本和引用，不保存明文密钥")
    @TableField("f_secret_ref")
    private String secretRef;

    @Schema(description = "生命周期状态：discovered、subscribing、subscribed、unsubscribing、unsubscribed、failed")
    @TableField("f_status")
    private String status;

    @Schema(description = "验证状态：unverified、pending、verified、denied、failed")
    @TableField("f_verification_status")
    private String verificationStatus;

    @Schema(description = "hub 最后确认的租约秒数")
    @TableField("f_lease_seconds")
    private Integer leaseSeconds;

    @Schema(description = "当前租约 UTC 到期时间")
    @TableField("f_lease_expires_at")
    private LocalDateTime leaseExpiresAt;

    @Schema(description = "计划发起续期的 UTC 时间")
    @TableField("f_renew_at")
    private LocalDateTime renewAt;

    @Schema(description = "多实例可领取的下一次协议动作 UTC 时间")
    @TableField("f_next_action_time")
    private LocalDateTime nextActionTime;

    @Schema(description = "最近一次 subscribe 或 unsubscribe 请求时间")
    @TableField("f_last_request_time")
    private LocalDateTime lastRequestTime;

    @Schema(description = "最近一次 hub 验证回调时间")
    @TableField("f_last_verification_time")
    private LocalDateTime lastVerificationTime;

    @Schema(description = "最近一次通过安全校验的内容通知时间")
    @TableField("f_last_callback_time")
    private LocalDateTime lastCallbackTime;

    @Schema(description = "最近一次成功完成订阅、续期、取消或通知入队时间")
    @TableField("f_last_success_time")
    private LocalDateTime lastSuccessTime;

    @Schema(description = "连续协议失败次数")
    @TableField("f_failure_count")
    private Integer failureCount;

    @Schema(description = "最近协议错误代码，无错误使用 none")
    @TableField("f_last_error_code")
    private String lastErrorCode;

    @Schema(description = "最近协议错误摘要，不保存密钥和原始回调正文")
    @TableField("f_last_error_message")
    private String lastErrorMessage;

    @Schema(description = "WebSub 协议诊断、状态来源和最近动作摘要")
    @TableField(value = "f_diagnostic_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String diagnosticJson;
}
