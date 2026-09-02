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

    @Schema(description = "渠道 ID")
    @TableField("f_channel_id")
    private Long channelId;

    @Schema(description = "Workspace 私有渠道采集所属 Workspace ID，系统渠道采集为空")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "关联 Job ID")
    @TableField("f_job_id")
    private Long jobId;

    @Schema(description = "本次 Job 领取令牌，终态和渠道 checkpoint 只能由相同令牌提交")
    @TableField("f_execution_token")
    private String executionToken;

    @Schema(description = "本次采集模式快照")
    @TableField("f_collect_mode")
    private String collectMode;

    @Schema(description = "本次 adapter code 快照")
    @TableField("f_adapter_code")
    private String adapterCode;

    @Schema(description = "本次认证模式快照")
    @TableField("f_auth_mode")
    private String authMode;

    @Schema(description = "渠道配置结构版本快照")
    @TableField("f_channel_config_schema_version")
    private String channelConfigSchemaVersion;

    @Schema(description = "渠道配置摘要快照")
    @TableField("f_channel_config_hash")
    private String channelConfigHash;

    @Schema(description = "本次实际使用的脱敏执行配置和七类 profile 完整快照")
    @TableField(value = "f_execution_snapshot_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String executionSnapshotJson;

    @Schema(description = "Git commit、release、数据集版本或外部导入版本")
    @TableField("f_source_revision")
    private String sourceRevision;

    @Schema(description = "执行前增量游标")
    @TableField(value = "f_input_checkpoint_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String inputCheckpointJson;

    @Schema(description = "执行成功后产生的增量游标")
    @TableField(value = "f_output_checkpoint_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String outputCheckpointJson;

    @Schema(description = "触发方式：schedule、manual、retry、first_follow")
    @TableField("f_trigger_type")
    private String triggerType;

    @Schema(description = "记录类型：collect、validate、import、backfill")
    @TableField("f_record_type")
    private String recordType;

    @Schema(description = "本次结果是否是可推进渠道完整快照指针的权威快照，成功空结果也可为 true")
    @TableField("f_snapshot_authoritative")
    private Boolean snapshotAuthoritative;

    @Schema(description = "执行阶段：fetching、parsing、persisting、finalizing、completed")
    @TableField("f_stage")
    private String stage;

    @Schema(description = "执行状态：running、succeeded、partial_failed、failed、skipped、timeout、canceled")
    @TableField("f_status")
    private String status;

    @Schema(description = "结束或跳过原因代码")
    @TableField("f_status_reason")
    private String statusReason;

    @Schema(description = "实际开始时间")
    @TableField("f_started_time")
    private LocalDateTime startedTime;

    @Schema(description = "实际完成时间")
    @TableField("f_finished_time")
    private LocalDateTime finishedTime;

    @Schema(description = "抓取条目数量")
    @TableField("f_fetched_count")
    private Integer fetchedCount;

    @Schema(description = "有效条目数量")
    @TableField("f_valid_count")
    private Integer validCount;

    @Schema(description = "校验不通过条目数量")
    @TableField("f_invalid_count")
    private Integer invalidCount;

    @Schema(description = "新增渠道事实数量")
    @TableField("f_inserted_count")
    private Integer insertedCount;

    @Schema(description = "更新渠道事实数量")
    @TableField("f_updated_count")
    private Integer updatedCount;

    @Schema(description = "重复命中且事实未变化数量")
    @TableField("f_unchanged_count")
    private Integer unchangedCount;

    @Schema(description = "成功关联到归一化热点的热榜渠道条目数量")
    @TableField("f_normalized_count")
    private Integer normalizedCount;

    @Schema(description = "单条处理失败数量")
    @TableField("f_failed_count")
    private Integer failedCount;

    @Schema(description = "跳过数量")
    @TableField("f_skipped_count")
    private Integer skippedCount;

    @Schema(description = "本次写入的命中和掉榜补点 observation 总数")
    @TableField("f_observation_count")
    private Integer observationCount;

    @Schema(description = "本次抓取或导入接收的原始载荷总字节数")
    @TableField("f_payload_bytes")
    private Long payloadBytes;

    @Schema(description = "本次数据质量分")
    @TableField("f_quality_score")
    private BigDecimal qualityScore;

    @Schema(description = "质量等级：unknown、excellent、stable、warning、risk、blocked")
    @TableField("f_quality_level")
    private String qualityLevel;

    @Schema(description = "质量评估原因")
    @TableField("f_quality_reason")
    private String qualityReason;

    @Schema(description = "本次主要风险类型")
    @TableField("f_risk_type")
    private String riskType;

    @Schema(description = "风险等级：normal、warning、risk、blocked")
    @TableField("f_risk_level")
    private String riskLevel;

    @Schema(description = "建议动作代码")
    @TableField("f_next_action")
    private String nextAction;

    @Schema(description = "风险证据摘要")
    @TableField(value = "f_risk_evidence_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String riskEvidenceJson;

    @Schema(description = "脱敏错误码")
    @TableField("f_error_code")
    private String errorCode;

    @Schema(description = "脱敏错误摘要")
    @TableField("f_error_message")
    private String errorMessage;

    @Schema(description = "诊断信息")
    @TableField(value = "f_diagnostic_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String diagnosticJson;
}
