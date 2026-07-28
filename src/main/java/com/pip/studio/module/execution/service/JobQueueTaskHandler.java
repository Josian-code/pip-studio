package com.pip.studio.module.execution.service;

import java.util.List;

/**
 * Redis Job 队列任务处理器。Redis 消息只提供 Job ID，处理器必须回查数据库并抢占租约后再执行业务。
 */
public interface JobQueueTaskHandler {

    /**
     * 返回当前处理器支持的 Job 类型。
     *
     * @return Job 类型集合
     */
    List<String> supportedTaskTypes();

    /**
     * 按 Job ID 回查数据库、抢占租约并执行任务。
     *
     * @param taskId Job ID
     * @return 已成功抢占并进入执行时返回 true；任务不存在、类型不匹配或无法抢占时返回 false
     */
    boolean handleQueuedJob(Long taskId);
}
