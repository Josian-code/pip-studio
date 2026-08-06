package com.pip.studio.module.inspiration.service.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.model.dto.AuditLogSummaryDTO;
import com.pip.studio.module.audit.service.AuditLogQueryService;
import com.pip.studio.module.external.hotspot.HotspotDependencyHealthClient;
import com.pip.studio.module.external.hotspot.config.HotspotBrowserWorkerProperties;
import com.pip.studio.module.external.hotspot.config.HotspotFeedParserWorkerProperties;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import com.pip.studio.module.external.hotspot.config.HotspotReadabilityWorkerProperties;
import com.pip.studio.module.external.hotspot.config.HotspotTrafilaturaWorkerProperties;
import com.pip.studio.module.external.hotspot.model.dto.HotspotDependencyProbeResult;
import com.pip.studio.module.inspiration.mapper.InspirationNewsAdminMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchPolicyDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminCatalogStatusRow;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsConfigProfileDTO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminBatchPolicyVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminCatalogStatusVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminConfigProfileVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminDependencyVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminRetentionVO;
import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;
import com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService;
import com.pip.studio.module.inspiration.service.ops.HotspotWebSubProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/**
 * 查询灵感后台的配置档案、运行依赖、保留策略与目录状态。
 */
@Service
@RequiredArgsConstructor
public class InspirationAdminSystemQueryService {

    private static final long DEFAULT_RETENTION_DAYS = 7L;
    private static final Duration RETENTION_CLEANUP_INTERVAL = Duration.ofHours(1);

    private final AuditLogQueryService auditLogQueryService;
    private final InspirationNewsAdminMapper adminMapper;
    private final InspirationNewsConfigService configService;
    private final HotspotSubscriptionProviderProperties subscriptionProviderProperties;
    private final HotspotWebSubProperties webSubProperties;
    private final HotspotFetchProperties fetchProperties;
    private final HotspotFeedParserWorkerProperties feedParserWorkerProperties;
    private final HotspotReadabilityWorkerProperties readabilityWorkerProperties;
    private final HotspotTrafilaturaWorkerProperties trafilaturaWorkerProperties;
    private final HotspotBrowserWorkerProperties browserWorkerProperties;
    private final HotspotDependencyHealthClient dependencyHealthClient;
    private final Clock clock;

    public List<InspirationAdminConfigProfileVO> listProfiles() {
        return safeList(configService.listProfiles()).stream().map(this::toProfile).toList();
    }

    public InspirationAdminConfigProfileVO getProfile(Long profileId) {
        requirePositive(profileId);
        return safeList(configService.listProfiles()).stream()
                .filter(profile -> profileId.equals(profile.getProfileId()))
                .findFirst()
                .map(this::toProfile)
                .orElseThrow(() -> new BusinessException(Code.INSP_RESOURCE_NOT_FOUND));
    }

    public List<InspirationAdminDependencyVO> listDependencies() {
        List<InspirationAdminDependencyVO> result = new ArrayList<>();
        String rsshubBaseUrl = clean(subscriptionProviderProperties.getRsshubBaseUrl());
        result.add(httpDependency("rsshub", "RSSHub", rsshubBaseUrl, "/healthz",
                "订阅模板路由", "使用固定 RSS 或标记需参数"));
        String rssBridgeBaseUrl = clean(subscriptionProviderProperties.getRssBridgeBaseUrl());
        result.add(httpDependency("rss_bridge", "RSS-Bridge", rssBridgeBaseUrl, "/",
                "订阅模板路由", "使用固定 RSS 或标记需参数"));
        result.add(httpDependency("feedparser_worker", "Feedparser Worker", feedParserWorkerProperties.isEnabled(),
                feedParserWorkerProperties.getBaseUrl(), "/health", "Feed/Atom 解析", "使用 ROME 或内置解析"));
        result.add(httpDependency("readability_worker", "Readability Worker", readabilityWorkerProperties.isEnabled(),
                readabilityWorkerProperties.getBaseUrl(), "/health", "文章正文抽取", "使用本地 HTML 解析"));
        result.add(httpDependency("trafilatura_worker", "Trafilatura Worker", trafilaturaWorkerProperties.isEnabled(),
                trafilaturaWorkerProperties.getBaseUrl(), "/health", "正文质量降级", "使用 Readability 或本地解析"));
        result.add(httpDependency("browser_worker", "Browser Worker", browserWorkerProperties.isEnabled(),
                browserWorkerProperties.getBaseUrl(), "/health", "动态网页和媒体", "跳过动态增强"));
        result.add(webSubDependency());
        result.add(proxyDependency());
        return result;
    }

