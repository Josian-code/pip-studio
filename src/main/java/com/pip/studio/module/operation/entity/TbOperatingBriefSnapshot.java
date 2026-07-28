package com.pip.studio.module.operation.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 运营上下文快照表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_operating_brief_snapshot")
@Schema(name = "TbOperatingBriefSnapshot", description = "运营上下文快照表")
public class TbOperatingBriefSnapshot extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "平台账号 ID")
    @TableField("f_platform_account_id")
    private Long platformAccountId;

    @Schema(description = "快照来源类型")
    @TableField("f_source_type")
    private String sourceType;

    @Schema(description = "来源引用 ID")
    @TableField("f_source_ref_id")
    private Long sourceRefId;

    @Schema(description = "账号名称")
    @TableField("f_account_name")
    private String accountName;

    @Schema(description = "运营上下文 JSON")
    @TableField("f_brief_json")
    private String briefJson;

    @Schema(description = "来源内容 Hash")
    @TableField("f_source_hash")
    private String sourceHash;

    @Schema(description = "快照原因")
    @TableField("f_snapshot_reason")
    private String snapshotReason;

    @Schema(description = "记录状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "Trace ID")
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
