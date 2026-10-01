package com.pip.studio.module.execution.model.dto;

/** execution 向发布结果查询提供的最小任务事实，不暴露任务输入、输出、租约或错误原文。 */
public record PublishTargetJobSummaryDTO(
        Long jobId, Long accountId, Long commandId, String jobKey, String status) {
}
