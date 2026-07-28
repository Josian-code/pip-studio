package com.pip.studio.module.publish.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 平台草稿表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_publish_draft")
@Schema(name = "TbPublishDraft", description = "平台草稿表")
public class TbPublishDraft extends BaseEntity {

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

    @Schema(description = "草稿类型")
    @TableField("f_draft_type")
    private String draftType;

    @Schema(description = "外部草稿 ID")
    @TableField("f_external_draft_id")
    private String externalDraftId;

    @Schema(description = "外部媒体 ID")
    @TableField("f_external_media_id")
    private String externalMediaId;

    @Schema(description = "草稿标题")
    @TableField("f_title")
    private String title;

    @Schema(description = "草稿状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "草稿 JSON")
    @TableField("f_draft_json")
    private String draftJson;

    @Schema(description = "外部 URL")
    @TableField("f_external_url")
    private String externalUrl;

    @Schema(description = "提交时间")
    @TableField("f_submitted_time")
    private LocalDateTime submittedTime;

    @Schema(description = "过期时间")
    @TableField("f_expire_time")
    private LocalDateTime expireTime;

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
