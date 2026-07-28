package com.pip.studio.module.execution.entity;

import com.pip.studio.common.entity.BaseEntity;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * Job 事实表实体，承载创作、发布和定时任务的可恢复执行状态。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_job")
@Schema(name = "TbJob", description = "Job 执行事实表")
public class TbJob extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "Command ID")
    @TableField("f_command_id")
    private Long commandId;

    @Schema(description = "父 Job ID")
    @TableField("f_parent_job_id")
    private Long parentJobId;

    @Schema(description = "Job 幂等键")
    @TableField("f_job_key")
    private String jobKey;

    @Schema(description = "追踪 ID")
    @TableField("f_trace_id")
    private String traceId;

    @Schema(description = "所属用户 ID")
    @TableField("f_user_id")
    private Long userId;

    @Schema(description = "所属公众号账号 ID")
    @TableField("f_account_id")
    private Long accountId;

    @Schema(description = "关联文章 ID")
    @TableField("f_article_id")
    private Long articleId;

    @Schema(description = "Job 类型")
    @TableField("f_type")
    private String type;

    @Schema(description = "Job 状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "Job 输入 JSON")
    @TableField("f_input_json")
    private String inputJson;

    @Schema(description = "Job 输出 JSON")
    @TableField("f_output_json")
    private String outputJson;

    @Schema(description = "Job 消息")
    @TableField("f_message")
    private String message;

    @Schema(description = "已尝试次数")
    @TableField("f_attempts")
    private Integer attempts;

    @Schema(description = "最大尝试次数")
    @TableField("f_max_attempts")
    private Integer maxAttempts;

    @Schema(description = "超时时间秒数")
    @TableField("f_timeout_seconds")
    private Integer timeoutSeconds;

    @Schema(description = "是否请求取消")
    @TableField("f_cancel_requested")
    private Boolean cancelRequested;

    @Schema(description = "请求取消时间")
    @TableField("f_cancel_requested_at")
    private String cancelRequestedAt;

    @Schema(description = "开始执行时间")
    @TableField("f_started_at")
    private String startedAt;

    @Schema(description = "完成时间")
    @TableField("f_finished_at")
    private String finishedAt;

    @Schema(description = "执行节点 ID")
    @TableField("f_worker_id")
    private String workerId;

    @Schema(description = "本次领取生成的执行令牌")
    @TableField("f_execution_token")
    private String executionToken;

    @Schema(description = "租约过期时间")
    @TableField("f_lease_expires_at")
    private String leaseExpiresAt;

    @Schema(description = "Job 租约持有者")
    @TableField("f_lease_owner")
    private String leaseOwner;

    @Schema(description = "Job 租约过期时间")
    @TableField("f_lease_expire_time")
    private String leaseExpireTime;

    @Schema(description = "Job 最后心跳时间")
    @TableField("f_last_heartbeat_time")
    private String lastHeartbeatTime;
}
