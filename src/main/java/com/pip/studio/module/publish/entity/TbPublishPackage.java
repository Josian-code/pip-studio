package com.pip.studio.module.publish.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 发布包表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_publish_package")
@Schema(name = "TbPublishPackage", description = "发布包表")
public class TbPublishPackage extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "内容资产 ID")
    @TableField("f_content_item_id")
    private Long contentItemId;

    @Schema(description = "平台账号 ID")
    @TableField("f_platform_account_id")
    private Long platformAccountId;

    @Schema(description = "Command ID")
    @TableField("f_command_id")
    private Long commandId;

    @Schema(description = "Job ID")
    @TableField("f_job_id")
    private Long jobId;

    @Schema(description = "发布包类型")
    @TableField("f_package_type")
    private String packageType;

    @Schema(description = "平台标识")
    @TableField("f_platform_key")
    private String platformKey;

    @Schema(description = "内容类型")
    @TableField("f_content_type")
    private String contentType;

    @Schema(description = "发布包标题")
    @TableField("f_title")
    private String title;

    @Schema(description = "发布包状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "幂等键")
    @TableField("f_idempotency_key")
    private String idempotencyKey;

    @Schema(description = "发布包 Payload JSON")
    @TableField("f_package_json")
    private String packageJson;

    @Schema(description = "策略快照 JSON")
    @TableField("f_policy_snapshot_json")
    private String policySnapshotJson;

    @Schema(description = "追踪 ID")
    @TableField("f_trace_id")
    private String traceId;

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
