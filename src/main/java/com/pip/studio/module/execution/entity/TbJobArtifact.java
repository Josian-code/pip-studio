package com.pip.studio.module.execution.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * Job 产物表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_job_artifact")
@Schema(name = "TbJobArtifact", description = "Job 产物表")
public class TbJobArtifact extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "Command ID")
    @TableField("f_command_id")
    private Long commandId;

    @Schema(description = "Job ID，对应 tb_job.f_id")
    @TableField("f_job_id")
    private Long jobId;

    @Schema(description = "产物类型")
    @TableField("f_artifact_type")
    private String artifactType;

    @Schema(description = "产物名称")
    @TableField("f_artifact_name")
    private String artifactName;

    @Schema(description = "存储类型")
    @TableField("f_storage_kind")
    private String storageKind;

    @Schema(description = "存储 Key")
    @TableField("f_storage_key")
    private String storageKey;

    @Schema(description = "内容类型")
    @TableField("f_content_type")
    private String contentType;

    @Schema(description = "校验和")
    @TableField("f_checksum")
    private String checksum;

    @Schema(description = "字节大小")
    @TableField("f_size_bytes")
    private Long sizeBytes;

    @Schema(description = "产物 Payload JSON")
    @TableField("f_payload_json")
    private String payloadJson;

    @Schema(description = "摘要 JSON")
    @TableField("f_summary_json")
    private String summaryJson;

    @Schema(description = "记录状态")
    @TableField("f_status")
    private String status;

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
