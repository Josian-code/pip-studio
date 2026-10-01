package com.pip.studio.module.execution.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Worker 领取的执行身份，供业务 Owner 在写入前复核；不能由 HTTP 入参构造。
 *
 * @param jobId 任务 ID
 * @param workspaceId 空间 ID
 * @param commandId 原始 Command ID
 * @param operatorUserId 原始操作者 ID
 * @param accountId 明确账号 ID
 * @param jobType 已领取任务类型
 * @param workerId 租约持有人
 * @param executionToken 本次领取令牌，不是平台 Token
 * @param traceId 原始任务链路标识，来自持久化记录
 */
public record JobExecutionLeaseDTO(Long jobId, Long workspaceId, Long commandId, Long operatorUserId,
        Long accountId, String jobType, String workerId, @JsonIgnore String executionToken, String traceId) {
    @Override
    public String toString() {
        return "JobExecutionLeaseDTO[jobId=" + jobId + "]";
    }
}
