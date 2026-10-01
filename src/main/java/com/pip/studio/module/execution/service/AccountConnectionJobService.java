package com.pip.studio.module.execution.service;

import com.pip.studio.common.enums.AccountJobTypeEnum;
import com.pip.studio.module.account.service.AccountConnectionService;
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

/** 账号任务的队列适配，只负责领取/心跳；连接状态和协议编排仍归 account Owner。 */
@Service
@Slf4j
public class AccountConnectionJobService implements JobQueueTaskHandler {
    /** 心跳间隔，单位秒；复用已有独立心跳调度器。 */
    private static final int HEARTBEAT_INTERVAL_SECONDS = 30;
    /** 本执行实例标识前缀，随机后缀保证多实例领取可区分。 */
    private static final String WORKER_PREFIX = "account-connection:";

    private final JobCenterService jobCenterService;
    private final AccountConnectionService connectionService;
    private final TaskScheduler heartbeatScheduler;
    private final String workerId = WORKER_PREFIX + UUID.randomUUID();

    public AccountConnectionJobService(JobCenterService jobCenterService, AccountConnectionService connectionService,
            @Qualifier("jobLeaseHeartbeatScheduler") TaskScheduler heartbeatScheduler) {
        this.jobCenterService = jobCenterService;
        this.connectionService = connectionService;
        this.heartbeatScheduler = heartbeatScheduler;
    }

    /** 返回已实现的账号任务类型，供既有 Redis 队列注册，不按平台复制队列流程。 */
    @Override
    public List<String> supportedTaskTypes() {
        return List.of(AccountJobTypeEnum.CONNECTION.getValue());
    }

    /**
     * 回查并领取一个排队任务，租约身份只从数据库领取结果构造。
     *
     * @param taskId Redis 传递的任务定位 ID，不含账号秘密或用户填写的执行身份
     * @return 已领取并交给 Owner 时为 true，重复唤醒或取消后为 false
     */
    @Override
    public boolean handleQueuedJob(Long taskId) {
        var task = jobCenterService.claimQueuedJobById(taskId, supportedTaskTypes(), workerId,
                "正在检查账号连接", AccountConnectionService.JOB_TIMEOUT_SECONDS, true);
        if (task == null) {
            return false;
        }
        var lease = new JobExecutionLeaseDTO(task.getId(), task.getWorkspaceId(), task.getCommandId(),
                task.getUserId(), task.getAccountId(), task.getType(), task.getWorkerId(), task.getExecutionToken(), task.getTraceId());
        ScheduledFuture<?> heartbeat = null;
        try {
            Instant deadline = Instant.now().plusSeconds(AccountConnectionService.JOB_TIMEOUT_SECONDS);
            heartbeat = heartbeatScheduler.scheduleAtFixedRate(() -> renew(lease, deadline),
                    Instant.now().plusSeconds(HEARTBEAT_INTERVAL_SECONDS), Duration.ofSeconds(HEARTBEAT_INTERVAL_SECONDS));
            connectionService.executeJob(lease);
        } catch (Exception exception) {
            // 不打印异常正文或执行令牌；崩溃由数据库租约恢复，不能绕过 Owner 强行成功。
            log.warn("账号连接任务执行未收敛，jobId={}，等待租约恢复", task.getId());
        } finally {
            if (heartbeat != null) {
                heartbeat.cancel(false);
            }
        }
        return true;
    }

    private void renew(JobExecutionLeaseDTO lease, Instant deadline) {
        if (!Instant.now().isBefore(deadline)) {
            return;
        }
        try {
            if (!jobCenterService.renewRunningJobLease(lease.jobId(), lease.workerId(), lease.executionToken(),
                    AccountConnectionService.JOB_TIMEOUT_SECONDS)) {
                log.warn("账号连接任务续租被拒绝，jobId={}", lease.jobId());
            }
        } catch (Exception exception) {
            log.warn("账号连接任务续租失败，jobId={}", lease.jobId());
        }
    }
}
