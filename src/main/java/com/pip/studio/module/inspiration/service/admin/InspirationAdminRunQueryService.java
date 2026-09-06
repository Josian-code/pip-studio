package com.pip.studio.module.inspiration.service.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.model.dto.AuditLogQueryDTO;
import com.pip.studio.module.audit.model.dto.AuditLogSummaryDTO;
import com.pip.studio.module.audit.service.AuditLogQueryService;
import com.pip.studio.module.inspiration.mapper.InspirationNewsAdminMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminObservationRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminRunRow;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminAuditVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminObservationVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminRunEvidenceVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminRunVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 查询灵感后台采集批次、批次观测、失败证据与审计记录。
 */
@Service
@RequiredArgsConstructor
public class InspirationAdminRunQueryService {

    private static final int DEFAULT_LIMIT = 30;
    private static final int MAX_LIMIT = 100;

    private final InspirationNewsAdminMapper adminMapper;
    private final AuditLogQueryService auditLogQueryService;
    private final InspirationAdminCatalogQueryService catalogQueryService;
    private final Clock clock;

    public PageResponseVO<InspirationAdminRunVO> listRuns(
            String platformKey,
            Long channelId,
            Long jobId,
            String status,
            String triggerType,
            LocalDateTime startedFrom,
            LocalDateTime startedTo,
            Integer limit,
            Integer offset
    ) {
        validateTimeRange(startedFrom, startedTo);
        if (channelId != null) {
            catalogQueryService.getChannel(channelId);
        }
        int safeLimit = normalizeLimit(limit);
        int safeOffset = normalizeOffset(offset);
        List<InspirationAdminRunVO> records = safeList(adminMapper.listRuns(
                        clean(platformKey), channelId, jobId, clean(status), clean(triggerType), startedFrom, startedTo,
                        safeLimit, safeOffset
                )).stream()
                .map(this::toRun)
                .toList();
        long total = safeLong(adminMapper.countRuns(
                clean(platformKey), channelId, jobId, clean(status), clean(triggerType), startedFrom, startedTo
        ));
        return new PageResponseVO<>(records, total);
    }

    public InspirationAdminRunVO getRun(Long recordId) {
        requirePositive(recordId);
        InspirationAdminRunRow row = adminMapper.selectRun(recordId);
        if (row == null) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        return toRun(row);
    }

    public PageResponseVO<InspirationAdminObservationVO> listRunItems(
            Long recordId,
            String keyword,
            Boolean hitInRecord,
            Integer limit,
            Integer offset
    ) {
        getRun(recordId);
        int safeLimit = normalizeLimit(limit);
        int safeOffset = normalizeOffset(offset);
        List<InspirationAdminObservationVO> records = safeList(adminMapper.listRunItems(
                        recordId, clean(keyword), hitInRecord, safeLimit, safeOffset
                )).stream()
                .map(this::toObservation)
                .toList();
        long total = safeLong(adminMapper.countRunItems(recordId, clean(keyword), hitInRecord));
        return new PageResponseVO<>(records, total);
    }

    public InspirationAdminRunEvidenceVO getRunEvidence(Long recordId) {
        requirePositive(recordId);
        InspirationAdminRunRow row = adminMapper.selectRun(recordId);
        if (row == null) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        JsonNode diagnostic = JsonPayloads.parseJson(row.getDiagnosticJson());
        JsonNode evidence = diagnostic == null ? null : diagnostic.path("failureEvidence");
        String storageKey = evidence == null ? "" : clean(evidence.path("storageKey").asText(""));
        LocalDateTime expiresTime = evidence == null
                ? null
                : parseInstantTime(evidence.path("expiresAt").asText(""));
        boolean available = !storageKey.isBlank()
                && expiresTime != null
                && expiresTime.isAfter(utcNow());
        return InspirationAdminRunEvidenceVO.builder()
                .recordId(recordId)
                .available(available)
                .contentType(evidence == null ? "" : clean(evidence.path("contentType").asText("")))
                .sizeBytes(evidence == null ? 0L : Math.max(0L, evidence.path("sizeBytes").asLong(0L)))
                .payloadHash(evidence == null ? "" : clean(evidence.path("payloadHash").asText("")))
                .expiresTime(expiresTime)
                .unavailableReasonCode(available
                        ? "none"
                        : storageKey.isBlank() ? "evidence_not_recorded" : "evidence_expired")
                .diagnosticSummary(jsonSummary(row.getDiagnosticJson()))
                .build();
    }

