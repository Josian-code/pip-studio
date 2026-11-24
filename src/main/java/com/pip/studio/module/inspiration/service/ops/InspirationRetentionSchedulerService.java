package com.pip.studio.module.inspiration.service.ops;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 灵感热点历史保留调度入口。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InspirationRetentionSchedulerService {

    /**
     * 保留清理任务固定执行间隔，单位毫秒。
     */
    private static final long CLEANUP_INTERVAL_MILLIS = 60L * 60L * 1000L;
    /**
     * 应用启动后首次执行保留清理的等待时间，单位毫秒。
     */
    private static final long CLEANUP_INITIAL_DELAY_MILLIS = 2L * 60L * 1000L;

    private final HotspotRetentionService retentionService;
    private final AuditLogService auditLogService;

    /**
     * 每小时执行一次保留维护。多实例互斥由 PostgreSQL 事务级 advisory lock 保证。
     */
    @Scheduled(
            scheduler = "inspirationMaintenanceScheduler",
            fixedDelay = CLEANUP_INTERVAL_MILLIS,
            initialDelay = CLEANUP_INITIAL_DELAY_MILLIS
    )
    public void cleanupExpiredHistory() {
        try {
            HotspotRetentionService.RetentionCleanupResult result = retentionService.cleanupDefault();
            if (!result.skipped()) {
                auditLogService.recordSystemMaintenanceAction(
                        "inspiration_retention",
                        "retention_cleanup",
                        "succeeded",
                        "200",
                        cleanupSummary(result)
                );
                log.info(
                        "Inspiration retention cleanup completed: observationPartitions={}, collectRecords={}, channelItems={}, hotspotItems={}.",
                        result.observationPartitionsDeleted(),
                        result.collectRecordDeleted(),
                        result.channelItemDeleted(),
                        result.publicItemDeleted()
                );
            }
        } catch (Exception ex) {
            ObjectNode summary = JsonPayloads.objectNode();
            summary.put("errorType", ex.getClass().getSimpleName());
            auditLogService.recordSystemMaintenanceAction(
                    "inspiration_retention",
                    "retention_cleanup",
                    "failed",
                    "retention_cleanup_failed",
                    summary
            );
            log.warn("Inspiration retention cleanup failed.", ex);
        }
    }

    private ObjectNode cleanupSummary(HotspotRetentionService.RetentionCleanupResult result) {
        ObjectNode summary = JsonPayloads.objectNode();
        summary.put("publicItemDeleted", result.publicItemDeleted());
        summary.put("channelItemDeleted", result.channelItemDeleted());
        summary.put("itemIndustryDeleted", result.itemIndustryDeleted());
        summary.put("observationPartitionsDeleted", result.observationPartitionsDeleted());
        summary.put("partitionMaintenanceDeferred", result.partitionMaintenanceDeferred());
        summary.put("collectRecordDeleted", result.collectRecordDeleted());
        summary.put("failureEvidenceObjectCount", result.failureEvidenceObjectCount());
        summary.put("totalDeleted", result.publicItemDeleted()
                + result.channelItemDeleted()
                + result.itemIndustryDeleted()
                + result.observationPartitionsDeleted()
                + result.collectRecordDeleted()
                + result.failureEvidenceObjectCount());
        return summary;
    }
}
