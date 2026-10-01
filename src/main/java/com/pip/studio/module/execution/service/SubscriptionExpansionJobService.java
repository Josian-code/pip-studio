package com.pip.studio.module.execution.service;

import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.inspiration.service.subscription.SubscriptionExpansionService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Service;

/** 热点/订阅托管方向任务处理器，只传递原领取身份，临时内容事实归 inspiration Owner。 */
@Service
@Slf4j
public class SubscriptionExpansionJobService implements JobQueueTaskHandler {
    /** 续租间隔，单位秒，不延长总执行预算。 */
    private static final int HEARTBEAT_SECONDS = 30;
    /** 多实例领取标识前缀，不作为业务幂等键。 */
    private static final String WORKER_PREFIX = "subscription-expansion:";
    private final JobCenterService jobCenter;
    private final SubscriptionExpansionService expansions;
    private final TaskScheduler scheduler;
    private final String workerId = WORKER_PREFIX + UUID.randomUUID();

    public SubscriptionExpansionJobService(JobCenterService jobCenter, SubscriptionExpansionService expansions,
            @Qualifier("jobLeaseHeartbeatScheduler") TaskScheduler scheduler) {
        this.jobCenter = jobCenter;
        this.expansions = expansions;
        this.scheduler = scheduler;
    }

    /** 仅领取已确认的托管发散任务，不消费旧热点任务。 */
    @Override
    public List<String> supportedTaskTypes() {
        return List.of(BudgetedGenerationTypeEnum.SUBSCRIPTION_EXPANSION.getValue(),
                BudgetedGenerationTypeEnum.HOTSPOT_EXPANSION.getValue());
    }

    /** 领取、有限续租并交给来源 Owner 执行；重复唤醒不会重复调用模型。 */
    @Override
    public boolean handleQueuedJob(Long taskId) {
        var task = jobCenter.claimQueuedJobById(taskId, supportedTaskTypes(), workerId,
                "正在生成灵感方向", SubscriptionExpansionService.JOB_TIMEOUT_SECONDS, true);
        if (task == null) return false;
        var lease = new JobExecutionLeaseDTO(task.getId(), task.getWorkspaceId(), task.getCommandId(),
                task.getUserId(), task.getAccountId(), task.getType(), task.getWorkerId(),
                task.getExecutionToken(), task.getTraceId());
        ScheduledFuture<?> heartbeat = null;
        try {
            Instant deadline = Instant.now().plusSeconds(task.getTimeoutSeconds() == null
                    ? SubscriptionExpansionService.JOB_TIMEOUT_SECONDS : task.getTimeoutSeconds());
            heartbeat = scheduler.scheduleAtFixedRate(() -> renew(lease, deadline),
                    Instant.now().plusSeconds(HEARTBEAT_SECONDS), Duration.ofSeconds(HEARTBEAT_SECONDS));
            expansions.execute(lease);
        } catch (Exception exception) {
            log.warn("订阅发散任务未收敛，jobId={}，等待原租约恢复", taskId);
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
            log.warn("订阅发散任务续租失败，jobId={}", lease.jobId());
        }
    }
}
