package com.pip.studio.module.execution.service;

import com.pip.studio.common.enums.PublishCommandTypeEnum;
import com.pip.studio.common.enums.PublishJobTypeEnum;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.execution.mapper.TbCommandRequestMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** 已终结发布任务的 Command 收敛通知；数据库事实由原 Owner 在短事务内复核。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PublishCommandSettlementRecoveryService {
    /** 每轮最多复查的原确认命令数，游标仅控制扫描进度，不承载业务事实。 */
    private static final int BATCH_LIMIT = 100;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final TbCommandRequestMapper commands;
    private final JobService jobs;
    private long afterId;

    /**
     * 补偿 Attempt/Claim 已提交、计划聚合或 Command 收尾失败后 Job 已终结的窗口。
     * 多实例允许重复扫描；计划与命令 Owner 锁负责并发幂等。
     */
    @Scheduled(fixedDelayString = "${pip-studio.queue.publish-settlement-scan-interval-ms:300000}")
    public void recoverSettledPublishCommands() {
        if (!running.compareAndSet(false, true)) return;
        try {
            List<TbCommandRequest> candidates = commands.listUnsettledPublishCommands(
                    PublishCommandTypeEnum.PLAN_EXECUTE.getValue(),
                    PublishJobTypeEnum.PLAN_TARGET_DELIVER.getValue(), afterId, BATCH_LIMIT);
            if (candidates.isEmpty() && afterId != 0) {
                afterId = 0;
                candidates = commands.listUnsettledPublishCommands(
                        PublishCommandTypeEnum.PLAN_EXECUTE.getValue(),
                        PublishJobTypeEnum.PLAN_TARGET_DELIVER.getValue(), afterId, BATCH_LIMIT);
            }
            for (var candidate : candidates) {
                afterId = candidate.getId();
                try {
                    jobs.settleOrphanedPublishCommand(candidate.getWorkspaceId(), candidate.getId());
                } catch (Exception exception) {
                    log.warn("发布命令聚合恢复未提交，commandId={}，保留原事实等待后续核对", candidate.getId());
                }
            }
            if (candidates.size() < BATCH_LIMIT) afterId = 0;
        } finally {
            running.set(false);
        }
    }
}
