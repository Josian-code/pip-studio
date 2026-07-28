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

    @TableField("f_channel_id")
    private Long channelId;

    @TableField("f_hub_url")
    private String hubUrl;

    @TableField("f_hub_url_hash")
    private String hubUrlHash;

    @TableField("f_topic_url")
    private String topicUrl;

    @TableField("f_topic_url_hash")
    private String topicUrlHash;

    @TableField("f_callback_key")
    private String callbackKey;

    @TableField("f_secret_ref")
    private String secretRef;

    @TableField("f_status")
    private String status;

    @TableField("f_verification_status")
    private String verificationStatus;

    @TableField("f_lease_seconds")
    private Integer leaseSeconds;

    @TableField("f_lease_expires_at")
    private LocalDateTime leaseExpiresAt;

    @TableField("f_renew_at")
    private LocalDateTime renewAt;

    @TableField("f_next_action_time")
    private LocalDateTime nextActionTime;

    @TableField("f_last_request_time")
    private LocalDateTime lastRequestTime;

    @TableField("f_last_verification_time")
    private LocalDateTime lastVerificationTime;

    @TableField("f_last_callback_time")
    private LocalDateTime lastCallbackTime;

    @TableField("f_last_success_time")
    private LocalDateTime lastSuccessTime;

    @TableField("f_failure_count")
    private Integer failureCount;

    @TableField("f_last_error_code")
    private String lastErrorCode;

    @TableField("f_last_error_message")
    private String lastErrorMessage;

    @TableField(value = "f_diagnostic_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String diagnosticJson;
}
