package com.pip.studio.module.inspiration.service.admin;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BaseException;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotCollectExecutionContext;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminChangePreviewSnapshot;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelCreateForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelUpdateForm;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChangePreviewVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminFieldChangeVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminSubscriptionSummaryVO;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotChannelRecoveryPolicy;
import com.pip.studio.module.inspiration.service.subscription.InspirationCustomSubscriptionPersistenceService;
import com.pip.studio.module.inspiration.service.subscription.InspirationChannelStatePolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * 资讯选题后台渠道主数据维护服务。
 */
@Service
@RequiredArgsConstructor
public class InspirationAdminChannelManagementService {

    private static final String SYSTEM_SCOPE = "system";
    private static final String DEFAULT_CONFIG_SCHEMA_VERSION = "inspiration-channel-v1";
    private static final String EXECUTABLE_ENTRY = "executable_channel";
    private static final Set<String> SOURCE_KINDS = Set.of("rss", "json", "html", "custom");
    private static final Set<String> COLLECT_MODES = Set.of("rss", "json", "html", "adapter");
    private static final Set<String> ENTRY_TYPES = Set.of(
            EXECUTABLE_ENTRY, "route_template", "bridge_template", "account_template"
    );
    private static final Set<String> INSPIRATION_TYPES = Set.of("article", "social", "image", "audio", "video");
    private static final Set<String> COLLECT_POLICIES = Set.of("always", "on_follow", "manual");
    private static final Set<String> LIFECYCLE_STATUSES = Set.of(
            "candidate", "active", "paused", "restricted", "disabled"
    );
    private static final Set<String> COMPLIANCE_STATUSES = Set.of(
            "allowed", "review", "restricted", "blocked"
    );
    private final TbInspirationChannelMapper channelMapper;
    private final TbHotspotItemMapper hotspotItemMapper;
    private final TbInspirationPlatformMapper platformMapper;
    private final InspirationAdminCatalogQueryService queryService;
    private final InspirationAdminChangePreviewCacheService previewCacheService;
    private final InspirationAdminChannelConfigSchemaService configSchemaService;
    private final HotspotCacheService hotspotCacheService;
    private final HotspotIdentityService identityService;
    private final AuditLogService auditLogService;
    private final InspirationCustomSubscriptionPersistenceService subscriptionPersistenceService;
    private JobService jobService;
    private TbInspirationCollectRecordMapper collectRecordMapper;

    @Autowired
    public void setExecutionServices(JobService jobService, TbInspirationCollectRecordMapper collectRecordMapper) {
        this.jobService = jobService;
        this.collectRecordMapper = collectRecordMapper;
    }