    public PageResponseVO<InspirationAdminAuditVO> listAuditLogs(
            String resourceType,
            Long resourceId,
            String action,
            String result,
            LocalDateTime createdFrom,
            LocalDateTime createdTo,
            Integer limit,
            Integer offset
    ) {
        validateTimeRange(createdFrom, createdTo);
        PageResponseVO<AuditLogSummaryDTO> page = auditLogQueryService.listSystemAuditLogs(
                AuditLogQueryDTO.builder()
                        .resourceType(clean(resourceType))
                        .resourceId(resourceId)
                        .action(clean(action))
                        .result(clean(result))
                        .createdFrom(createdFrom)
                        .createdTo(createdTo)
                        .limit(normalizeLimit(limit))
                        .offset(normalizeOffset(offset))
                        .build()
        );
        List<InspirationAdminAuditVO> records = safeList(page.getRecords()).stream()
                .map(this::toAudit)
                .toList();
        return new PageResponseVO<>(records, safeLong(page.getTotalCount()));
    }

    private InspirationAdminRunVO toRun(InspirationAdminRunRow row) {
        return InspirationAdminRunVO.builder()
                .recordId(row.getRecordId())
                .channelId(row.getChannelId())
                .channelKey(clean(row.getChannelKey()))
                .channelName(clean(row.getChannelName()))
                .platformId(row.getPlatformId())
                .platformKey(clean(row.getPlatformKey()))
                .platformName(clean(row.getPlatformName()))
                .workspaceId(row.getWorkspaceId())
                .jobId(row.getJobId())
                .triggerType(clean(row.getTriggerType()))
                .recordType(clean(row.getRecordType()))
                .collectMode(clean(row.getCollectMode()))
                .adapterCode(clean(row.getAdapterCode()))
                .stage(clean(row.getStage()))
                .status(clean(row.getStatus()))
                .statusReason(clean(row.getStatusReason()))
                .snapshotAuthoritative(row.getSnapshotAuthoritative())
                .startedTime(row.getStartedTime())
                .finishedTime(row.getFinishedTime())
                .latencyMillis(latencyMillis(row.getStartedTime(), row.getFinishedTime()))
                .fetchedCount(row.getFetchedCount())
                .validCount(row.getValidCount())
                .invalidCount(row.getInvalidCount())
                .insertedCount(row.getInsertedCount())
                .updatedCount(row.getUpdatedCount())
                .unchangedCount(row.getUnchangedCount())
                .normalizedCount(row.getNormalizedCount())
                .failedCount(row.getFailedCount())
                .skippedCount(row.getSkippedCount())
                .observationCount(row.getObservationCount())
                .qualityScore(row.getQualityScore())
                .qualityLevel(clean(row.getQualityLevel()))
                .qualityReason(clean(row.getQualityReason()))
                .riskType(clean(row.getRiskType()))
                .riskLevel(clean(row.getRiskLevel()))
                .nextAction(clean(row.getNextAction()))
                .errorCode(clean(row.getErrorCode()))
                .errorMessage(clean(row.getErrorMessage()))
                .executionSnapshotSummary(jsonSummary(row.getExecutionSnapshotJson()))
                .diagnosticSummary(jsonSummary(row.getDiagnosticJson()))
                .build();
    }

