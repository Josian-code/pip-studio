package com.pip.studio.module.publish.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 发布回执表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_publish_receipt")
@Schema(name = "TbPublishReceipt", description = "发布回执表")
public class TbPublishReceipt extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "发布包 ID")
    @TableField("f_publish_package_id")
    private Long publishPackageId;

    @Schema(description = "发布尝试 ID")
    @TableField("f_publish_attempt_id")
    private Long publishAttemptId;

    @Schema(description = "内容资产 ID")
    @TableField("f_content_item_id")
    private Long contentItemId;

    @Schema(description = "平台账号 ID")
    @TableField("f_platform_account_id")
    private Long platformAccountId;

    @Schema(description = "平台标识")
    @TableField("f_platform_key")
    private String platformKey;

    @Schema(description = "回执类型")
    @TableField("f_receipt_type")
    private String receiptType;

    @Schema(description = "外部引用 ID")
    @TableField("f_external_ref_id")
    private String externalRefId;

    @Schema(description = "已验签的平台审核事件标识，仅 providerStatus 回执使用")
    @TableField("f_provider_event_id")
    private String providerEventId;

    @Schema(description = "同一投稿的审核事件递增序号，乱序到达不改变最新结果")
    @TableField("f_provider_sequence")
    private Long providerSequence;

    @Schema(description = "平台事件 UTC 时间，不作为结果先后顺序")
    @TableField("f_provider_occurred_at_utc")
    private LocalDateTime providerOccurredAtUtc;

    @Schema(description = "外部 URL")
    @TableField("f_external_url")
    private String externalUrl;

    @Schema(description = "回执状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "回执 JSON")
    @TableField("f_receipt_json")
    private String receiptJson;

    @Schema(description = "收到回执时间")
    @TableField("f_received_time")
    private LocalDateTime receivedTime;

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
