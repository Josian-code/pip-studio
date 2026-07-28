package com.pip.studio.module.execution.model.dto;

/**
 * 跨模块使用的 Job 引用快照。
 *
 * @param jobId       Job ID
 * @param workspaceId 所属工作空间 ID
 * @param commandId   Command ID
 * @param parentJobId 父 Job ID
 * @param jobKey      Job 幂等键
 * @param traceId     链路追踪 ID
 * @param userId      操作者用户 ID
 * @param accountId   平台账号 ID
 * @param articleId   关联文章 ID
 * @param type        Job 类型
 * @param status      Job 状态
 * @param inputJson   Job 输入 JSON
 * @param outputJson  Job 输出 JSON
 * @param message     Job 当前消息
 * @param leaseOwner  租约持有人
 * @param leaseExpiresAt 租约过期时间
 * @param leaseExpireTime 兼容租约过期时间
 */
public record JobRefDTO(
        Long jobId,
        Long workspaceId,
        Long commandId,
        Long parentJobId,
        String jobKey,
        String traceId,
        Long userId,
        Long accountId,
        Long articleId,
        String type,
        String status,
        String inputJson,
        String outputJson,
        String message,
        Integer attempts,
        Integer maxAttempts,
        Integer timeoutSeconds,
        Boolean cancelRequested,
        String startedAt,
        String finishedAt,
        String workerId,
        String leaseOwner,
        String leaseExpiresAt,
        String leaseExpireTime
) {

    /**
     * 兼容旧调用方的完整 Job 引用构造器。
     *
     * @param jobId          Job ID
     * @param workspaceId    工作空间 ID
     * @param commandId      Command ID
     * @param parentJobId    父 Job ID
     * @param jobKey         Job 幂等键
     * @param traceId        链路追踪 ID
     * @param userId         操作者用户 ID
     * @param accountId      平台账号 ID
     * @param articleId      关联文章 ID
     * @param type           Job 类型
     * @param status         Job 状态
     * @param inputJson      输入 JSON
     * @param outputJson     输出 JSON
     * @param message        当前消息
     * @param attempts       尝试次数
     * @param maxAttempts    最大尝试次数
     * @param timeoutSeconds 超时秒数
     * @param cancelRequested 是否请求取消
     * @param startedAt      开始时间
     * @param finishedAt     完成时间
     * @param workerId       Worker ID
     */
    public JobRefDTO(
            Long jobId,
            Long workspaceId,
            Long commandId,
            Long parentJobId,
            String jobKey,
            String traceId,
            Long userId,
            Long accountId,
            Long articleId,
            String type,
            String status,
            String inputJson,
            String outputJson,
            String message,
            Integer attempts,
            Integer maxAttempts,
            Integer timeoutSeconds,
            Boolean cancelRequested,
            String startedAt,
            String finishedAt,
            String workerId
    ) {
        this(
                jobId,
                workspaceId,
                commandId,
                parentJobId,
                jobKey,
                traceId,
                userId,
                accountId,
                articleId,
                type,
                status,
                inputJson,
                outputJson,
                message,
                attempts,
                maxAttempts,
                timeoutSeconds,
                cancelRequested,
                startedAt,
                finishedAt,
                workerId,
                null,
                null,
                null
        );
    }

    /**
     * 兼容旧调用方的 Job 引用构造器。
     *
     * @param jobId       Job ID
     * @param workspaceId 工作空间 ID
     * @param commandId   Command ID
     * @param userId      操作者用户 ID
     * @param accountId   平台账号 ID
     * @param inputJson   输入 JSON
     */
    public JobRefDTO(Long jobId, Long workspaceId, Long commandId, Long userId, Long accountId, String inputJson) {
        this(
                jobId,
                workspaceId,
                commandId,
                null,
                "",
                "",
                userId,
                accountId,
                null,
                "",
                "",
                inputJson,
                "{}",
                "",
                0,
                0,
                0,
                false,
                null,
                null,
                null,
                null,
                null,
                null
        );
    }

    public Long getId() {
        return jobId;
    }

    public Long getWorkspaceId() {
        return workspaceId;
    }

    public Long getCommandId() {
        return commandId;
    }

    public Long getParentJobId() {
        return parentJobId;
    }

    public String getJobKey() {
        return jobKey;
    }

    public String getTraceId() {
        return traceId;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getAccountId() {
        return accountId;
    }

    public Long getArticleId() {
        return articleId;
    }

    public String getType() {
        return type;
    }

    public String getStatus() {
        return status;
    }

    public String getInputJson() {
        return inputJson;
    }

    public String getOutputJson() {
        return outputJson;
    }

    public String getMessage() {
        return message;
    }

    public Boolean getCancelRequested() {
        return cancelRequested;
    }

    public String getWorkerId() {
        return workerId;
    }

    public String getLeaseOwner() {
        return leaseOwner;
    }

    public String getLeaseExpiresAt() {
        return leaseExpiresAt;
    }

    public String getLeaseExpireTime() {
        return leaseExpireTime;
    }
}
