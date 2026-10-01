package com.pip.studio.module.execution.service;

import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.module.content.service.ContentImageEditService;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Service;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;

/** 专用单图Worker，沿原JobCenter领取和心跳，不交整稿策略消费。 */
@Service
@Slf4j
public class ContentImageEditJobService implements JobQueueTaskHandler {
    /** 与现有文本Worker相同的续租间隔，单位秒。 */
    private static final int HEARTBEAT_SECONDS = 30;
    private final JobCenterService center;
    private final ContentImageEditService edits;
    private final TaskScheduler scheduler;
    /** 实例Worker身份不作业务请求或收费步骤键。 */
    private final String workerId = "content-image-edit:" + UUID.randomUUID();

    public ContentImageEditJobService(JobCenterService center, ContentImageEditService edits,
            @Qualifier("jobLeaseHeartbeatScheduler") TaskScheduler scheduler) {
        this.center = center;
        this.edits = edits;
        this.scheduler = scheduler;
    }

    @Override
    public List<String> supportedTaskTypes() {
        return List.of(BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue());
    }

    /** 原任务只有一次收费步骤派发；重复消息未领到租约直接退出。 */
    @Override
    public boolean handleQueuedJob(Long taskId) {
        var task = center.claimQueuedJobById(taskId, supportedTaskTypes(), workerId,
                "正在生成单图编辑候选", ContentImageEditService.JOB_TIMEOUT_SECONDS, true);
        if (task == null) return false;
        var lease = new JobExecutionLeaseDTO(task.getId(), task.getWorkspaceId(), task.getCommandId(), task.getUserId(),
                task.getAccountId(), task.getType(), task.getWorkerId(), task.getExecutionToken(), task.getTraceId());
        ScheduledFuture<?> heartbeat = null;
        try {
            var deadline = Instant.now().plusSeconds(task.getTimeoutSeconds() == null
                    ? ContentImageEditService.JOB_TIMEOUT_SECONDS : task.getTimeoutSeconds());
            heartbeat = scheduler.scheduleAtFixedRate(() -> renew(lease, deadline), Instant.now().plusSeconds(HEARTBEAT_SECONDS),
                    Duration.ofSeconds(HEARTBEAT_SECONDS));
            edits.execute(lease);
        } catch (Exception exception) {
            log.warn("单图编辑任务未收敛，jobId={}，等待原账本恢复", taskId);
        } finally {
            if (heartbeat != null) heartbeat.cancel(false);
        }
        return true;
    }

    private void renew(JobExecutionLeaseDTO lease, Instant deadline) {
        long remaining = Duration.between(Instant.now(), deadline).getSeconds();
        if (remaining <= 0) return;
        try {
            center.renewRunningJobLease(lease.jobId(), lease.workerId(), lease.executionToken(), Math.toIntExact(remaining));
        } catch (Exception exception) {
            log.warn("单图编辑续租未成功，jobId={}", lease.jobId());
        }
    }
}