    private InspirationAdminObservationVO toObservation(InspirationAdminObservationRow row) {
        return InspirationAdminObservationVO.builder()
                .observationDate(row.getObservationDate())
                .observationId(row.getObservationId())
                .collectRecordId(row.getCollectRecordId())
                .channelItemId(row.getChannelItemId())
                .hotspotItemId(row.getHotspotItemId())
                .itemTitle(clean(row.getItemTitle()))
                .capturedTime(row.getCapturedTime())
                .hitInRecord(Boolean.TRUE.equals(row.getHitInRecord()))
                .rankNo(row.getRankNo())
                .heatRankNo(row.getHeatRankNo())
                .heatSource(clean(row.getHeatSource()))
                .rawHeatText(clean(row.getRawHeatText()))
                .rawHeatValue(row.getRawHeatValue())
                .heatScore(row.getHeatScore())
                .channelCoverageCount(row.getChannelCoverageCount())
                .platformCoverageCount(row.getPlatformCoverageCount())
                .trendStatus(clean(row.getTrendStatus()))
                .observationStatus(clean(row.getObservationStatus()))
                .observationReason(clean(row.getObservationReason()))
                .missCount(row.getMissCount())
                .heatConfidence(row.getHeatConfidence())
                .heatReason(clean(row.getHeatReason()))
                .metricJson(JsonPayloads.blankDefault(row.getMetricJson(), "{}"))
                .trackingTier(clean(row.getTrackingTier()))
                .trackingUntil(row.getTrackingUntil())
                .build();
    }

    private InspirationAdminAuditVO toAudit(AuditLogSummaryDTO row) {
        return InspirationAdminAuditVO.builder()
                .auditId(row.getAuditId())
                .operatorUserId(row.getOperatorUserId())
                .resourceType(clean(row.getResourceType()))
                .resourceId(row.getResourceId())
                .action(clean(row.getAction()))
                .beforeStatus(clean(row.getBeforeStatus()))
                .afterStatus(clean(row.getAfterStatus()))
                .result(clean(row.getResult()))
                .code(clean(row.getCode()))
                .commandId(row.getCommandId())
                .jobId(row.getJobId())
                .summaryJson(JsonPayloads.blankDefault(row.getSummaryJson(), "{}"))
                .createTime(row.getCreateTime())
                .build();
    }

    private String jsonSummary(String value) {
        JsonNode node = JsonPayloads.parseJson(value);
        if (node == null || !node.isObject()) {
            return "{\"redacted\":true}";
        }
        List<String> keys = new ArrayList<>();
        node.fieldNames().forEachRemaining(keys::add);
        Collections.sort(keys);
        var summary = JsonPayloads.objectNode();
        summary.put("redacted", true);
        summary.put("fieldCount", keys.size());
        keys.forEach(summary.putArray("fields")::add);
        int statusCode = node.path("statusCode").asInt(0);
        // 仅保留非敏感的 HTTP 状态码供运营诊断，地址、请求头和上游正文继续脱敏。
        if (statusCode >= 100 && statusCode <= 599) summary.put("statusCode", statusCode);
        return JsonPayloads.toJsonString(summary);
    }

    private long latencyMillis(LocalDateTime started, LocalDateTime finished) {
        if (started == null || finished == null || finished.isBefore(started)) {
            return 0L;
        }
        return Duration.between(started, finished).toMillis();
    }

    private void validateTimeRange(LocalDateTime startedFrom, LocalDateTime startedTo) {
        if (startedFrom != null && startedTo != null && !startedFrom.isBefore(startedTo)) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
    }

    private void requirePositive(Long value) {
        if (value == null || value <= 0L) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
    }

    private int normalizeLimit(Integer value) {
        if (value == null || value <= 0) {
            return DEFAULT_LIMIT;
        }
        return Math.min(value, MAX_LIMIT);
    }

    private int normalizeOffset(Integer value) {
        return Math.max(0, value == null ? 0 : value);
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private LocalDateTime parseInstantTime(String value) {
        String normalized = clean(value);
        if (normalized.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.ofInstant(Instant.parse(normalized), ZoneOffset.UTC);
        } catch (Exception ignored) {
            return null;
        }
    }

    private long safeLong(Long value) {
        return value == null ? 0L : Math.max(0L, value);
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }
}
