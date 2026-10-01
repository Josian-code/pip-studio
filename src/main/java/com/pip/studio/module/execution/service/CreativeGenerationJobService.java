package com.pip.studio.module.execution.service;

import com.pip.studio.module.content.service.CreativeGenerationService;
import com.pip.studio.module.content.service.production.ContentProductionRegistry;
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

/** typed 队列的中立图文/图片处理器；仅传递数据库领取身份，生成事实归 content。 */
@Service
@Slf4j
public class CreativeGenerationJobService implements JobQueueTaskHandler {
    /** 生成任务续租间隔，单位秒。 */
    private static final int HEARTBEAT_SECONDS = 30;
    /** 多实例 Worker 身份前缀，不充当持久化幂等键。 */
    private static final String WORKER_PREFIX = "creative-generation:";

    private final JobCenterService jobCenterService;
    private final CreativeGenerationService generationService;
    private final ContentProductionRegistry productionRegistry;
    private final TaskScheduler heartbeatScheduler;
    private final String workerId = WORKER_PREFIX + UUID.randomUUID();

    public CreativeGenerationJobService(JobCenterService jobCenterService, CreativeGenerationService generationService,
            ContentProductionRegistry productionRegistry,
            @Qualifier("jobLeaseHeartbeatScheduler") TaskScheduler heartbeatScheduler) {
        this.jobCenterService = jobCenterService;
        this.generationService = generationService;
        this.productionRegistry = productionRegistry;
        this.heartbeatScheduler = heartbeatScheduler;
    }

    /** 图文与图片共享领取、续租和内容 Owner；视频音频仍未接入。 */
    @Override
    public List<String> supportedTaskTypes() {
        return productionRegistry.jobTypes();
    }

    /**
     * 领取已确认任务并调用内容 Owner，心跳不得延长到总执行预算之外。
     *
     * @param taskId 队列定位 ID，不信任队列中的正文或权限
     * @return 成功领取为 true；重复唤醒或已领取为 false
     */
    @Override
    public boolean handleQueuedJob(Long taskId) {
        var task = jobCenterService.claimQueuedJobById(taskId, supportedTaskTypes(), workerId,
                "正在生成内容候选", CreativeGenerationService.JOB_TIMEOUT_SECONDS, true);
        if (task == null) {
            return false;
        }
        var lease = new JobExecutionLeaseDTO(task.getId(), task.getWorkspaceId(), task.getCommandId(),
                task.getUserId(), task.getAccountId(), task.getType(), task.getWorkerId(), task.getExecutionToken(), task.getTraceId());
        ScheduledFuture<?> heartbeat = null;
        try {
            int timeout = task.getTimeoutSeconds() == null ? CreativeGenerationService.JOB_TIMEOUT_SECONDS
                    : task.getTimeoutSeconds();
            Instant deadline = Instant.now().plusSeconds(timeout);
            heartbeat = heartbeatScheduler.scheduleAtFixedRate(() -> renew(lease, deadline),
                    Instant.now().plusSeconds(HEARTBEAT_SECONDS), Duration.ofSeconds(HEARTBEAT_SECONDS));
            generationService.execute(lease);
        } catch (Exception exception) {
            log.warn("生成任务执行未收敛，jobId={}，等待租约恢复", taskId);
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
                log.warn("生成任务续租被拒绝，jobId={}", lease.jobId());
            }
        } catch (Exception exception) {
            log.warn("生成任务续租失败，jobId={}", lease.jobId());
        }
    }
}
