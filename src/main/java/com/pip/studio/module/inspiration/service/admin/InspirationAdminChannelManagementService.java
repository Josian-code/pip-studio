package com.pip.studio.module.inspiration.service.admin;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BaseException;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDateTime;
import java.time.ZoneId;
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
    private static final Set<String> AUTH_MODES = Set.of(
            "none", "api_key", "bearer_token", "basic", "cookie", "preflight_cookie",
            "manual_cookie", "oauth2", "custom"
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
            requireUniqueSourceIdentity(sourceUrlHash, null, form.getSourceKind(), form.getSubscriptionEnabled());
            requirePrimaryHotlistAvailable(form.getPlatformId(), form.getPrimaryHotlist(), form.getHotlistEnabled(), null);

            String configJson = requireJsonObject(form.getConfigJson(), "采集配置");
            String templateSchemaJson = requireJsonObject(form.getTemplateSchemaJson(), "参数 Schema");
            boolean executable = EXECUTABLE_ENTRY.equals(normalizeEnum(form.getEntryType()));

            TbInspirationChannel channel = new TbInspirationChannel();
            channel.setSourceScope(SYSTEM_SCOPE);
            channel.setWorkspaceId(null);
            channel.setCreatorUserId(null);
            channel.setPlatformId(platform.getId());
            channel.setChannelKey(channelKey);
            channel.setChannelName(clean(form.getChannelName()));
            channel.setChannelDescription(clean(form.getChannelDescription()));
            channel.setIconSourceUrl(nullableText(form.getIconSourceUrl()));
            channel.setIconStorageKey(nullableText(form.getIconStorageKey()));
            channel.setSourceKind(normalizeEnum(form.getSourceKind()));
            channel.setHotlistEnabled(form.getHotlistEnabled());
            channel.setSubscriptionEnabled(form.getSubscriptionEnabled());
            channel.setRecommendedInspirationType(normalizeEnum(form.getRecommendedInspirationType()));
            channel.setEntryType(normalizeEnum(form.getEntryType()));
            channel.setPrimaryHotlist(form.getPrimaryHotlist());
            channel.setTemplateChannelId(null);
            channel.setTemplateVersion(executable ? "none" : "v1");
            channel.setInstanceParameterHash(null);
            channel.setRegionOverride(nullableText(form.getRegionOverride()));
            channel.setLanguageOverride(nullableText(normalizeLanguage(form.getLanguageOverride())));
            channel.setTimezoneOverride(nullableText(form.getTimezoneOverride()));
            channel.setHotlistCatalogVisible(false);
            channel.setSubscriptionCatalogVisible(false);
            channel.setFollowable(false);
            channel.setCollectPolicy(normalizeEnum(form.getCollectPolicy()));
            channel.setCollectMode(normalizeEnum(form.getCollectMode()));
            channel.setAdapterCode(clean(form.getAdapterCode()));
            channel.setAuthMode(normalizeEnum(form.getAuthMode()));
            channel.setSourceUrl(nullableText(sourceUrl));
            channel.setSourceUrlHash(sourceUrlHash);
            channel.setHomeUrl(nullableHttpUrl(form.getHomeUrl()));
            channel.setTemplateSchemaJson(templateSchemaJson);
            channel.setConfigSchemaVersion(clean(form.getConfigSchemaVersion()));
            channel.setConfigStatus(configReady(form, sourceUrl) ? "ready" : "incomplete");
            channel.setConfigHash(identityService.sha256(configJson));
            channel.setConfigJson(configJson);
            channel.setCredentialProfileKey(clean(form.getCredentialProfileKey()));
            channel.setFetchCheckpointJson("{}");
            channel.setRefreshIntervalSeconds(form.getRefreshIntervalSeconds());
            channel.setPriority(form.getPriority());
            channel.setLifecycleStatus("candidate");
            channel.setComplianceStatus("review");
            channel.setComplianceJson("{}");
            channel.setNextCollectTime(LocalDateTime.now(java.time.Clock.systemUTC()));
            channel.setManualRequired(false);
            channel.setManualRequiredReason("none");
            channel.setHeatWeight(form.getHeatWeight());
            channel.setSortWeight(form.getSortWeight());
            channel.setMetaJson("{}");
            channel.setOperatorUserId(operatorUserId);
            channelMapper.insert(channel);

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
                .reasonRequired(reasonRequired(changes))
                .changesJson(JsonPayloads.toJsonString(changes))
                .build();
        String token = previewCacheService.save(snapshot);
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
                .asOfTime(snapshot.getAsOfTime())
                .expiresTime(snapshot.getExpiresTime())
                .build();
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
            List<InspirationAdminFieldChangeVO> changes = channelChanges(current, form);
            boolean highRisk = changes.stream().anyMatch(change -> Boolean.TRUE.equals(change.getHighRisk()));
            boolean requiresReason = reasonRequired(changes);
            if (requiresReason) {
                requireReason(form.getReason());
            }
            if (highRisk) {
                previewCacheService.require(
                        form.getPreviewToken(),
                        "channel",
                        current.getId(),
                        current.getVersion(),
                        channelPayloadHash(form)
                );
            }

            TbInspirationPlatform platform = requireTargetPlatform(form.getPlatformId());
            String sourceUrl = normalizeSourceUrl(form.getSourceUrl());
            String sourceUrlHash = sourceUrl.isBlank() ? null : identityService.sha256(sourceUrl);
            requireUniqueSourceIdentity(
                    sourceUrlHash,
                    current.getId(),
                    form.getSourceKind(),
                    form.getSubscriptionEnabled()
            );
            requirePrimaryHotlistAvailable(
                    platform.getId(),
                    form.getPrimaryHotlist(),
                    form.getHotlistEnabled(),
                    current.getId()
            );
            String configJson = requireJsonObject(form.getConfigJson(), "采集配置");
            String templateSchemaJson = requireJsonObject(form.getTemplateSchemaJson(), "参数 Schema");
            boolean sourceIdentityChanged = changed(current.getSourceUrlHash(), sourceUrlHash)
                    || changed(current.getCollectMode(), normalizeEnum(form.getCollectMode()))
                    || changed(current.getAdapterCode(), clean(form.getAdapterCode()))
                    || changed(current.getConfigHash(), identityService.sha256(configJson));

            int updated = channelMapper.update(null, Wrappers.<TbInspirationChannel>lambdaUpdate()
                    .eq(TbInspirationChannel::getId, current.getId())
                    .eq(TbInspirationChannel::getVersion, form.getVersion())
                    .set(TbInspirationChannel::getPlatformId, platform.getId())
                    .set(TbInspirationChannel::getChannelName, clean(form.getChannelName()))
                    .set(TbInspirationChannel::getChannelDescription, clean(form.getChannelDescription()))
                    .set(TbInspirationChannel::getIconSourceUrl, nullableText(form.getIconSourceUrl()))
                    .set(TbInspirationChannel::getIconStorageKey, nullableText(form.getIconStorageKey()))
                    .set(TbInspirationChannel::getSourceKind, normalizeEnum(form.getSourceKind()))
                    .set(TbInspirationChannel::getHotlistEnabled, form.getHotlistEnabled())
                    .set(TbInspirationChannel::getSubscriptionEnabled, form.getSubscriptionEnabled())
                    .set(TbInspirationChannel::getRecommendedInspirationType, normalizeEnum(form.getRecommendedInspirationType()))
                    .set(TbInspirationChannel::getEntryType, normalizeEnum(form.getEntryType()))
                    .set(TbInspirationChannel::getPrimaryHotlist, form.getPrimaryHotlist())
                    .set(TbInspirationChannel::getRegionOverride, nullableText(form.getRegionOverride()))
                    .set(TbInspirationChannel::getLanguageOverride, nullableText(normalizeLanguage(form.getLanguageOverride())))
                    .set(TbInspirationChannel::getTimezoneOverride, nullableText(form.getTimezoneOverride()))
                    .set(TbInspirationChannel::getHotlistCatalogVisible, form.getHotlistCatalogVisible())
                    .set(TbInspirationChannel::getSubscriptionCatalogVisible, form.getSubscriptionCatalogVisible())
                    .set(TbInspirationChannel::getFollowable, form.getFollowable())
                    .set(TbInspirationChannel::getCollectPolicy, normalizeEnum(form.getCollectPolicy()))
                    .set(TbInspirationChannel::getCollectMode, normalizeEnum(form.getCollectMode()))
                    .set(TbInspirationChannel::getAdapterCode, clean(form.getAdapterCode()))
                    .set(TbInspirationChannel::getAuthMode, normalizeEnum(form.getAuthMode()))
                    .set(TbInspirationChannel::getSourceUrl, nullableText(sourceUrl))
                    .set(TbInspirationChannel::getSourceUrlHash, sourceUrlHash)
                    .set(TbInspirationChannel::getHomeUrl, nullableHttpUrl(form.getHomeUrl()))
                    .set(TbInspirationChannel::getTemplateSchemaJson, templateSchemaJson)
                    .set(TbInspirationChannel::getConfigSchemaVersion, clean(form.getConfigSchemaVersion()))
                    .set(TbInspirationChannel::getConfigHash, identityService.sha256(configJson))
                    .set(TbInspirationChannel::getConfigJson, configJson)
                    .set(TbInspirationChannel::getCredentialProfileKey, clean(form.getCredentialProfileKey()))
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
                    .set(sourceIdentityChanged, TbInspirationChannel::getNextCollectTime,
                            LocalDateTime.now(java.time.Clock.systemUTC()))
                    .setSql("f_version = f_version + 1, f_update_time = CURRENT_TIMESTAMP"));
            if (updated != 1) {
                throw new BusinessException(Code.INSP_VERSION_CONFLICT);
            }
            hotspotItemMapper.markHotspotsDirtyByChannelIds(List.of(current.getId()));

            TbInspirationChannel after = requireChannel(current.getId());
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
        validateCommonFields(
                form.getSourceKind(),
                form.getHotlistEnabled(),
                form.getSubscriptionEnabled(),
                form.getRecommendedInspirationType(),
                form.getEntryType(),
                form.getPrimaryHotlist(),
                false,
                false,
                false,
                form.getCollectPolicy(),
                form.getCollectMode(),
                form.getAdapterCode(),
                form.getAuthMode(),
                form.getCredentialProfileKey(),
                form.getRegionOverride(),
                form.getLanguageOverride(),
                form.getTimezoneOverride(),
                form.getSourceUrl(),
                form.getHomeUrl(),
                form.getRefreshIntervalSeconds(),
                form.getPriority(),
                "candidate",
                "review",
                false,
                "none",
                form.getHeatWeight()
        );
        if (!"none".equals(normalizeEnum(form.getAuthMode()))) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "当前后台尚不创建明文或新的受管凭据，新渠道只能使用 auth_mode=none");
        }
    }

    private void validateUpdateFields(TbInspirationChannel current, InspirationAdminChannelUpdateForm form) {
        if (!SYSTEM_SCOPE.equals(normalizeEnum(current.getSourceScope()))) {
            throw new BusinessException(Code.INSP_SCOPE_PROTECTED, "Workspace 私有渠道不允许通过系统目录编辑接口修改");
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
                form.getAuthMode(),
                form.getCredentialProfileKey(),
                form.getRegionOverride(),
                form.getLanguageOverride(),
                form.getTimezoneOverride(),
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
     * 详情接口不会回显完整来源地址、凭据引用和采集 JSON。编辑请求省略这些字段时保持原值，
     * 避免管理员只修改展示字段却误清空渠道运行配置。
     */
    private void hydrateProtectedUpdateFields(
            TbInspirationChannel current,
            InspirationAdminChannelUpdateForm form
    ) {
        if (form.getIconSourceUrl() == null) {
            form.setIconSourceUrl(current.getIconSourceUrl());
        }
        if (form.getIconStorageKey() == null) {
            form.setIconStorageKey(current.getIconStorageKey());
        }
        if (form.getSourceUrl() == null) {
            form.setSourceUrl(current.getSourceUrl());
        }
        if (form.getTemplateSchemaJson() == null) {
            form.setTemplateSchemaJson(current.getTemplateSchemaJson());
        }
        if (form.getConfigJson() == null) {
            form.setConfigJson(configSchemaService.mergePatch(
                    current.getConfigJson(),
                    form.getConfigPatchJson(),
                    firstNotBlank(form.getCollectMode(), current.getCollectMode()),
                    firstNotBlank(form.getEntryType(), current.getEntryType())
            ));
        } else if (form.getConfigPatchJson() != null && !clean(form.getConfigPatchJson()).isBlank()) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "configJson 与 configPatchJson 不能同时提交");
        }
        if (form.getCredentialProfileKey() == null) {
            form.setCredentialProfileKey(current.getCredentialProfileKey());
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
            String authMode,
            String credentialProfileKey,
            String regionOverride,
            String languageOverride,
            String timezoneOverride,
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
                || !AUTH_MODES.contains(normalizeEnum(authMode))
                || !LIFECYCLE_STATUSES.contains(normalizeEnum(lifecycleStatus))
                || !COMPLIANCE_STATUSES.contains(normalizeEnum(complianceStatus))
                || clean(adapterCode).isBlank()
                || refreshIntervalSeconds == null
                || refreshIntervalSeconds < 60
                || priority == null
                || priority < 0
                || heatWeight == null
                || heatWeight.compareTo(new BigDecimal("0.1000")) < 0
                || heatWeight.compareTo(new BigDecimal("10.0000")) > 0) {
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
        if (Boolean.TRUE.equals(followable)
                && !Boolean.TRUE.equals(subscriptionEnabled)
                && EXECUTABLE_ENTRY.equals(normalizedEntryType)) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "可执行渠道未开启订阅能力时不能允许新订阅");
        }
        if (Boolean.TRUE.equals(subscriptionEnabled)
                && !"rss".equals(normalizeEnum(sourceKind))
                && EXECUTABLE_ENTRY.equals(normalizedEntryType)) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "公共系统订阅渠道当前必须产出 RSS/Atom 契约");
        }
        if (!"none".equals(normalizeEnum(authMode)) && "none".equals(normalizeEnum(credentialProfileKey))) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "认证渠道必须引用已存在的受管凭据");
        }
        if (Boolean.TRUE.equals(manualRequired) && normalizeEnum(manualRequiredReason).equals("none")) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "需要人工介入时必须填写稳定原因码");
        }
        validateOptionalTimezone(timezoneOverride);
        validateOptionalHttpUrl(homeUrl, "渠道主页");
        validateOptionalHttpUrl(sourceUrl, "来源地址");
        if (!clean(regionOverride).isBlank() && clean(regionOverride).length() > 32) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
        if (!clean(languageOverride).isBlank() && clean(languageOverride).length() > 32) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
    }

    private void validateChannelIdentityBoundary(TbInspirationChannel current, InspirationAdminChannelUpdateForm form) {
        JsonNode meta = JsonPayloads.parseJson(current.getMetaJson());
        boolean sharedUserRss = meta != null && meta.path("publicShared").asBoolean(false);
        boolean templateInstance = current.getTemplateChannelId() != null;
        boolean template = !EXECUTABLE_ENTRY.equals(normalizeEnum(current.getEntryType()));

        if (sharedUserRss) {
            if (!Objects.equals(Boolean.TRUE.equals(current.getHotlistEnabled()), Boolean.TRUE.equals(form.getHotlistEnabled()))
                    || !Objects.equals(Boolean.TRUE.equals(current.getSubscriptionEnabled()), Boolean.TRUE.equals(form.getSubscriptionEnabled()))
                    || !Objects.equals(Boolean.TRUE.equals(current.getHotlistCatalogVisible()), Boolean.TRUE.equals(form.getHotlistCatalogVisible()))
                    || !Objects.equals(Boolean.TRUE.equals(current.getSubscriptionCatalogVisible()), Boolean.TRUE.equals(form.getSubscriptionCatalogVisible()))
                    || changed(current.getSourceUrl(), form.getSourceUrl())
                    || changed(current.getCollectMode(), form.getCollectMode())
                    || changed(current.getConfigJson(), requireJsonObject(form.getConfigJson(), "采集配置"))) {
                throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "System 共享用户 RSS 默认只允许纠正平台、名称、图标和运行状态");
            }
        }
        if (templateInstance && (changed(current.getSourceUrl(), form.getSourceUrl())
                || changed(current.getEntryType(), form.getEntryType())
                || changed(current.getSourceKind(), form.getSourceKind())
                || changed(current.getCollectMode(), form.getCollectMode())
                || changed(current.getConfigJson(), requireJsonObject(form.getConfigJson(), "采集配置")))) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "模板实例的参数、规范来源和模板身份不允许普通编辑");
        }
        if (template && !normalizeEnum(current.getEntryType()).equals(normalizeEnum(form.getEntryType()))) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "参数模板的目录类型不允许普通编辑修改");
        }
    }

    private void validateDiscoverability(TbInspirationChannel current, InspirationAdminChannelUpdateForm form) {
        boolean visible = Boolean.TRUE.equals(form.getHotlistCatalogVisible())
                || Boolean.TRUE.equals(form.getSubscriptionCatalogVisible());
        if (!visible) {
            return;
        }
        boolean executable = EXECUTABLE_ENTRY.equals(normalizeEnum(form.getEntryType()));
        if (executable && (!"active".equals(normalizeEnum(form.getLifecycleStatus()))
                || !"ready".equals(normalizeEnum(current.getConfigStatus()))
                || !"allowed".equals(normalizeEnum(form.getComplianceStatus()))
                || Boolean.TRUE.equals(form.getManualRequired()))) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "只有激活、配置就绪、合规允许且无人工阻塞的渠道才能进入公共目录");
        }
    }

    private void validateLifecycleTransition(String currentStatus, String targetStatus) {
        String current = normalizeEnum(currentStatus);
        String target = normalizeEnum(targetStatus);
        if ("disabled".equals(current) && !"disabled".equals(target)) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "停用渠道本期不允许直接恢复");
        }
        if ("restricted".equals(current) && "active".equals(target)) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "受限渠道必须先回到候选状态并重新验证");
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
        if ("disabled".equals(normalizeEnum(platform.getLifecycleStatus()))) {
            throw new BusinessException(Code.INSP_STATE_NOT_ALLOWED, "停用平台不能作为渠道归属");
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
            Long excludeChannelId,
            String sourceKind,
            Boolean subscriptionEnabled
    ) {
        if (clean(sourceUrlHash).isBlank()
                || !"rss".equals(normalizeEnum(sourceKind))
                || !Boolean.TRUE.equals(subscriptionEnabled)) {
            return;
        }
        var query = Wrappers.<TbInspirationChannel>lambdaQuery()
                .eq(TbInspirationChannel::getSourceScope, SYSTEM_SCOPE)
                .eq(TbInspirationChannel::getSourceKind, "rss")
                .eq(TbInspirationChannel::getSubscriptionEnabled, true)
                .eq(TbInspirationChannel::getEntryType, EXECUTABLE_ENTRY)
                .eq(TbInspirationChannel::getSourceUrlHash, sourceUrlHash);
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
        addChange(changes, "iconSourceUrl", "图标", current.getIconSourceUrl(), clean(form.getIconSourceUrl()), false);
        addChange(changes, "iconStorageKey", "图标存储", current.getIconStorageKey(), clean(form.getIconStorageKey()), false);
        addChange(changes, "sourceKind", "来源形式", current.getSourceKind(), normalizeEnum(form.getSourceKind()), true);
        addChange(changes, "hotlistEnabled", "热榜能力", current.getHotlistEnabled(), form.getHotlistEnabled(), true);
        addChange(changes, "subscriptionEnabled", "订阅能力", current.getSubscriptionEnabled(), form.getSubscriptionEnabled(), true);
        addChange(changes, "recommendedInspirationType", "推荐灵感类型", current.getRecommendedInspirationType(), normalizeEnum(form.getRecommendedInspirationType()), false);
        addChange(changes, "entryType", "目录类型", current.getEntryType(), normalizeEnum(form.getEntryType()), true);
        addChange(changes, "primaryHotlist", "平台主榜", current.getPrimaryHotlist(), form.getPrimaryHotlist(), true);
        addChange(changes, "regionOverride", "地区覆盖", current.getRegionOverride(), clean(form.getRegionOverride()), false);
        addChange(changes, "languageOverride", "语言覆盖", current.getLanguageOverride(), normalizeLanguage(form.getLanguageOverride()), false);
        addChange(changes, "timezoneOverride", "时区覆盖", current.getTimezoneOverride(), clean(form.getTimezoneOverride()), false);
        addChange(changes, "hotlistCatalogVisible", "热榜目录可见", current.getHotlistCatalogVisible(), form.getHotlistCatalogVisible(), true);
        addChange(changes, "subscriptionCatalogVisible", "订阅目录可见", current.getSubscriptionCatalogVisible(), form.getSubscriptionCatalogVisible(), true);
        addChange(changes, "followable", "允许新订阅", current.getFollowable(), form.getFollowable(), true);
        addChange(changes, "collectPolicy", "采集策略", current.getCollectPolicy(), normalizeEnum(form.getCollectPolicy()), false);
        addChange(changes, "collectMode", "采集模式", current.getCollectMode(), normalizeEnum(form.getCollectMode()), true);
        addChange(changes, "adapterCode", "Adapter", current.getAdapterCode(), clean(form.getAdapterCode()), true);
        addChange(changes, "authMode", "认证模式", current.getAuthMode(), normalizeEnum(form.getAuthMode()), true);
        addChange(changes, "sourceUrl", "来源地址", current.getSourceUrl(), normalizeSourceUrl(form.getSourceUrl()), true);
        addChange(changes, "homeUrl", "渠道主页", current.getHomeUrl(), clean(form.getHomeUrl()), false);
        addChange(changes, "templateSchemaJson", "参数 Schema", current.getTemplateSchemaJson(), requireJsonObject(form.getTemplateSchemaJson(), "参数 Schema"), true);
        addChange(changes, "configSchemaVersion", "配置结构版本", current.getConfigSchemaVersion(), clean(form.getConfigSchemaVersion()), true);
        addChange(changes, "configJson", "采集配置", current.getConfigJson(), requireJsonObject(form.getConfigJson(), "采集配置"), true);
        addChange(changes, "credentialProfileKey", "凭据引用", current.getCredentialProfileKey(), clean(form.getCredentialProfileKey()), true);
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

    private boolean reasonRequired(List<InspirationAdminFieldChangeVO> changes) {
        return changes.stream().anyMatch(change -> Boolean.TRUE.equals(change.getHighRisk())
                || "recommendedInspirationType".equals(change.getFieldCode())
                || "collectPolicy".equals(change.getFieldCode())
                || "refreshIntervalSeconds".equals(change.getFieldCode())
                || "priority".equals(change.getFieldCode()));
    }

    private boolean rebuildRequired(List<InspirationAdminFieldChangeVO> changes) {
        Set<String> rebuildFields = Set.of(
                "platformId", "sourceKind", "hotlistEnabled", "subscriptionEnabled", "primaryHotlist",
                "collectMode", "adapterCode", "sourceUrl", "configSchemaVersion", "configJson", "heatWeight"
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
        payload.put("iconSourceUrl", clean(form.getIconSourceUrl()));
        payload.put("iconStorageKey", clean(form.getIconStorageKey()));
        payload.put("sourceKind", normalizeEnum(form.getSourceKind()));
        payload.put("hotlistEnabled", Boolean.TRUE.equals(form.getHotlistEnabled()));
        payload.put("subscriptionEnabled", Boolean.TRUE.equals(form.getSubscriptionEnabled()));
        payload.put("recommendedInspirationType", normalizeEnum(form.getRecommendedInspirationType()));
        payload.put("entryType", normalizeEnum(form.getEntryType()));
        payload.put("primaryHotlist", Boolean.TRUE.equals(form.getPrimaryHotlist()));
        payload.put("regionOverride", clean(form.getRegionOverride()));
        payload.put("languageOverride", normalizeLanguage(form.getLanguageOverride()));
        payload.put("timezoneOverride", clean(form.getTimezoneOverride()));
        payload.put("hotlistCatalogVisible", Boolean.TRUE.equals(form.getHotlistCatalogVisible()));
        payload.put("subscriptionCatalogVisible", Boolean.TRUE.equals(form.getSubscriptionCatalogVisible()));
        payload.put("followable", Boolean.TRUE.equals(form.getFollowable()));
        payload.put("collectPolicy", normalizeEnum(form.getCollectPolicy()));
        payload.put("collectMode", normalizeEnum(form.getCollectMode()));
        payload.put("adapterCode", clean(form.getAdapterCode()));
        payload.put("authMode", normalizeEnum(form.getAuthMode()));
        payload.put("sourceUrl", normalizeSourceUrl(form.getSourceUrl()));
        payload.put("homeUrl", clean(form.getHomeUrl()));
        payload.set("templateSchema", JsonPayloads.parseJson(requireJsonObject(form.getTemplateSchemaJson(), "参数 Schema")));
        payload.put("configSchemaVersion", clean(form.getConfigSchemaVersion()));
        payload.set("config", JsonPayloads.parseJson(requireJsonObject(form.getConfigJson(), "采集配置")));
        payload.put("credentialProfileKey", clean(form.getCredentialProfileKey()));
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
                .beforeValue(value(before))
                .afterValue(value(after))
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
        return text.isBlank() ? "" : identityService.canonicalUrl(text);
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

    private void validateOptionalTimezone(String value) {
        String timezone = clean(value);
        if (timezone.isBlank()) {
            return;
        }
        try {
            ZoneId.of(timezone);
        } catch (Exception exception) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "渠道时区必须使用有效 IANA 时区");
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

    private void requireReason(String reason) {
        if (clean(reason).isBlank()) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "该变更必须填写原因");
        }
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

    private String normalizeLanguage(String value) {
        return clean(value).toLowerCase(Locale.ROOT).replace('_', '-');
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
