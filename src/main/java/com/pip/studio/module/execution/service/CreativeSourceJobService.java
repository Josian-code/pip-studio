package com.pip.studio.module.execution.service;

import com.pip.studio.common.enums.ContentJobTypeEnum;
import com.pip.studio.module.content.service.CreativeSourceSnapshotService;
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

/** 现有 typed 队列的来源读取处理器；执行身份只能由已领取数据库行取得。 */
@Service
@Slf4j
public class CreativeSourceJobService implements JobQueueTaskHandler {
    /** 来源读取心跳间隔，单位秒。 */
    private static final int HEARTBEAT_SECONDS = 30;
    /** 多实例 Worker 名称前缀。 */
    private static final String WORKER_PREFIX = "creative-source:";
    private final JobCenterService jobCenterService;
    private final CreativeSourceSnapshotService sourceService;
    private final TaskScheduler heartbeatScheduler;
    private final String workerId = WORKER_PREFIX + UUID.randomUUID();

    public CreativeSourceJobService(JobCenterService jobCenterService, CreativeSourceSnapshotService sourceService,
            @Qualifier("jobLeaseHeartbeatScheduler") TaskScheduler heartbeatScheduler) {
        this.jobCenterService = jobCenterService;
        this.sourceService = sourceService;
        this.heartbeatScheduler = heartbeatScheduler;
    }

    /** 仅注册已经实现的来源读取任务，不注册未完成的生成类型。 */
    @Override
    public List<String> supportedTaskTypes() {
        return List.of(ContentJobTypeEnum.SOURCE_RESOLVE.getValue());
    }

    /**
     * 认领并交给内容 Owner 读取，任务最长心跳时间有界。
     *
     * @param taskId Redis 提供的定位 ID
     * @return 成功认领则为 true，重复唤醒为 false
     */
    @Override
    public boolean handleQueuedJob(Long taskId) {
        var task = jobCenterService.claimQueuedJobById(taskId, supportedTaskTypes(), workerId,
                "正在读取创作资料", JobService.SOURCE_JOB_TIMEOUT_SECONDS, true);
        if (task == null) {
            return false;
        }
        var lease = new JobExecutionLeaseDTO(task.getId(), task.getWorkspaceId(), task.getCommandId(),
                task.getUserId(), task.getAccountId(), task.getType(), task.getWorkerId(), task.getExecutionToken(), task.getTraceId());
        ScheduledFuture<?> heartbeat = null;
        try {
            Instant deadline = Instant.now().plusSeconds(JobService.SOURCE_JOB_TIMEOUT_SECONDS);
            heartbeat = heartbeatScheduler.scheduleAtFixedRate(() -> renew(lease, deadline),
                    Instant.now().plusSeconds(HEARTBEAT_SECONDS), Duration.ofSeconds(HEARTBEAT_SECONDS));
            sourceService.execute(lease);
        } catch (Exception exception) {
            log.warn("来源任务执行未收敛，jobId={}，等待租约恢复", taskId);
        } finally {
            if (heartbeat != null) {
                heartbeat.cancel(false);
            }
        }
        return true;
    }

    private void renew(JobExecutionLeaseDTO lease, Instant deadline) {
        long remainingSeconds = Duration.between(Instant.now(), deadline).getSeconds();
        if (remainingSeconds <= 0) {
            return;
        }
        try {
            if (!jobCenterService.renewRunningJobLease(lease.jobId(), lease.workerId(), lease.executionToken(),
                    Math.toIntExact(remainingSeconds))) {
                log.warn("来源任务续租被拒绝，jobId={}", lease.jobId());
            }
        } catch (Exception exception) {
            log.warn("来源任务续租失败，jobId={}", lease.jobId());
        }
    }
}