    public List<InspirationAdminRetentionVO> retention() {
        LocalDateTime now = utcNow();
        AuditLogSummaryDTO cleanup = auditLogQueryService.latestSystemMaintenanceLog(
                "inspiration_retention", "retention_cleanup"
        );
        InspirationNewsConfigProfileDTO profile = configService.currentPublishedProfile("retention");
        JsonNode policy = JsonPayloads.parseJson(profile == null ? "{}" : profile.getConfigJson());
        String source = profile == null
                ? "HotspotRetentionService 默认策略"
                : "策略档案 " + clean(profile.getConfigVersion());
        return List.of(
                retention("channel_item", retentionDays(policy, "channelItemDays"), source, cleanup,
                        "channelItemDeleted", now),
                retention("hotspot_item", retentionDays(policy, "publicHotspotDays"), source, cleanup,
                        "publicItemDeleted", now),
                retention("observation", retentionDays(policy, "rawObservationDays"), source, cleanup,
                        "observationPartitionsDeleted", now),
                retention("collect_record", retentionDays(policy, "collectRecordDays"), source, cleanup,
                        "collectRecordDeleted", now),
                retention("failure_evidence", retentionDays(policy, "failureEvidenceDays"), source, cleanup,
                        "failureEvidenceObjectCount", now)
        );
    }

    public InspirationAdminBatchPolicyVO batchPolicy() {
        InspirationAdminBatchPolicyDTO policy = configService.currentAdminBatchPolicy();
        return InspirationAdminBatchPolicyVO.builder()
                .configVersion(policy.configVersion())
                .maxTargets(policy.maxTargets())
                .previewTtlSeconds(policy.previewTtlSeconds())
                .chunkSize(policy.chunkSize())
                .maxConcurrency(policy.maxConcurrency())
                .objectTimeoutSeconds(policy.objectTimeoutSeconds())
                .jobTimeoutSeconds(policy.jobTimeoutSeconds())
                .maxRetries(policy.maxRetries())
                .source("已发布 collection 策略")
                .asOfTime(utcNow())
                .build();
    }

    public InspirationAdminCatalogStatusVO catalogStatus() {
        InspirationAdminCatalogStatusRow row = adminMapper.selectCatalogStatus();
        if (row == null) {
            row = new InspirationAdminCatalogStatusRow();
        }
        return InspirationAdminCatalogStatusVO.builder()
                .platformCount(safeLong(row.getPlatformCount()))
                .channelCount(safeLong(row.getChannelCount()))
                .hotlistChannelCount(safeLong(row.getHotlistChannelCount()))
                .subscriptionChannelCount(safeLong(row.getSubscriptionChannelCount()))
                .dualCapabilityChannelCount(safeLong(row.getDualCapabilityChannelCount()))
                .executableChannelCount(safeLong(row.getExecutableChannelCount()))
                .templateChannelCount(safeLong(row.getTemplateChannelCount()))
                .workspaceChannelCount(safeLong(row.getWorkspaceChannelCount()))
                .latestPlatformUpdateTime(row.getLatestPlatformUpdateTime())
                .latestChannelUpdateTime(row.getLatestChannelUpdateTime())
                .asOfTime(utcNow())
                .build();
    }

    private InspirationAdminConfigProfileVO toProfile(InspirationNewsConfigProfileDTO profile) {
        return InspirationAdminConfigProfileVO.builder()
                .profileId(profile.getProfileId())
                .configType(clean(profile.getConfigType()))
                .configVersion(clean(profile.getConfigVersion()))
                .status(clean(profile.getStatus()))
                .runtimeStatus("unknown")
                .runtimeStatusReason("当前配置服务只保存档案，尚未提供运行实例加载证据")
                .title(clean(profile.getTitle()))
                .summary(clean(profile.getSummary()))
                .configJson(JsonPayloads.blankDefault(profile.getConfigJson(), "{}"))
                .impactPreviewJson(JsonPayloads.blankDefault(profile.getImpactPreviewJson(), "{}"))
                .changeReason(clean(profile.getChangeReason()))
                .publishedTime(profile.getPublishedTime())
                .archivedTime(profile.getArchivedTime())
                .operatorUserId(profile.getOperatorUserId())
                .createTime(profile.getCreateTime())
                .updateTime(profile.getUpdateTime())
                .build();
    }

    private InspirationAdminDependencyVO httpDependency(
            String key,
            String name,
            String baseUrl,
            String healthPath,
            String affectedCapability,
            String fallbackCapability
    ) {
        return httpDependency(key, name, !clean(baseUrl).isBlank(), baseUrl, healthPath,
                affectedCapability, fallbackCapability);
    }

