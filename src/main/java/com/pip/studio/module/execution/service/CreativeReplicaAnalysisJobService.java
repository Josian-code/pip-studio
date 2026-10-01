package com.pip.studio.module.execution.service;

import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.module.content.service.CreativeReplicaAnalysisService;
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

/** 单次复刻结构分析的队列处理器，实际模型与候选事实归 content Owner。 */
@Service
@Slf4j
public class CreativeReplicaAnalysisJobService implements JobQueueTaskHandler {
    /** 有界租约的续租间隔，单位秒。 */
    private static final int HEARTBEAT_SECONDS = 30;
    /** 实例级领取者标识，不作为收费步骤幂等键。 */
    private static final String WORKER_PREFIX = "creative-replica-analysis:";
    private final JobCenterService jobCenter;
    private final CreativeReplicaAnalysisService analyses;
    private final TaskScheduler scheduler;
    private final String workerId = WORKER_PREFIX + UUID.randomUUID();

    public CreativeReplicaAnalysisJobService(JobCenterService jobCenter, CreativeReplicaAnalysisService analyses,
            @Qualifier("jobLeaseHeartbeatScheduler") TaskScheduler scheduler) {
        this.jobCenter = jobCenter;
        this.analyses = analyses;
        this.scheduler = scheduler;
    }

    /** 分析不属于图文/图片作品候选，使用独立 Job 类型。 */
    @Override
    public List<String> supportedTaskTypes() {
        return List.of(BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue());
    }

    /** 只转发数据库领取身份；丢失租约等待原任务恢复，不创建第二次模型请求。 */
    @Override
    public boolean handleQueuedJob(Long taskId) {
        var task = jobCenter.claimQueuedJobById(taskId, supportedTaskTypes(), workerId,
                "正在分析创作方法", CreativeReplicaAnalysisService.JOB_TIMEOUT_SECONDS, true);
        if (task == null) return false;
        var lease = new JobExecutionLeaseDTO(task.getId(), task.getWorkspaceId(), task.getCommandId(),
                task.getUserId(), task.getAccountId(), task.getType(), task.getWorkerId(),
                task.getExecutionToken(), task.getTraceId());
        ScheduledFuture<?> heartbeat = null;
        try {
            Instant deadline = Instant.now().plusSeconds(task.getTimeoutSeconds() == null
                    ? CreativeReplicaAnalysisService.JOB_TIMEOUT_SECONDS : task.getTimeoutSeconds());
            heartbeat = scheduler.scheduleAtFixedRate(() -> renew(lease, deadline),
                    Instant.now().plusSeconds(HEARTBEAT_SECONDS), Duration.ofSeconds(HEARTBEAT_SECONDS));
            analyses.execute(lease);
        } catch (Exception exception) {
            log.warn("复刻分析任务未收敛，jobId={}，等待原租约恢复", taskId);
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
            log.warn("复刻分析任务续租失败，jobId={}", lease.jobId());
        }
    }
}