    /** 仅由检测并启用任务提交；网络请求不占事务，启用、审计和失效检查在同一事务内完成。 */
    @Transactional(rollbackFor = Exception.class)
    public void enableAfterValidation(HotspotCollectExecutionContext context) {
        var job = jobService.lockRunningAdminJob(context.jobId(), context.executionToken(),
                context.workspaceId(), context.operatorUserId());
        JsonNode input = JsonPayloads.parseJson(job.inputJson());
        if (!"hotspot_global_refresh".equals(job.type())
                || !"validateAndEnableHotspotChannel".equals(input.path("action").asText())
                || !Objects.equals(context.channelId(), input.path("channel_id").asLong())) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "当前任务不能启用该渠道");
        }
        channelMapper.lockChannelForUpdate(context.channelId());
        TbInspirationChannel current = requireChannel(context.channelId());
        if (!EXECUTABLE_ENTRY.equals(current.getEntryType())
                || !HotspotChannelRecoveryPolicy.enableFingerprint(current)
                .equals(input.path("enable_fingerprint").asText())) {
            throw new BusinessException(Code.INSP_VERSION_CONFLICT, "检测期间渠道配置或治理状态已变更，请重新检测并启用");
        }
        TbInspirationCollectRecord run = current.getLastCollectRecordId() == null
                ? null : collectRecordMapper.selectById(current.getLastCollectRecordId());
        JsonNode evidence = JsonPayloads.parseJson(run == null ? "{}" : run.getDiagnosticJson());
        if (run == null || !Objects.equals(run.getChannelId(), current.getId())
                || !Objects.equals(run.getJobId(), context.jobId())
                || !Objects.equals(run.getExecutionToken(), context.executionToken())
                || !"succeeded".equals(run.getStatus())
                || !Objects.equals(run.getInvalidCount(), 0) || !Objects.equals(run.getFailedCount(), 0)
                || (Objects.requireNonNullElse(run.getValidCount(), 0) < 1 && !Boolean.TRUE.equals(run.getSnapshotAuthoritative()))
                || evidence.path("statusCode").asInt() < 200 || evidence.path("statusCode").asInt() >= 300
                || evidence.path("partial").asBoolean()
                || !HotspotChannelRecoveryPolicy.configFingerprint(current).equals(
                JsonPayloads.parseJson(run.getExecutionSnapshotJson()).path("channel").path("executionConfigFingerprint").asText())) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "本次检测未形成完整有效的采集结果，未启用渠道");
        }
        int updated = channelMapper.update(null, Wrappers.<TbInspirationChannel>lambdaUpdate()
                .eq(TbInspirationChannel::getId, current.getId())
                .eq(TbInspirationChannel::getVersion, current.getVersion())
                .set(TbInspirationChannel::getLifecycleStatus, "active")
                .set(TbInspirationChannel::getConfigStatus, "ready")
                .set(TbInspirationChannel::getComplianceStatus, "allowed")
                .set(TbInspirationChannel::getManualRequired, false)
                .set(TbInspirationChannel::getManualRequiredReason, "none")
                .set(TbInspirationChannel::getManualRequiredTime, null)
                .set(TbInspirationChannel::getRecoveryStatus, "observing")
                .set(TbInspirationChannel::getRecoveryFailureCount, 0)
                .set(TbInspirationChannel::getRecoveryRepairJobId, context.jobId())
                .set(TbInspirationChannel::getRecoveryRepairConfigHash, HotspotChannelRecoveryPolicy.configFingerprint(current))
                .set(TbInspirationChannel::getOperatorUserId, context.operatorUserId())
                .setSql("f_version = f_version + 1, f_update_time = CURRENT_TIMESTAMP"));
        if (updated != 1) throw new BusinessException(Code.INSP_VERSION_CONFLICT);
        hotspotItemMapper.markHotspotsDirtyByChannelIds(List.of(current.getId()));
        var summary = JsonPayloads.objectNode();
        summary.put("collectRecordId", run.getId());
        summary.put("previousComplianceStatus", current.getComplianceStatus());
        summary.put("previousManualRequired", current.getManualRequired());
        summary.put("workspaceId", current.getWorkspaceId());
        summary.put("reason", "管理员检测并启用：完整采集通过，解除启停、合规与人工限制");
        auditLogService.recordSystemExecutionAction(context.operatorUserId(), "inspiration_channel", current.getId(),
                "channel.validate_enable", current.getLifecycleStatus(), "active", "succeeded", "200",
                summary, job.commandId(), context.jobId());
        invalidateAfterCommit();
    }

    /**
     * 新增一个 System 候选渠道。新渠道默认不进入目录，验证和审核后再激活。
     *
     * @param form           新增渠道表单
     * @param operatorUserId 管理员用户 ID
     * @return 新增后的渠道详情
     */
    @Transactional
    public InspirationAdminChannelVO create(InspirationAdminChannelCreateForm form, Long operatorUserId) {
        String channelKey = normalizeKey(form == null ? "" : form.getChannelKey());
        try {
            validateOperator(operatorUserId);
            requireForm(form);
            TbInspirationPlatform platform = requireTargetPlatform(form.getPlatformId());
            validateCreateFields(form);
            requireUniqueChannelKey(channelKey, null);

            String sourceUrl = normalizeSourceUrl(form.getSourceUrl());
            String sourceUrlHash = sourceUrl.isBlank() ? null : identityService.sha256(sourceUrl);
            requireUniqueSourceIdentity(sourceUrlHash, sourceUrl, null, form.getSourceKind(), form.getSubscriptionEnabled(), SYSTEM_SCOPE, null);
            requirePrimaryHotlistAvailable(form.getPlatformId(), form.getPrimaryHotlist(), form.getHotlistEnabled(), null);

            String configJson = configSchemaService.validateConfig(form.getConfigJson());
            String templateSchemaJson = requireJsonObject(form.getTemplateSchemaJson(), "参数 Schema");
            boolean executable = EXECUTABLE_ENTRY.equals(normalizeEnum(form.getEntryType()));

            TbInspirationChannel channel = new TbInspirationChannel();
            channel.setSourceScope(SYSTEM_SCOPE);
            channel.setWorkspaceId(null);
            channel.setCreatorUserId(operatorUserId);
            channel.setPlatformId(platform == null ? null : platform.getId());
            channel.setChannelKey(channelKey);
            channel.setChannelName(clean(form.getChannelName()));
            channel.setChannelDescription(clean(form.getChannelDescription()));
            channel.setIconSourceUrl(nullableHttpUrl(JsonPayloads.parseJson(configJson).path("feedIconUrl").asText("")));
            channel.setIconStorageKey(null);
            channel.setSourceKind(normalizeEnum(form.getSourceKind()));
            channel.setHotlistEnabled(form.getHotlistEnabled());
            channel.setSubscriptionEnabled(form.getSubscriptionEnabled());
            channel.setRecommendedInspirationType(normalizeEnum(form.getRecommendedInspirationType()));
            channel.setEntryType(normalizeEnum(form.getEntryType()));
            channel.setPrimaryHotlist(form.getPrimaryHotlist());
            channel.setTemplateChannelId(null);
            channel.setTemplateVersion(executable ? "none" : "v1");
            channel.setInstanceParameterHash(null);
            channel.setRegionOverride(null);
            channel.setLanguageOverride(null);
            channel.setTimezoneOverride(null);
            channel.setHotlistCatalogVisible(false);
            channel.setSubscriptionCatalogVisible(form.getSubscriptionCatalogVisible());
            channel.setFollowable(form.getFollowable());
            channel.setCollectPolicy(normalizeEnum(form.getCollectPolicy()));
            channel.setCollectMode(normalizeEnum(form.getCollectMode()));
            channel.setAdapterCode(clean(form.getAdapterCode()));
            channel.setAuthMode("none");
            channel.setSourceUrl(nullableText(sourceUrl));
            channel.setSourceUrlHash(sourceUrlHash);
            channel.setHomeUrl(nullableHttpUrl(form.getHomeUrl()));
            channel.setTemplateSchemaJson(templateSchemaJson);
            channel.setConfigSchemaVersion(DEFAULT_CONFIG_SCHEMA_VERSION);
            channel.setConfigStatus(configReady(form, sourceUrl) ? "ready" : "incomplete");
            channel.setConfigHash(identityService.sha256(configJson));
            channel.setConfigJson(configJson);
            channel.setCredentialProfileKey("none");
            channel.setFetchCheckpointJson("{}");
            channel.setRefreshIntervalSeconds(form.getRefreshIntervalSeconds());
            channel.setPriority(form.getPriority());
            channel.setLifecycleStatus(form.getLifecycleStatus());
            channel.setComplianceStatus(form.getComplianceStatus());
            channel.setComplianceJson("{}");
            channel.setNextCollectTime(LocalDateTime.now(java.time.Clock.systemUTC()));
            channel.setManualRequired(false);
            channel.setManualRequiredReason("none");
            channel.setHeatWeight(form.getHeatWeight());
            channel.setSortWeight(form.getSortWeight());
            channel.setMetaJson("html".equals(form.getSourceMode()) ? "{\"htmlToRss\":true,\"createdFrom\":\"admin\"}" : "{\"createdFrom\":\"admin\"}");
            if ("html".equals(form.getSourceMode())) {
                channel.setConfigSchemaVersion("inspiration-html-rss-v1");
                channel.setTemplateVersion("html-rss-" + channel.getConfigHash().substring(0, 12) + "-1");
                ObjectNode meta = (ObjectNode) JsonPayloads.parseJson(channel.getMetaJson());
                meta.put("recipeVersion", channel.getTemplateVersion());
                channel.setMetaJson(meta.toString());
            }
            channel.setOperatorUserId(operatorUserId);
            channelMapper.insert(channel);
            if ("html".equals(form.getSourceMode())) {
                subscriptionPersistenceService.publishHtmlRecipeProfile(channel, operatorUserId, "管理员创建网页转 RSS 渠道");
            }

            auditLogService.recordSystemAction(
                    operatorUserId,
                    "inspiration_channel",
                    channel.getId(),
                    "inspiration.channel.create",
                    "missing",
                    channel.getLifecycleStatus(),
                    "succeeded",
                    "200",
                    createAuditSummary(null, channel, "", "")
            );
            invalidateAfterCommit();
            return queryService.getChannel(channel.getId());
        } catch (RuntimeException exception) {
            recordFailure(operatorUserId, 0L, "inspiration.channel.create", "missing", exception, channelKey);
            throw exception;
        }
    }

    /**
     * 预览渠道变更对平台分组、前台目录、已有订阅和热榜归一化的影响。
     *
     * @param form 渠道完整编辑快照
     * @return 不可变预览
     */
    public InspirationAdminChangePreviewVO preview(InspirationAdminChannelUpdateForm form) {
        requireForm(form);
        TbInspirationChannel current = requireChannel(form.getChannelId());
        requireVersion(current.getVersion(), form.getVersion());
        hydrateProtectedUpdateFields(current, form);
        validateUpdateFields(current, form);
        List<InspirationAdminFieldChangeVO> changes = channelChanges(current, form);
        boolean highRisk = changes.stream().anyMatch(change -> Boolean.TRUE.equals(change.getHighRisk()));
        boolean rebuildRequired = rebuildRequired(changes);
        InspirationAdminSubscriptionSummaryVO subscriptions = queryService.getSubscriptionSummary(current.getId());
        long subscriptionCount = safeLong(subscriptions.getSubscriptionCount());
        long workspaceCount = safeLong(subscriptions.getWorkspaceCount());
        String riskLevel = riskLevel(highRisk, rebuildRequired, subscriptionCount);
        String payloadHash = channelPayloadHash(form);
        InspirationAdminChangePreviewSnapshot snapshot = InspirationAdminChangePreviewSnapshot.builder()
                .objectType("channel")
                .objectId(current.getId())
                .objectVersion(current.getVersion())
                .payloadHash(payloadHash)
                .riskLevel(riskLevel)
                .affectedChannelCount(1)
                .affectedSubscriptionCount(subscriptionCount)
                .affectedWorkspaceCount(workspaceCount)
                .rebuildRequired(rebuildRequired)
                .reasonRequired(false)
                .changesJson(JsonPayloads.toJsonString(changes))
                .build();
        String token = previewCacheService.save(snapshot);
        boolean sourceChanged = sourceConfigurationChanged(current, form);
        var beforeState = InspirationChannelStatePolicy.evaluate(current);
        var afterState = InspirationChannelStatePolicy.evaluate(
                form.getEntryType(), form.getCollectMode(), form.getHotlistEnabled(), form.getSubscriptionEnabled(),
                form.getHotlistCatalogVisible(), form.getSubscriptionCatalogVisible(), form.getFollowable(),
                form.getLifecycleStatus(), sourceChanged && EXECUTABLE_ENTRY.equals(current.getEntryType()) ? "ready" : current.getConfigStatus(),
                form.getComplianceStatus(), form.getManualRequired(), form.getManualRequiredReason());
        return InspirationAdminChangePreviewVO.builder()
                .previewToken(token)
                .objectType("channel")
                .objectId(current.getId())
                .objectVersion(current.getVersion())
                .riskLevel(riskLevel)
                .affectedChannelCount(1)
                .affectedSubscriptionCount(subscriptionCount)
                .affectedWorkspaceCount(workspaceCount)
                .rebuildRequired(rebuildRequired)
                .reasonRequired(snapshot.getReasonRequired())
                .blockingReasonCodes(List.of())
                .changes(changes)
                .serviceChanges(List.of(
                        serviceChange("collectable", "采集", beforeState.collectBlockReasonCode(), afterState.collectBlockReasonCode()),
                        serviceChange("hotlistDiscoverable", "热榜目录", beforeState.hotlistDiscoverBlockReasonCode(), afterState.hotlistDiscoverBlockReasonCode()),
                        serviceChange("subscriptionDiscoverable", "订阅目录", beforeState.subscriptionDiscoverBlockReasonCode(), afterState.subscriptionDiscoverBlockReasonCode()),
                        serviceChange("followable", "新订阅", beforeState.followBlockReasonCode(), afterState.followBlockReasonCode()),
                        serviceChange("existingUserReadable", "已有用户阅读", beforeState.readBlockReasonCode(), afterState.readBlockReasonCode())))
                .cursorReset(sourceChanged)
                .reschedule(shouldReschedule(current, form))
                .historyPreserved(true)
                .affectedInstanceCount(EXECUTABLE_ENTRY.equals(current.getEntryType()) ? 0L
                        : channelMapper.selectCount(Wrappers.<TbInspirationChannel>lambdaQuery()
                        .eq(TbInspirationChannel::getTemplateChannelId, current.getId())))
                .asOfTime(snapshot.getAsOfTime())
                .expiresTime(snapshot.getExpiresTime())
                .build();
    }

    /** 构造只读验证草稿，不更新持久化实体。运营字段独立修改不触发外网访问。 */
    public TbInspirationChannel sourceDraft(InspirationAdminChannelUpdateForm form, boolean changedOnly) {
        requireForm(form);
        TbInspirationChannel current = requireChannel(form.getChannelId());
        requireVersion(current.getVersion(), form.getVersion());
        hydrateProtectedUpdateFields(current, form);
        validateUpdateFields(current, form);
        if (changedOnly && (!EXECUTABLE_ENTRY.equals(current.getEntryType()) || !sourceConfigurationChanged(current, form))) {
            return null;
        }
        TbInspirationChannel draft = new TbInspirationChannel();
        org.springframework.beans.BeanUtils.copyProperties(current, draft);
        draft.setChannelName(form.getChannelName());
        draft.setHomeUrl(form.getHomeUrl());
        draft.setSourceUrl(form.getSourceUrl());
        draft.setConfigJson(form.getConfigJson());
        draft.setFetchCheckpointJson("{}");
        draft.setHotlistEnabled(form.getHotlistEnabled());
        draft.setSubscriptionEnabled(form.getSubscriptionEnabled());
        draft.setComplianceStatus(form.getComplianceStatus());
        return draft;
    }

    /** 重排自动采集到期时间，实际执行仍经过配置、订阅数量和调度门禁。 */
    private boolean shouldReschedule(TbInspirationChannel current, InspirationAdminChannelUpdateForm form) {
        return EXECUTABLE_ENTRY.equals(form.getEntryType())
                && "active".equals(form.getLifecycleStatus())
                && "allowed".equals(form.getComplianceStatus())
                && !Boolean.TRUE.equals(form.getManualRequired())
                && !"manual".equals(form.getCollectPolicy())
                && (sourceConfigurationChanged(current, form)
                    || !"active".equals(current.getLifecycleStatus())
                    || !"allowed".equals(current.getComplianceStatus())
                    || Boolean.TRUE.equals(current.getManualRequired())
                    || !Objects.equals(current.getHotlistEnabled(), form.getHotlistEnabled())
                    || !Objects.equals(current.getSubscriptionEnabled(), form.getSubscriptionEnabled())
                    || !Objects.equals(current.getRefreshIntervalSeconds(), form.getRefreshIntervalSeconds())
                    || !Objects.equals(current.getCollectPolicy(), form.getCollectPolicy()));
    }

    /**
     * 更新一个渠道的可编辑主数据。
     *
     * @param form           渠道编辑表单
     * @param operatorUserId 管理员用户 ID
     * @return 更新后的渠道详情
     */
    @Transactional
    public InspirationAdminChannelVO update(InspirationAdminChannelUpdateForm form, Long operatorUserId) {
        Long resourceId = form == null ? 0L : form.getChannelId();
        String beforeStatus = "unknown";
        try {
            validateOperator(operatorUserId);
            requireForm(form);
            TbInspirationChannel current = requireChannel(form.getChannelId());
            resourceId = current.getId();
            beforeStatus = clean(current.getLifecycleStatus());
            requireVersion(current.getVersion(), form.getVersion());
            hydrateProtectedUpdateFields(current, form);
            validateUpdateFields(current, form);
            TbInspirationPlatform platform = form.getPlatformId() == null ? null : requireTargetPlatform(form.getPlatformId());
            String sourceUrl = normalizeSourceUrl(form.getSourceUrl());
            String sourceUrlHash = sourceUrl.isBlank() ? null : identityService.sha256(sourceUrl);
            requireUniqueSourceIdentity(
                    sourceUrlHash,
                    sourceUrl,
                    current.getId(),
                    form.getSourceKind(),
                    form.getSubscriptionEnabled(),
                    current.getSourceScope(),
                    current.getWorkspaceId()
            );
            requirePrimaryHotlistAvailable(
                    platform == null ? null : platform.getId(),
                    form.getPrimaryHotlist(),
                    form.getHotlistEnabled(),
                    current.getId()
            );
            String configJson = requireJsonObject(form.getConfigJson(), "采集配置");
            String templateSchemaJson = requireJsonObject(form.getTemplateSchemaJson(), "参数 Schema");
            boolean sourceIdentityChanged = sourceConfigurationChanged(current, form);
            boolean htmlRecipe = "html".equals(current.getCollectMode())
                    && JsonPayloads.parseJson(current.getMetaJson()).path("htmlToRss").asBoolean(false);
            String recipeVersion = sourceIdentityChanged || "none".equals(current.getTemplateVersion())
                    ? "html-rss-" + identityService.sha256(configJson).substring(0, 12) + "-" + (form.getVersion() + 1)
                    : current.getTemplateVersion();
            ObjectNode meta = (ObjectNode) JsonPayloads.parseJson(requireJsonObject(current.getMetaJson(), "渠道元数据"));
            if (htmlRecipe) meta.put("recipeVersion", recipeVersion);

            int updated = channelMapper.update(null, Wrappers.<TbInspirationChannel>lambdaUpdate()
                    .eq(TbInspirationChannel::getId, current.getId())
                    .eq(TbInspirationChannel::getVersion, form.getVersion())
                    .set(TbInspirationChannel::getPlatformId, platform == null ? null : platform.getId())
                    .set(TbInspirationChannel::getChannelName, clean(form.getChannelName()))
                    .set(TbInspirationChannel::getChannelDescription, clean(form.getChannelDescription()))
                    .set(TbInspirationChannel::getSourceKind, normalizeEnum(form.getSourceKind()))
                    .set(TbInspirationChannel::getHotlistEnabled, form.getHotlistEnabled())
                    .set(TbInspirationChannel::getSubscriptionEnabled, form.getSubscriptionEnabled())
                    .set(TbInspirationChannel::getRecommendedInspirationType, normalizeEnum(form.getRecommendedInspirationType()))
                    .set(TbInspirationChannel::getEntryType, normalizeEnum(form.getEntryType()))
                    .set(TbInspirationChannel::getPrimaryHotlist, form.getPrimaryHotlist())
                    .set(TbInspirationChannel::getHotlistCatalogVisible, form.getHotlistCatalogVisible())
                    .set(TbInspirationChannel::getSubscriptionCatalogVisible, form.getSubscriptionCatalogVisible())
                    .set(TbInspirationChannel::getFollowable, form.getFollowable())
                    .set(TbInspirationChannel::getCollectPolicy, normalizeEnum(form.getCollectPolicy()))
                    .set(TbInspirationChannel::getCollectMode, normalizeEnum(form.getCollectMode()))
                    .set(TbInspirationChannel::getAdapterCode, clean(form.getAdapterCode()))
                    .set(TbInspirationChannel::getSourceUrl, nullableText(sourceUrl))
                    .set(TbInspirationChannel::getSourceUrlHash, sourceUrlHash)
                    .set(TbInspirationChannel::getHomeUrl, nullableHttpUrl(form.getHomeUrl()))
                    .set(TbInspirationChannel::getTemplateSchemaJson, templateSchemaJson)
                    .set(!EXECUTABLE_ENTRY.equals(current.getEntryType())
                                    && (sourceIdentityChanged || changed(current.getTemplateSchemaJson(), templateSchemaJson)),
                            TbInspirationChannel::getTemplateVersion, "admin-" + (form.getVersion() + 1))
                    .set(TbInspirationChannel::getConfigHash, identityService.sha256(configJson))
                    .set(TbInspirationChannel::getConfigJson, configJson)
                    .set(htmlRecipe, TbInspirationChannel::getConfigSchemaVersion, "inspiration-html-rss-v1")
                    .set(htmlRecipe, TbInspirationChannel::getTemplateVersion, recipeVersion)
                    .set(htmlRecipe, TbInspirationChannel::getMetaJson, meta.toString())
                    .set(EXECUTABLE_ENTRY.equals(current.getEntryType()) && sourceConfigurationChanged(current, form),
                            TbInspirationChannel::getConfigStatus, "ready")
                    .set(TbInspirationChannel::getRefreshIntervalSeconds, form.getRefreshIntervalSeconds())
                    .set(TbInspirationChannel::getPriority, form.getPriority())
                    .set(TbInspirationChannel::getLifecycleStatus, normalizeEnum(form.getLifecycleStatus()))
                    .set(TbInspirationChannel::getComplianceStatus, normalizeEnum(form.getComplianceStatus()))
                    .set(TbInspirationChannel::getManualRequired, form.getManualRequired())
                    .set(TbInspirationChannel::getManualRequiredReason, normalizeManualReason(form))
                    .set(TbInspirationChannel::getManualRequiredTime, manualRequiredTime(current, form))
                    .set(TbInspirationChannel::getHeatWeight, form.getHeatWeight())
                    .set(TbInspirationChannel::getSortWeight, form.getSortWeight())
                    .set(TbInspirationChannel::getOperatorUserId, operatorUserId)
                    .set(sourceIdentityChanged, TbInspirationChannel::getFetchCheckpointJson, "{}")
                    .set(shouldReschedule(current, form), TbInspirationChannel::getNextCollectTime,
                            LocalDateTime.now(java.time.Clock.systemUTC()))
                    .setSql("f_version = f_version + 1, f_update_time = CURRENT_TIMESTAMP"));
            if (updated != 1) {
                throw new BusinessException(Code.INSP_VERSION_CONFLICT);
            }
            hotspotItemMapper.markHotspotsDirtyByChannelIds(List.of(current.getId()));

            TbInspirationChannel after = requireChannel(current.getId());
            if (htmlRecipe) {
                subscriptionPersistenceService.publishHtmlRecipeProfile(after, operatorUserId,
                        clean(form.getReason()).isBlank() ? "同步网页转 RSS 配方快照" : clean(form.getReason()));
            }
            auditLogService.recordSystemAction(
                    operatorUserId,
                    "inspiration_channel",
                    current.getId(),
                    "inspiration.channel.update",
                    beforeStatus,
                    after.getLifecycleStatus(),
                    "succeeded",
                    "200",
                    createAuditSummary(current, after, form.getReason(), form.getPreviewToken())
            );
            invalidateAfterCommit();
            return queryService.getChannel(current.getId());
        } catch (RuntimeException exception) {
            recordFailure(
                    operatorUserId,
                    resourceId,
                    "inspiration.channel.update",
                    beforeStatus,
                    exception,
                    form == null ? "" : String.valueOf(form.getChannelId())
            );
            throw exception;
        }
    }

    private void validateCreateFields(InspirationAdminChannelCreateForm form) {
        if (clean(form.getChannelName()).isBlank() || !Set.of("rss", "html").contains(form.getSourceMode())
                || !"executable_channel".equals(form.getEntryType())
                || !Boolean.TRUE.equals(form.getSubscriptionEnabled())
                || Boolean.TRUE.equals(form.getHotlistEnabled())) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "新增仅支持 RSS 订阅渠道");
        }
        if (Boolean.TRUE.equals(form.getSubscriptionCatalogVisible())
                && (form.getPlatformId() == null || !"active".equals(form.getLifecycleStatus()) || !"allowed".equals(form.getComplianceStatus()))) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "公开目录需要归属平台、正常运行且合规允许");
        }
        validateCommonFields(
                form.getSourceKind(),
                form.getHotlistEnabled(),
                form.getSubscriptionEnabled(),
                form.getRecommendedInspirationType(),
                form.getEntryType(),
                form.getPrimaryHotlist(),
                false,
                form.getSubscriptionCatalogVisible(),
                form.getFollowable(),
                form.getCollectPolicy(),
                form.getCollectMode(),
                form.getAdapterCode(),
                form.getSourceUrl(),
                form.getHomeUrl(),
                form.getRefreshIntervalSeconds(),
                form.getPriority(),
                form.getLifecycleStatus(),
                form.getComplianceStatus(),
                false,
                "none",
                form.getHeatWeight()
        );
    }

    private void validateUpdateFields(TbInspirationChannel current, InspirationAdminChannelUpdateForm form) {
        if (!Set.of("system", "workspace").contains(normalizeEnum(current.getSourceScope()))) {
            throw new BusinessException(Code.INSP_SCOPE_PROTECTED);
        }
        if ("workspace".equals(current.getSourceScope()) && (Boolean.TRUE.equals(form.getHotlistEnabled())
                || Boolean.TRUE.equals(form.getPrimaryHotlist())
                || Boolean.TRUE.equals(form.getHotlistCatalogVisible())
                || Boolean.TRUE.equals(form.getSubscriptionCatalogVisible()))) {
            throw new BusinessException(Code.INSP_SCOPE_PROTECTED, "Workspace 渠道不能进入公共目录或公共热榜");
        }
        validateCommonFields(
                form.getSourceKind(),
                form.getHotlistEnabled(),
                form.getSubscriptionEnabled(),
                form.getRecommendedInspirationType(),
                form.getEntryType(),
                form.getPrimaryHotlist(),
                form.getHotlistCatalogVisible(),
                form.getSubscriptionCatalogVisible(),
                form.getFollowable(),
                form.getCollectPolicy(),
                form.getCollectMode(),
                form.getAdapterCode(),
                form.getSourceUrl(),
                form.getHomeUrl(),
                form.getRefreshIntervalSeconds(),
                form.getPriority(),
                form.getLifecycleStatus(),
                form.getComplianceStatus(),
                form.getManualRequired(),
                form.getManualRequiredReason(),
                form.getHeatWeight()
        );
        validateLifecycleTransition(current.getLifecycleStatus(), form.getLifecycleStatus());
        validateChannelIdentityBoundary(current, form);
        validateDiscoverability(current, form);
    }

    /**
     * 详情接口不会回显完整来源地址、参数 Schema 和采集 JSON。编辑请求省略这些字段时保持原值，
     * 避免管理员只修改展示字段却误清空渠道运行配置。
     */
    private void hydrateProtectedUpdateFields(
            TbInspirationChannel current,
            InspirationAdminChannelUpdateForm form
    ) {
        if (clean(form.getHomeUrl()).equals(InspirationAdminCatalogQueryService.sanitizeUrl(current.getHomeUrl()))) {
            form.setHomeUrl(current.getHomeUrl());
        }
        form.setManualRequired(Boolean.TRUE.equals(current.getManualRequired()));
        form.setManualRequiredReason(firstNotBlank(current.getManualRequiredReason(), "none"));
        boolean sourceChanged = form.getSourceUrl() != null && changed(current.getSourceUrl(), form.getSourceUrl());
        if (form.getSourceUrl() == null) {
            form.setSourceUrl(current.getSourceUrl());
        }
        if (form.getTemplateSchemaJson() == null) {
            form.setTemplateSchemaJson(current.getTemplateSchemaJson());
        }
        if (form.getConfigJson() == null) {
            form.setConfigJson("adapter".equals(firstNotBlank(form.getCollectMode(), current.getCollectMode()))
                    ? configSchemaService.mergePatch(
                    current.getConfigJson(), form.getConfigPatchJson(),
                    firstNotBlank(form.getCollectMode(), current.getCollectMode()),
                    firstNotBlank(form.getEntryType(), current.getEntryType()), current.getAdapterCode())
                    : configSchemaService.mergePatch(
                    current.getConfigJson(), form.getConfigPatchJson(),
                    firstNotBlank(form.getCollectMode(), current.getCollectMode()),
                    firstNotBlank(form.getEntryType(), current.getEntryType())));
            form.setConfigPatchJson(null);
        } else if (form.getConfigPatchJson() != null && !clean(form.getConfigPatchJson()).isBlank()) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "configJson 与 configPatchJson 不能同时提交");
        }
        if (sourceChanged) {
            ObjectNode config = (ObjectNode) JsonPayloads.parseJson(requireJsonObject(form.getConfigJson(), "采集配置"));
            String urlKey = switch (current.getCollectMode()) {
                case "rss" -> "feedUrl";
                case "html" -> "pageUrl";
                case "json" -> "apiUrl";
                default -> "rss_hotlist_adapter".equals(current.getAdapterCode()) ? "feedUrl" : "apiUrl";
            };
            String normalizedSourceUrl = normalizeSourceUrl(form.getSourceUrl());
            if ("feedUrl".equals(urlKey)) {
                config.remove(java.util.List.of("feedUrl", "rssUrl", "feed_url", "providerType",
                        "runtimeProviderType", "route", "routeTemplate", "providerBaseUrl", "bridgeBaseUrl"));
                config.setAll(com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties
                        .sourceConfig(normalizedSourceUrl, form.getChannelName()));
            } else {
                config.put(urlKey, normalizedSourceUrl);
            }
            form.setConfigJson(configSchemaService.validateConfig(config.toString()));
        } else if (changed(current.getConfigJson(), form.getConfigJson())) {
            form.setConfigJson(configSchemaService.validateConfig(form.getConfigJson()));
        }
    }

    private void validateCommonFields(
            String sourceKind,
            Boolean hotlistEnabled,
            Boolean subscriptionEnabled,
            String inspirationType,
            String entryType,
            Boolean primaryHotlist,
            Boolean hotlistCatalogVisible,
            Boolean subscriptionCatalogVisible,
            Boolean followable,
            String collectPolicy,
            String collectMode,
            String adapterCode,
            String sourceUrl,
            String homeUrl,
            Integer refreshIntervalSeconds,
            Integer priority,
            String lifecycleStatus,
            String complianceStatus,
            Boolean manualRequired,
            String manualRequiredReason,
            BigDecimal heatWeight
    ) {
        String normalizedEntryType = normalizeEnum(entryType);
        if (!SOURCE_KINDS.contains(normalizeEnum(sourceKind))
                || !COLLECT_MODES.contains(normalizeEnum(collectMode))
                || !ENTRY_TYPES.contains(normalizedEntryType)
                || !INSPIRATION_TYPES.contains(normalizeEnum(inspirationType))
                || !COLLECT_POLICIES.contains(normalizeEnum(collectPolicy))
                || !LIFECYCLE_STATUSES.contains(normalizeEnum(lifecycleStatus))
                || !COMPLIANCE_STATUSES.contains(normalizeEnum(complianceStatus))
                || clean(adapterCode).isBlank()
                || refreshIntervalSeconds == null
                || refreshIntervalSeconds < 60
                || priority == null
                || priority < 0
                || heatWeight == null
                || heatWeight.compareTo(new BigDecimal("0.1000")) < 0
                || heatWeight.compareTo(BigDecimal.ONE) > 0) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
        if (!Boolean.TRUE.equals(hotlistEnabled) && !Boolean.TRUE.equals(subscriptionEnabled)) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "渠道至少需要一种业务能力");
        }
        if (Boolean.TRUE.equals(primaryHotlist) && !Boolean.TRUE.equals(hotlistEnabled)) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "只有热榜渠道才能设为平台主榜");
        }
        if (Boolean.TRUE.equals(hotlistCatalogVisible) && !Boolean.TRUE.equals(hotlistEnabled)) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "未开启热榜能力时不能显示热榜目录");
        }
        if (Boolean.TRUE.equals(subscriptionCatalogVisible) && !Boolean.TRUE.equals(subscriptionEnabled)) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "未开启订阅能力时不能显示订阅目录");
        }
        if ("on_follow".equals(collectPolicy) && !Boolean.TRUE.equals(subscriptionEnabled)) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "订阅后采集需要开启订阅能力");
        }
        if (Boolean.TRUE.equals(hotlistEnabled) && !"always".equals(collectPolicy)) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "热榜渠道必须持续采集");
        }
        if (Boolean.TRUE.equals(manualRequired) && normalizeEnum(manualRequiredReason).equals("none")) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "需要人工介入时必须填写稳定原因码");
        }
        validateOptionalHttpUrl(homeUrl, "渠道主页");
        if (!clean(sourceUrl).isBlank() && "rss".equals(normalizeEnum(sourceKind))) {
            identityService.canonicalSourceUrl(sourceUrl);
        } else {
            validateOptionalHttpUrl(sourceUrl, "来源地址");
        }
    }

    private void validateChannelIdentityBoundary(TbInspirationChannel current, InspirationAdminChannelUpdateForm form) {
        boolean templateInstance = current.getTemplateChannelId() != null;
        if (!EXECUTABLE_ENTRY.equals(current.getEntryType())) {
            if (Boolean.TRUE.equals(form.getHotlistEnabled()) || Boolean.TRUE.equals(form.getFollowable())
                    || !"manual".equals(form.getCollectPolicy()) || "active".equals(form.getLifecycleStatus())) {
                throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "参数模板不能直接采集、关注或参与热榜");
            }
            JsonNode before = JsonPayloads.parseJson(current.getConfigJson());
            JsonNode after = JsonPayloads.parseJson(form.getConfigJson());
            if (!Objects.equals(before.path("providerType"), after.path("providerType"))
                    || !Objects.equals(before.path("requiresInstantiation"), after.path("requiresInstantiation"))) {
                throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "模板 Provider 和实例化身份不可切换");
            }
            JsonNode previousProperties = JsonPayloads.parseJson(current.getTemplateSchemaJson()).path("properties");
            JsonNode properties = JsonPayloads.parseJson(form.getTemplateSchemaJson()).path("properties");
            previousProperties.fields().forEachRemaining(parameter -> {
                JsonNode next = properties.path(parameter.getKey());
                if (!next.isObject() || !Objects.equals(parameter.getValue().path("type"), next.path("type"))
                        || !Objects.equals(parameter.getValue().path("transport"), next.path("transport"))) {
                    throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "现有模板参数 Key、类型和传输位置属于路由协议，不能删除或切换");
                }
            });
        }
        if (EXECUTABLE_ENTRY.equals(current.getEntryType()) && !"active".equals(current.getLifecycleStatus())
                && "active".equals(form.getLifecycleStatus()) && (!"allowed".equals(form.getComplianceStatus())
                || Boolean.TRUE.equals(current.getManualRequired())
                || !"ready".equals(current.getConfigStatus()) && !sourceConfigurationChanged(current, form))) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "启用前必须完成配置、合规审核和故障修复");
        }
        if (changed(current.getEntryType(), form.getEntryType())
                || changed(current.getSourceKind(), form.getSourceKind())
                || changed(current.getCollectMode(), form.getCollectMode())
                || changed(current.getAdapterCode(), form.getAdapterCode())) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "渠道技术类型和适配器不可在编辑中切换");
        }
        if (templateInstance) {
            JsonNode before = JsonPayloads.parseJson(current.getConfigJson());
            JsonNode after = JsonPayloads.parseJson(form.getConfigJson());
            if (changed(current.getSourceUrl(), form.getSourceUrl())
                    || !Objects.equals(before.path("instanceParameters"), after.path("instanceParameters"))
                    || !Objects.equals(before.path("feedUrl"), after.path("feedUrl"))) {
                throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "模板实例的参数和来源身份不可修改");
            }
        }
    }

    private void validateDiscoverability(TbInspirationChannel current, InspirationAdminChannelUpdateForm form) {
        boolean newlyVisible = (Boolean.TRUE.equals(form.getHotlistCatalogVisible()) && !Boolean.TRUE.equals(current.getHotlistCatalogVisible()))
                || (Boolean.TRUE.equals(form.getSubscriptionCatalogVisible()) && !Boolean.TRUE.equals(current.getSubscriptionCatalogVisible()));
        if (!newlyVisible) {
            return;
        }
        boolean executable = EXECUTABLE_ENTRY.equals(normalizeEnum(form.getEntryType()));
        if (executable && (!"active".equals(normalizeEnum(form.getLifecycleStatus()))
                || (!"ready".equals(normalizeEnum(current.getConfigStatus())) && !sourceConfigurationChanged(current, form))
                || !"allowed".equals(normalizeEnum(form.getComplianceStatus()))
                || Boolean.TRUE.equals(form.getManualRequired()))) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "只有激活、配置就绪、合规允许且无人工阻塞的渠道才能进入公共目录");
        }
    }

    private boolean sourceConfigurationChanged(TbInspirationChannel current, InspirationAdminChannelUpdateForm form) {
        return changed(current.getSourceUrl(), form.getSourceUrl())
                || !Objects.equals(JsonPayloads.parseJson(current.getConfigJson()), JsonPayloads.parseJson(form.getConfigJson()));
    }

    private void validateLifecycleTransition(String currentStatus, String targetStatus) {
        String current = normalizeEnum(currentStatus);
        String target = normalizeEnum(targetStatus);
        if (!current.equals(target) && Set.of("candidate", "restricted").contains(target)) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "待启用和异常由系统判定，编辑只允许启用、暂停或停用");
        }
        if ("disabled".equals(current) && !"disabled".equals(target)) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "停用渠道请通过检查修复并启用恢复");
        }
        if (("restricted".equals(current) && !Set.of("restricted", "disabled").contains(target))
                || ("candidate".equals(current) && "active".equals(target))) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "请通过检查修复并启用，不能直接修改为已启用");
        }
    }

    private TbInspirationChannel requireChannel(Long channelId) {
        if (channelId == null || channelId <= 0L) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
        TbInspirationChannel channel = channelMapper.selectById(channelId);
        if (channel == null) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        return channel;
    }

    private TbInspirationPlatform requireTargetPlatform(Long platformId) {
        if (platformId == null || platformId <= 0L) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "System 目录渠道必须归属平台");
        }
        TbInspirationPlatform platform = platformMapper.selectById(platformId);
        if (platform == null) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND, "目标平台不存在");
        }
        return platform;
    }

    private void requireUniqueChannelKey(String channelKey, Long excludeChannelId) {
        var query = Wrappers.<TbInspirationChannel>lambdaQuery()
                .eq(TbInspirationChannel::getSourceScope, SYSTEM_SCOPE)
                .eq(TbInspirationChannel::getChannelKey, channelKey);
        if (excludeChannelId != null) {
            query.ne(TbInspirationChannel::getId, excludeChannelId);
        }
        if (channelMapper.selectCount(query) > 0L) {
            throw new BusinessException(Code.INSP_DUPLICATE_IDENTITY, "Channel Key 已存在");
        }
    }

    private void requireUniqueSourceIdentity(
            String sourceUrlHash,
            String sourceUrl,
            Long excludeChannelId,
            String sourceKind,
            Boolean subscriptionEnabled,
            String sourceScope,
            Long workspaceId
    ) {
        if (clean(sourceUrlHash).isBlank()
                || !"rss".equals(normalizeEnum(sourceKind))
                || !Boolean.TRUE.equals(subscriptionEnabled)) {
            return;
        }
        var query = Wrappers.<TbInspirationChannel>lambdaQuery()
                .eq(TbInspirationChannel::getSourceScope, sourceScope)
                .eq("workspace".equals(sourceScope), TbInspirationChannel::getWorkspaceId, workspaceId)
                .eq(TbInspirationChannel::getSourceKind, "rss")
                .eq(TbInspirationChannel::getEntryType, EXECUTABLE_ENTRY)
                .and(identity -> {
                    identity.eq(TbInspirationChannel::getSourceUrlHash, sourceUrlHash);
                    if (sourceUrl.startsWith("rsshub://")) {
                        identity.or(route -> route
                                .apply("COALESCE(f_config_json ->> 'runtimeProviderType', f_config_json ->> 'providerType') = 'rsshub'")
                                .apply("COALESCE(f_config_json ->> 'route', f_config_json ->> 'routeTemplate') = {0}",
                                        "/" + sourceUrl.substring("rsshub://".length())));
                    }
                });
        if (excludeChannelId != null) {
            query.ne(TbInspirationChannel::getId, excludeChannelId);
        }
        if (channelMapper.selectCount(query) > 0L) {
            throw new BusinessException(Code.INSP_DUPLICATE_IDENTITY, "规范来源 URL 已对应其他 System 订阅渠道");
        }
    }

    private void requirePrimaryHotlistAvailable(
            Long platformId,
            Boolean primaryHotlist,
            Boolean hotlistEnabled,
            Long excludeChannelId
    ) {
        if (!Boolean.TRUE.equals(primaryHotlist)) {
            return;
        }
        if (platformId == null) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "平台主热榜必须归属平台");
        }
        if (!Boolean.TRUE.equals(hotlistEnabled)) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED);
        }
        var query = Wrappers.<TbInspirationChannel>lambdaQuery()
                .eq(TbInspirationChannel::getPlatformId, platformId)
                .eq(TbInspirationChannel::getPrimaryHotlist, true)
                .eq(TbInspirationChannel::getHotlistEnabled, true);
        if (excludeChannelId != null) {
            query.ne(TbInspirationChannel::getId, excludeChannelId);
        }
        if (channelMapper.selectCount(query) > 0L) {
            throw new BusinessException(Code.INSP_DUPLICATE_IDENTITY, "一个平台只能有一个主热榜渠道");
        }
    }

    private List<InspirationAdminFieldChangeVO> channelChanges(
            TbInspirationChannel current,
            InspirationAdminChannelUpdateForm form
    ) {
        List<InspirationAdminFieldChangeVO> changes = new ArrayList<>();
        addChange(changes, "platformId", "所属平台", current.getPlatformId(), form.getPlatformId(), true);
        addChange(changes, "channelName", "渠道名称", current.getChannelName(), clean(form.getChannelName()), false);
        addChange(changes, "channelDescription", "渠道说明", current.getChannelDescription(), clean(form.getChannelDescription()), false);
        addChange(changes, "sourceKind", "来源形式", current.getSourceKind(), normalizeEnum(form.getSourceKind()), true);
        addChange(changes, "hotlistEnabled", "热榜能力", current.getHotlistEnabled(), form.getHotlistEnabled(), true);
        addChange(changes, "subscriptionEnabled", "订阅能力", current.getSubscriptionEnabled(), form.getSubscriptionEnabled(), true);
        addChange(changes, "recommendedInspirationType", "推荐灵感类型", current.getRecommendedInspirationType(), normalizeEnum(form.getRecommendedInspirationType()), false);
        addChange(changes, "entryType", "目录类型", current.getEntryType(), normalizeEnum(form.getEntryType()), true);
        addChange(changes, "primaryHotlist", "平台主榜", current.getPrimaryHotlist(), form.getPrimaryHotlist(), true);
        addChange(changes, "hotlistCatalogVisible", "热榜目录可见", current.getHotlistCatalogVisible(), form.getHotlistCatalogVisible(), true);
        addChange(changes, "subscriptionCatalogVisible", "订阅目录可见", current.getSubscriptionCatalogVisible(), form.getSubscriptionCatalogVisible(), true);
        addChange(changes, "followable", "允许新关注", current.getFollowable(), form.getFollowable(), true);
        addChange(changes, "collectPolicy", "采集策略", current.getCollectPolicy(), normalizeEnum(form.getCollectPolicy()), false);
        addChange(changes, "collectMode", "采集模式", current.getCollectMode(), normalizeEnum(form.getCollectMode()), true);
        addChange(changes, "adapterCode", "Adapter", current.getAdapterCode(), clean(form.getAdapterCode()), true);
        addChange(changes, "sourceUrl", "来源地址", current.getSourceUrl(), normalizeSourceUrl(form.getSourceUrl()), true);
        addChange(changes, "homeUrl", "渠道主页", current.getHomeUrl(), clean(form.getHomeUrl()), false);
        addChange(changes, "templateSchemaJson", "参数 Schema", current.getTemplateSchemaJson(), requireJsonObject(form.getTemplateSchemaJson(), "参数 Schema"), true);
        addChange(changes, "configJson", "采集配置", current.getConfigJson(), requireJsonObject(form.getConfigJson(), "采集配置"), true);
        changes.addAll(configSchemaService.configChanges(current.getConfigJson(), form.getConfigJson(),
                current.getCollectMode(), current.getEntryType(), current.getAdapterCode()));
        addChange(changes, "refreshIntervalSeconds", "采集间隔", current.getRefreshIntervalSeconds(), form.getRefreshIntervalSeconds(), false);
        addChange(changes, "priority", "调度优先级", current.getPriority(), form.getPriority(), false);
        addChange(changes, "lifecycleStatus", "生命周期", current.getLifecycleStatus(), normalizeEnum(form.getLifecycleStatus()), true);
        addChange(changes, "complianceStatus", "合规状态", current.getComplianceStatus(), normalizeEnum(form.getComplianceStatus()), true);
        addChange(changes, "manualRequired", "人工介入", current.getManualRequired(), form.getManualRequired(), true);
        addChange(changes, "manualRequiredReason", "人工原因", current.getManualRequiredReason(), normalizeManualReason(form), true);
        addChange(changes, "heatWeight", "渠道热度权重", current.getHeatWeight(), form.getHeatWeight(), true);
        addChange(changes, "sortWeight", "目录排序", current.getSortWeight(), form.getSortWeight(), false);
        return changes;
    }

    private InspirationAdminFieldChangeVO serviceChange(String code, String name, String before, String after) {
        return InspirationAdminFieldChangeVO.builder().fieldCode(code).fieldName(name)
                .beforeValue(before).afterValue(after).highRisk(!Objects.equals(before, after)).build();
    }

    private boolean rebuildRequired(List<InspirationAdminFieldChangeVO> changes) {
        Set<String> rebuildFields = Set.of(
                "platformId", "sourceKind", "hotlistEnabled", "subscriptionEnabled", "primaryHotlist",
                "collectMode", "adapterCode", "sourceUrl", "configJson", "heatWeight"
        );
        return changes.stream().map(InspirationAdminFieldChangeVO::getFieldCode).anyMatch(rebuildFields::contains);
    }

    private String riskLevel(boolean highRisk, boolean rebuildRequired, long subscriptionCount) {
        if (subscriptionCount > 0L && highRisk) {
            return "high";
        }
        if (highRisk || rebuildRequired) {
            return "medium";
        }
        return "low";
    }

    private String channelPayloadHash(InspirationAdminChannelUpdateForm form) {
        ObjectNode payload = JsonPayloads.objectNode();
        payload.put("channelId", form.getChannelId());
        payload.put("version", form.getVersion());
        payload.put("platformId", form.getPlatformId());
        payload.put("channelName", clean(form.getChannelName()));
        payload.put("channelDescription", clean(form.getChannelDescription()));
        payload.put("sourceKind", normalizeEnum(form.getSourceKind()));
        payload.put("hotlistEnabled", Boolean.TRUE.equals(form.getHotlistEnabled()));
        payload.put("subscriptionEnabled", Boolean.TRUE.equals(form.getSubscriptionEnabled()));
        payload.put("recommendedInspirationType", normalizeEnum(form.getRecommendedInspirationType()));
        payload.put("entryType", normalizeEnum(form.getEntryType()));
        payload.put("primaryHotlist", Boolean.TRUE.equals(form.getPrimaryHotlist()));
        payload.put("hotlistCatalogVisible", Boolean.TRUE.equals(form.getHotlistCatalogVisible()));
        payload.put("subscriptionCatalogVisible", Boolean.TRUE.equals(form.getSubscriptionCatalogVisible()));
        payload.put("followable", Boolean.TRUE.equals(form.getFollowable()));
        payload.put("collectPolicy", normalizeEnum(form.getCollectPolicy()));
        payload.put("collectMode", normalizeEnum(form.getCollectMode()));
        payload.put("adapterCode", clean(form.getAdapterCode()));
        payload.put("sourceUrl", normalizeSourceUrl(form.getSourceUrl()));
        payload.put("homeUrl", clean(form.getHomeUrl()));
        payload.set("templateSchema", JsonPayloads.parseJson(requireJsonObject(form.getTemplateSchemaJson(), "参数 Schema")));
        payload.set("config", JsonPayloads.parseJson(requireJsonObject(form.getConfigJson(), "采集配置")));
        payload.put("refreshIntervalSeconds", form.getRefreshIntervalSeconds());
        payload.put("priority", form.getPriority());
        payload.put("lifecycleStatus", normalizeEnum(form.getLifecycleStatus()));
        payload.put("complianceStatus", normalizeEnum(form.getComplianceStatus()));
        payload.put("manualRequired", Boolean.TRUE.equals(form.getManualRequired()));
        payload.put("manualRequiredReason", normalizeManualReason(form));
        payload.put("heatWeight", form.getHeatWeight());
        payload.put("sortWeight", form.getSortWeight());
        return hotspotCacheService.queryHash(payload);
    }

    private ObjectNode createAuditSummary(
            TbInspirationChannel before,
            TbInspirationChannel after,
            String reason,
            String previewToken
    ) {
        ObjectNode summary = JsonPayloads.objectNode();
        summary.put("reason", clean(reason));
        summary.put("previewToken", clean(previewToken));
        summary.set("before", channelAuditSnapshot(before));
        summary.set("after", channelAuditSnapshot(after));
        return summary;
    }

    private ObjectNode channelAuditSnapshot(TbInspirationChannel channel) {
        ObjectNode node = JsonPayloads.objectNode();
        if (channel == null) {
            return node;
        }
        node.put("channelId", channel.getId());
        node.put("channelKey", clean(channel.getChannelKey()));
        node.put("platformId", channel.getPlatformId());
        node.put("channelName", clean(channel.getChannelName()));
        node.put("sourceKind", clean(channel.getSourceKind()));
        node.put("collectMode", clean(channel.getCollectMode()));
        node.put("hotlistEnabled", Boolean.TRUE.equals(channel.getHotlistEnabled()));
        node.put("subscriptionEnabled", Boolean.TRUE.equals(channel.getSubscriptionEnabled()));
        node.put("hotlistCatalogVisible", Boolean.TRUE.equals(channel.getHotlistCatalogVisible()));
        node.put("subscriptionCatalogVisible", Boolean.TRUE.equals(channel.getSubscriptionCatalogVisible()));
        node.put("followable", Boolean.TRUE.equals(channel.getFollowable()));
        node.put("lifecycleStatus", clean(channel.getLifecycleStatus()));
        node.put("complianceStatus", clean(channel.getComplianceStatus()));
        node.put("manualRequired", Boolean.TRUE.equals(channel.getManualRequired()));
        node.put("heatWeight", channel.getHeatWeight());
        node.put("version", channel.getVersion());
        node.put("configHash", channel.getConfigHash());
        node.put("templateVersion", channel.getTemplateVersion());
        node.put("sourceUrlHash", channel.getSourceUrlHash());
        return node;
    }

    private void addChange(
            List<InspirationAdminFieldChangeVO> changes,
            String code,
            String name,
            Object before,
            Object after,
            boolean highRisk
    ) {
        if (!changed(before, after)) {
            return;
        }
        changes.add(InspirationAdminFieldChangeVO.builder()
                .fieldCode(code)
                .fieldName(name)
                .beforeValue(Set.of("sourceUrl", "configJson", "templateSchemaJson").contains(code) ? "已配置（不回显）" : value(before))
                .afterValue(Set.of("sourceUrl", "configJson", "templateSchemaJson").contains(code) ? "已修改（不回显）" : value(after))
                .highRisk(highRisk)
                .build());
    }

    private boolean changed(Object before, Object after) {
        if (before instanceof BigDecimal left && after instanceof BigDecimal right) {
            return left.compareTo(right) != 0;
        }
        return !Objects.equals(value(before), value(after));
    }

    private String value(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private String requireJsonObject(String value, String label) {
        JsonNode node = JsonPayloads.parseJson(clean(value).isBlank() ? "{}" : value);
        if (node == null || !node.isObject()) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, label + "必须是 JSON 对象");
        }
        return JsonPayloads.toJsonString(node);
    }

    private boolean configReady(InspirationAdminChannelCreateForm form, String sourceUrl) {
        if (!EXECUTABLE_ENTRY.equals(normalizeEnum(form.getEntryType()))) {
            return true;
        }
        if ("adapter".equals(normalizeEnum(form.getCollectMode()))) {
            return !clean(form.getAdapterCode()).isBlank();
        }
        return !sourceUrl.isBlank();
    }

    private String normalizeSourceUrl(String value) {
        String text = clean(value);
        return text.isBlank() ? "" : identityService.canonicalSourceUrl(text);
    }

    private String nullableHttpUrl(String value) {
        String text = clean(value);
        return text.isBlank() ? null : text;
    }

    private void validateOptionalHttpUrl(String value, String label) {
        String text = clean(value);
        if (text.isBlank()) {
            return;
        }
        try {
            URI uri = URI.create(text);
            if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    || clean(uri.getHost()).isBlank()) {
                throw new IllegalArgumentException();
            }
        } catch (Exception exception) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, label + "必须是有效 HTTP/HTTPS URL");
        }
    }

    private String normalizeManualReason(InspirationAdminChannelUpdateForm form) {
        return Boolean.TRUE.equals(form.getManualRequired())
                ? normalizeEnum(form.getManualRequiredReason())
                : "none";
    }

    private LocalDateTime manualRequiredTime(TbInspirationChannel current, InspirationAdminChannelUpdateForm form) {
        if (!Boolean.TRUE.equals(form.getManualRequired())) {
            return null;
        }
        if (Boolean.TRUE.equals(current.getManualRequired()) && current.getManualRequiredTime() != null) {
            return current.getManualRequiredTime();
        }
        return LocalDateTime.now(java.time.Clock.systemUTC());
    }

    private void requireVersion(Long actual, Long expected) {
        if (actual == null || expected == null || actual.longValue() != expected.longValue()) {
            throw new BusinessException(Code.INSP_VERSION_CONFLICT);
        }
    }

    private void validateOperator(Long operatorUserId) {
        if (operatorUserId == null || operatorUserId <= 0L) {
            throw new BusinessException(Code.INSP_ADMIN_FORBIDDEN);
        }
    }

    private void requireForm(Object form) {
        if (form == null) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
    }

    private void invalidateAfterCommit() {
        Runnable invalidation = hotspotCacheService::invalidateInspirationCatalogCaches;
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            invalidation.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                invalidation.run();
            }
        });
    }

    private void recordFailure(
            Long operatorUserId,
            Long resourceId,
            String action,
            String beforeStatus,
            RuntimeException exception,
            String objectKey
    ) {
        if (operatorUserId == null || operatorUserId <= 0L) {
            return;
        }
        try {
            ObjectNode summary = JsonPayloads.objectNode();
            summary.put("objectKey", clean(objectKey));
            summary.put("errorType", exception.getClass().getSimpleName());
            auditLogService.recordSystemFailureAction(
                    operatorUserId,
                    "inspiration_channel",
                    resourceId == null ? 0L : resourceId,
                    action,
                    clean(beforeStatus),
                    errorCode(exception),
                    summary
            );
        } catch (RuntimeException ignored) {
            // 失败审计不覆盖原始业务异常。
        }
    }

    private String errorCode(RuntimeException exception) {
        if (exception instanceof BaseException baseException) {
            return String.valueOf(baseException.getCodeInt());
        }
        return String.valueOf(Code.ERROR.getCode());
    }

    private long safeLong(Long value) {
        return value == null ? 0L : value;
    }

    private String normalizeKey(String value) {
        return clean(value).toLowerCase(Locale.ROOT);
    }

    private String normalizeEnum(String value) {
        return clean(value).toLowerCase(Locale.ROOT);
    }

    private String nullableText(String value) {
        String text = clean(value);
        return text.isBlank() ? null : text;
    }

    private String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            if (!clean(value).isBlank()) {
                return clean(value);
            }
        }
        return "";
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