    private InspirationAdminDependencyVO httpDependency(
            String key,
            String name,
            boolean enabled,
            String baseUrl,
            String healthPath,
            String affectedCapability,
            String fallbackCapability
    ) {
        HotspotDependencyProbeResult probe = enabled
                ? dependencyHealthClient.probeHttp(key, appendPath(baseUrl, healthPath))
                : disabledProbe();
        return dependency(key, name, enabled, affectedCapability, fallbackCapability, probe);
    }

    private InspirationAdminDependencyVO webSubDependency() {
        boolean enabled = webSubProperties.isEnabled();
        boolean ready = !clean(webSubProperties.getCallbackBaseUrl()).isBlank()
                && !clean(webSubProperties.getSecretMasterKey()).isBlank();
        HotspotDependencyProbeResult probe = enabled
                ? dependencyHealthClient.configured(ready, ready ? "websub_config_ready" : "websub_config_incomplete")
                : disabledProbe();
        return dependency("websub", "WebSub", enabled, "增量推送", "按轮询调度", probe);
    }

    private InspirationAdminDependencyVO proxyDependency() {
        String host = clean(fetchProperties.getProxyHost());
        int port = fetchProperties.getProxyPort();
        boolean enabled = !host.isBlank() && port > 0;
        HotspotDependencyProbeResult probe = enabled
                ? dependencyHealthClient.probeTcp("http_proxy", host, port)
                : disabledProbe();
        return dependency("http_proxy", "外网代理", enabled,
                "受限来源访问", "直连或渠道失败退避", probe);
    }

    private InspirationAdminDependencyVO dependency(
            String key,
            String name,
            boolean enabled,
            String affectedCapability,
            String fallbackCapability,
            HotspotDependencyProbeResult probe
    ) {
        return InspirationAdminDependencyVO.builder()
                .dependencyKey(key)
                .dependencyName(name)
                .enabled(enabled)
                .status(enabled ? clean(probe.status()) : "disabled")
                .affectedCapability(affectedCapability)
                .fallbackCapability(fallbackCapability)
                .reasonCode(enabled ? clean(probe.reasonCode()) : "dependency_disabled")
                .responseTimeMillis(probe.responseTimeMillis())
                .probeType(clean(probe.probeType()))
                .checkedTime(probe.checkedTime())
                .expiresTime(probe.expiresTime())
                .build();
    }

    private HotspotDependencyProbeResult disabledProbe() {
        LocalDateTime now = utcNow();
        return new HotspotDependencyProbeResult(
                "disabled", "dependency_disabled", null, now, now, "config"
        );
    }

    private String appendPath(String baseUrl, String path) {
        String base = clean(baseUrl);
        String suffix = clean(path);
        if (base.isBlank()) {
            return "";
        }
        if (suffix.isBlank() || "/".equals(suffix)) {
            return base.endsWith("/") ? base : base + "/";
        }
        return base.replaceAll("/+$", "") + "/" + suffix.replaceAll("^/+", "");
    }

    private InspirationAdminRetentionVO retention(
            String type,
            int retentionDays,
            String source,
            AuditLogSummaryDTO cleanup,
            String countField,
            LocalDateTime asOfTime
    ) {
        JsonNode summary = cleanup == null ? null : JsonPayloads.parseJson(cleanup.getSummaryJson());
        LocalDateTime lastCleanupTime = cleanup == null ? null : cleanup.getCreateTime();
        String cleanupStatus = cleanup == null ? "unknown" : clean(cleanup.getResult());
        return InspirationAdminRetentionVO.builder()
                .dataType(type)
                .retentionDays(retentionDays)
                .source(source)
                .protectedReferenceCount(null)
                .lastCleanupTime(lastCleanupTime)
                .lastCleanupStatus(cleanupStatus)
                .lastCleanupReason(cleanup == null || "succeeded".equals(cleanupStatus) ? "" : clean(cleanup.getCode()))
                .lastCleanupDeletedCount(summary == null || !summary.isObject()
                        || !summary.has(countField)
                        || !summary.path(countField).canConvertToLong()
                        ? null
                        : summary.path(countField).asLong())
                .nextCleanupTime(lastCleanupTime == null ? null : lastCleanupTime.plus(RETENTION_CLEANUP_INTERVAL))
                .asOfTime(asOfTime)
                .build();
    }

    private int retentionDays(JsonNode policy, String field) {
        if (policy == null || !policy.isObject() || !policy.path(field).canConvertToInt()) {
            return (int) DEFAULT_RETENTION_DAYS;
        }
        return Math.max(1, Math.min(365, policy.path(field).asInt((int) DEFAULT_RETENTION_DAYS)));
    }

    private void requirePositive(Long value) {
        if (value == null || value <= 0L) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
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
