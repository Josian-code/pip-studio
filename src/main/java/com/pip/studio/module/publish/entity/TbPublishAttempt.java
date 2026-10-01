package com.pip.studio.module.publish.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 发布尝试表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_publish_attempt")
@Schema(name = "TbPublishAttempt", description = "发布尝试表")
public class TbPublishAttempt extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "发布包 ID")
    @TableField("f_publish_package_id")
    private Long publishPackageId;

    @Schema(description = "不可变发布包版本 ID")
    @TableField("f_package_version_id")
    private Long packageVersionId;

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

    @Schema(description = "跨批次平台占用 ID")
    @TableField("f_claim_id")
    private Long claimId;

    @Schema(description = "创建尝试时的 Claim 代次")
    @TableField("f_claim_version")
    private Long claimVersion;

    @Schema(description = "适配器标识")
    @TableField("f_adapter_key")
    private String adapterKey;

    @Schema(description = "实际发布 Worker 选择的执行器协议版本；旧 Attempt 或未找到执行器时为空")
    @TableField("f_adapter_version")
    private Integer adapterVersion;

    @Schema(description = "受限联调使用的资格 ID；普通发布与旧尝试为空")
    @TableField("f_test_grant_id")
    private Long testGrantId;

    @Schema(description = "最近一次外部发布副作用前资格复核的 UTC 时间；普通发布与旧尝试为空")
    @TableField("f_test_grant_effect_checked_at_utc")
    private LocalDateTime testGrantEffectCheckedAtUtc;

    @Schema(description = "动作类型")
    @TableField("f_action_type")
    private String actionType;

    @Schema(description = "当前协议步骤，例如 prepare/upload/submit/query")
    @TableField("f_step")
    private String step;

    @Schema(description = "目标级外部或本地幂等键")
    @TableField("f_idempotency_key")
    private String idempotencyKey;

    @Schema(description = "尝试状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "失败分类")
    @TableField("f_failure_category")
    private String failureCategory;

    @Schema(description = "错误码")
    @TableField("f_error_code")
    private String errorCode;

    @Schema(description = "错误说明")
    @TableField("f_error_message")
    private String errorMessage;

    @Schema(description = "请求 JSON")
    @TableField("f_request_json")
    private String requestJson;

    @Schema(description = "响应 JSON")
    @TableField("f_response_json")
    private String responseJson;

    @Schema(description = "外部引用 ID")
    @TableField("f_external_ref_id")
    private String externalRefId;

    @Schema(description = "开始时间")
    @TableField("f_started_time")
    private LocalDateTime startedTime;

    @Schema(description = "完成时间")
    @TableField("f_finished_time")
    private LocalDateTime finishedTime;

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
