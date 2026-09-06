package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.enums.HotspotCollectTriggerTypeEnum;
import com.pip.studio.common.telemetry.HotspotCollectionTelemetry;
import com.pip.studio.module.inspiration.model.vo.HotspotRefreshVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 全球热点来源扫描调度服务，负责高频扫描并提交到期的单来源采集 Job。
 */
@Service
public class HotspotGlobalRefreshSchedulerService {

    /**
     * 到期渠道扫描固定延迟，单位毫秒。
     */
    private static final long SCHEDULER_SCAN_DELAY_MILLIS = 2_000L;
    /**
     * 应用启动后首次扫描延迟，单位毫秒。
     */
    private static final long SCHEDULER_INITIAL_DELAY_MILLIS = 10_000L;
    /**
     * 定时来源扫描 trace 前缀。
     */
    private static final String TRACE_PREFIX = "scheduled-source-scanner:";

    private final HotspotRefreshOrchestrationService hotspotRefreshOrchestrationService;
    private final AtomicBoolean dispatching = new AtomicBoolean(false);
    private final AtomicLong lastDispatchedWindow = new AtomicLong(Long.MIN_VALUE);
    private HotspotCollectionTelemetry telemetry;
    private com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService configService;

    /** 注入当前采集开关和扫描周期，调度线程自身仍按固定短周期唤醒。 */
    @Autowired
    public void setConfigService(com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService service) {
        this.configService = service;
    }

    public HotspotGlobalRefreshSchedulerService(
            HotspotRefreshOrchestrationService hotspotRefreshOrchestrationService
    ) {
        this.hotspotRefreshOrchestrationService = hotspotRefreshOrchestrationService;
    }

    @Autowired(required = false)
    public void setTelemetry(HotspotCollectionTelemetry telemetry) {
        this.telemetry = telemetry;
    }

    /**
     * 按固定周期扫描并提交到期渠道 Job。该方法只提交渠道级 Command 和 Job，不直接采集数据。
     */
    @Scheduled(
            fixedDelay = SCHEDULER_SCAN_DELAY_MILLIS,
            initialDelay = SCHEDULER_INITIAL_DELAY_MILLIS
    )
    public void dispatchScheduledRefresh() {
        dispatchDueRefresh(Instant.now());
    }

    /**
     * 按指定 UTC 时间扫描到期来源。同一时间窗在单个 JVM 内只扫描一次，多实例幂等由来源级 Command/Job key 兜底。
     *
     * @param referenceUtc UTC 参考时间
     * @return 扫描成功时返回来源任务提交汇总；未到期、禁用或已有同窗任务时返回 null
     */
    public HotspotRefreshVO dispatchDueRefresh(Instant referenceUtc) {
        if (referenceUtc == null || !dispatching.compareAndSet(false, true)) {
            return null;
        }
        try {
            var policy = configService == null
                    ? com.pip.studio.module.inspiration.service.ops.InspirationConfigPolicy.effective("collection", null)
                    : configService.effectiveConfig("collection");
            if (!policy.path("scheduledEnabled").asBoolean()) return null;
            long window = referenceUtc.getEpochSecond();
            long previous = lastDispatchedWindow.get();
            if (previous != Long.MIN_VALUE && window - previous < policy.path("scanIntervalSeconds").asInt()) {
                return null;
            }
            WorkspaceRequestContext context = refreshContext(window / (SCHEDULER_SCAN_DELAY_MILLIS / 1000));
            HotspotRefreshVO result = telemetry == null
                    ? hotspotRefreshOrchestrationService.submitDueSourceRefreshJobs(context)
                    : telemetry.observe(
                            HotspotCollectionTelemetry.SCHEDULE,
                            "unknown",
                            HotspotCollectTriggerTypeEnum.SCHEDULE.getValue(),
                            () -> hotspotRefreshOrchestrationService.submitDueSourceRefreshJobs(context)
                    );
            markWindowDispatched(lastDispatchedWindow, window);
            return result;
        } finally {
            dispatching.set(false);
        }
    }

    private void markWindowDispatched(AtomicLong dispatchedWindow, long refreshWindow) {
        long lastWindow = dispatchedWindow.get();
        while (refreshWindow > lastWindow) {
            if (dispatchedWindow.compareAndSet(lastWindow, refreshWindow)) {
                return;
            }
            lastWindow = dispatchedWindow.get();
        }
    }

    private WorkspaceRequestContext refreshContext(long refreshWindow) {
        return WorkspaceRequestContext.builder()
                .workspaceId(BasicConstant.SYSTEM_WORKSPACE_ID)
                .operatorUserId(BasicConstant.SYSTEM_PRINCIPAL_USER_ID)
                .memberRole(WorkspaceService.ROLE_OWNER)
                .requestSource(HotspotCollectTriggerTypeEnum.SCHEDULE.getValue())
                .traceId(TRACE_PREFIX + refreshWindow)
                .build();
    }
}
