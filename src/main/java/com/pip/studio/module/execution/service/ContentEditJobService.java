package com.pip.studio.module.execution.service;

import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.module.content.service.ContentEditService;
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

/** 只领取编辑 Job，具体模型步骤和候选写入归 content Owner。 */
@Service
@Slf4j
public class ContentEditJobService implements JobQueueTaskHandler {
    /** 续租间隔，单位秒。 */
    private static final int HEARTBEAT_SECONDS = 30;
    /** 实例 Worker 身份，不作步骤幂等键。 */
    private static final String WORKER_PREFIX = "content-edit:";
    private final JobCenterService jobCenter;
    private final ContentEditService edits;
    private final TaskScheduler scheduler;
    private final String workerId = WORKER_PREFIX + UUID.randomUUID();

    public ContentEditJobService(JobCenterService jobCenter, ContentEditService edits,
            @Qualifier("jobLeaseHeartbeatScheduler") TaskScheduler scheduler) {
        this.jobCenter = jobCenter;
        this.edits = edits;
        this.scheduler = scheduler;
    }

    /** 编辑候选与作品生成候选使用不同队列类型。 */
    @Override
    public List<String> supportedTaskTypes() {
        return List.of(BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue());
    }

    /** Worker 只传真实租约；未收敛时等待原账本恢复，不重发模型。 */
    @Override
    public boolean handleQueuedJob(Long taskId) {
        var task = jobCenter.claimQueuedJobById(taskId, supportedTaskTypes(), workerId,
                "正在编辑选区", ContentEditService.JOB_TIMEOUT_SECONDS, true);
        if (task == null) return false;
        var lease = new JobExecutionLeaseDTO(task.getId(), task.getWorkspaceId(), task.getCommandId(),
                task.getUserId(), task.getAccountId(), task.getType(), task.getWorkerId(),
                task.getExecutionToken(), task.getTraceId());
        ScheduledFuture<?> heartbeat = null;
        try {
            Instant deadline = Instant.now().plusSeconds(task.getTimeoutSeconds() == null
                    ? ContentEditService.JOB_TIMEOUT_SECONDS : task.getTimeoutSeconds());
            heartbeat = scheduler.scheduleAtFixedRate(() -> renew(lease, deadline),
                    Instant.now().plusSeconds(HEARTBEAT_SECONDS), Duration.ofSeconds(HEARTBEAT_SECONDS));
            edits.execute(lease);
        } catch (Exception exception) {
            log.warn("编辑任务未收敛，jobId={}，等待原租约恢复", taskId);
        } finally {
            if (heartbeat != null) heartbeat.cancel(false);
        }
        return true;
    }

    private void renew(JobExecutionLeaseDTO lease, Instant deadline) {
        long remaining = Duration.between(Instant.now(), deadline).getSeconds();
        if (remaining <= 0) return;
        try {
            jobCenter.renewRunningJobLease(lease.jobId(), lease.workerId(), lease.executionToken(),
                    Math.toIntExact(remaining));
        } catch (Exception exception) {
            log.warn("编辑任务续租失败，jobId={}", lease.jobId());
        }
    }
}
