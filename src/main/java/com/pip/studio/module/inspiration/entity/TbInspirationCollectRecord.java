package com.pip.studio.module.inspiration.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 渠道一次采集、验证、导入或补采的执行事实实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_inspiration_collect_record", autoResultMap = true)
@Schema(name = "TbInspirationCollectRecord", description = "灵感渠道采集记录表")
public class TbInspirationCollectRecord extends BaseEntity {

    @TableField("f_channel_id")
    private Long channelId;

    @TableField("f_workspace_id")
    private Long workspaceId;

    @TableField("f_job_id")
    private Long jobId;

    @TableField("f_execution_token")
    private String executionToken;

    @TableField("f_collect_mode")
    private String collectMode;

    @TableField("f_adapter_code")
    private String adapterCode;

    @TableField("f_auth_mode")
    private String authMode;

    @TableField("f_channel_config_schema_version")
    private String channelConfigSchemaVersion;

    @TableField("f_channel_config_hash")
    private String channelConfigHash;

    @TableField(value = "f_execution_snapshot_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String executionSnapshotJson;

    @TableField("f_source_revision")
    private String sourceRevision;

    @TableField(value = "f_input_checkpoint_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String inputCheckpointJson;

    @TableField(value = "f_output_checkpoint_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String outputCheckpointJson;

    @TableField("f_trigger_type")
    private String triggerType;

    @TableField("f_record_type")
    private String recordType;

    @TableField("f_snapshot_authoritative")
    private Boolean snapshotAuthoritative;

    @TableField("f_stage")
    private String stage;

    @TableField("f_status")
    private String status;

    @TableField("f_status_reason")
    private String statusReason;

    @TableField("f_started_time")
    private LocalDateTime startedTime;

    @TableField("f_finished_time")
    private LocalDateTime finishedTime;

    @TableField("f_fetched_count")
    private Integer fetchedCount;

    @TableField("f_valid_count")
    private Integer validCount;

    @TableField("f_invalid_count")
    private Integer invalidCount;

    @TableField("f_inserted_count")
    private Integer insertedCount;

    @TableField("f_updated_count")
    private Integer updatedCount;

    @TableField("f_unchanged_count")
    private Integer unchangedCount;

    @TableField("f_normalized_count")
    private Integer normalizedCount;

    @TableField("f_failed_count")
    private Integer failedCount;

    @TableField("f_skipped_count")
    private Integer skippedCount;

    @TableField("f_observation_count")
    private Integer observationCount;

    @TableField("f_payload_bytes")
    private Long payloadBytes;

    @TableField("f_quality_score")
    private BigDecimal qualityScore;

    @TableField("f_quality_level")
    private String qualityLevel;

    @TableField("f_quality_reason")
    private String qualityReason;

    @TableField("f_risk_type")
    private String riskType;

    @TableField("f_risk_level")
    private String riskLevel;

    @TableField("f_next_action")
    private String nextAction;

    @TableField(value = "f_risk_evidence_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String riskEvidenceJson;

    @TableField("f_error_code")
    private String errorCode;

    @TableField("f_error_message")
    private String errorMessage;

    @TableField(value = "f_diagnostic_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String diagnosticJson;
}
