package com.pip.studio.module.inspiration.service.subscription;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.model.form.InspirationFollowCreateForm;
import com.pip.studio.module.inspiration.model.form.InspirationSubscriptionSettingsForm;
import com.pip.studio.module.inspiration.model.vo.InspirationFollowVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Set;

/**
 * 用户自定义订阅持久化服务。网络校验必须在调用本服务前完成。
 */
@Service
@RequiredArgsConstructor
public class InspirationCustomSubscriptionPersistenceService {

    private static final Set<String> INSPIRATION_TYPES =
            Set.of("article", "social", "image", "audio", "video");

    private final TbInspirationChannelMapper channelMapper;
    private final HotspotIdentityService identityService;
    private final InspirationFollowService followService;
    private final InspirationSubscriptionSourceScopePolicy sourceScopePolicy;
    private com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService configService;

    /** 只为新来源应用系统默认间隔，不覆盖已存在渠道或模板的专属参数。 */
    @org.springframework.beans.factory.annotation.Autowired
    public void setConfigService(com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService service) {
        this.configService = service;
    }

    /** 用户新增的统一门禁，预览入口和最终持久化均复查；不影响管理员目录工具。 */
    public void requireSourceCreation(boolean opml) {
        if (configService != null) configService.requireUserSourceCreation(opml);
    }

    private int defaultRefreshIntervalSeconds() {
        return configService == null ? com.pip.studio.module.inspiration.service.ops.InspirationConfigPolicy
                .effective("subscription", null).path("defaultRefreshIntervalSeconds").asInt()
                : configService.integer("subscription", "defaultRefreshIntervalSeconds");
    }
    private Clock clock = Clock.systemUTC();

    /**
     * 注入统一 UTC 时钟，确保新订阅渠道可以立即进入到期调度。
     */
    @Autowired(required = false)
    public void setClock(Clock clock) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    /**
     * 优先复用 System RSS，否则在当前 Workspace 创建或复用，并建立用户关注关系。
     */
    @Transactional(rollbackFor = Exception.class)
    public InspirationFollowVO createOrReuse(
            WorkspaceRequestContext context,
            String normalizedUrl,
            String name,
            String inspirationType,
            String homeUrl
    ) {
        return createOrReuseFeed(
                context,
                normalizedUrl,
                name,
                inspirationType,
                homeUrl,
                "none",
                null,
                JsonPayloads.objectNode()
        );
    }

    @Transactional(rollbackFor = Exception.class)
    public InspirationFollowVO createOrReuse(WorkspaceRequestContext context, String normalizedUrl,
            String name, String inspirationType, String homeUrl, InspirationSubscriptionSettingsForm settings,
            JsonNode metadata) {
        settings.validateSettings();
        return createOrReuseFeed(context, normalizedUrl, name, inspirationType, homeUrl, "none", settings, metadata);
    }

    /**
     * OPML 导入时创建或复用 RSS 频道。该方法不做同步联网校验，后续由首次激活计划受控采集。
     */
    @Transactional(rollbackFor = Exception.class)
    public InspirationFollowVO createOrReuseImportedFeed(
            WorkspaceRequestContext context,
            String normalizedUrl,
            String name,
            String inspirationType,
            String homeUrl,
            String activationPlanId
    ) {
        requireSourceCreation(true);
        return createOrReuseFeed(
                context,
                normalizedUrl,
                name,
                inspirationType,
                homeUrl,
                activationPlanId,
                null,
                JsonPayloads.objectNode()
        );
    }

    @Transactional(rollbackFor = Exception.class)
    public InspirationFollowVO createOrReuseImportedSubscription(WorkspaceRequestContext context, String normalizedUrl,
            String name, String inspirationType, String homeUrl, String activationPlanId,
            InspirationSubscriptionSettingsForm settings) {
        requireSourceCreation(true);
        settings.validateSettings();
        return createOrReuseFeed(context, normalizedUrl, name, inspirationType, homeUrl, activationPlanId, settings,
                JsonPayloads.objectNode());
    }

    /**
     * 创建或复用系统参数模板的隐藏可执行实例，并创建当前用户的订阅关系。
     *
     * @param context                当前 Workspace 请求上下文
     * @param template               系统参数模板
     * @param normalizedUrl          验证后的规范 Feed URL
     * @param name                   实例频道名称
     * @param inspirationType        用户选择的灵感类型
     * @param homeUrl                实例主页
     * @param instanceParameterHash  规范参数摘要
     * @param instanceParametersJson 规范参数 JSON
     * @return 创建或复用后的关注关系
     */
    @Transactional(rollbackFor = Exception.class)
    public InspirationFollowVO createOrReuseTemplateInstance(
            WorkspaceRequestContext context,
            TbInspirationChannel template,
            String normalizedUrl,
            String name,
            String inspirationType,
            String homeUrl,
            String instanceParameterHash,
            String instanceParametersJson
    ) {
        return createOrReuseTemplateInstance(context, template, normalizedUrl, name, inspirationType, homeUrl,
                instanceParameterHash, instanceParametersJson, null, JsonPayloads.objectNode());
    }

    @Transactional(rollbackFor = Exception.class)
    public InspirationFollowVO createOrReuseTemplateInstance(WorkspaceRequestContext context, TbInspirationChannel template,
            String normalizedUrl, String name, String inspirationType, String homeUrl, String instanceParameterHash,
            String instanceParametersJson, InspirationSubscriptionSettingsForm settings, JsonNode metadata) {
        requireSourceCreation(false);
        if (settings != null) settings.validateSettings();
        HotspotSubscriptionProviderProperties.templateSourceConfig(normalizedUrl, name,
                JsonPayloads.parseJson(template.getConfigJson()), JsonPayloads.parseJson(instanceParametersJson));
        String sourceUrlHash = identityService.sha256(normalizedUrl);
        boolean workspacePrivate = sourceScopePolicy.requiresWorkspaceScope(normalizedUrl);
        channelMapper.lockCustomSourceUrl(lockKey(context, sourceUrlHash, workspacePrivate));
        TbInspirationChannel channel = existingCustomChannel(context, normalizedUrl, sourceUrlHash);
        if (channel == null) {
            channel = channelMapper.selectOne(new LambdaQueryWrapper<TbInspirationChannel>()
                    .eq(TbInspirationChannel::getTemplateChannelId, template.getId())
                    .eq(TbInspirationChannel::getInstanceParameterHash, instanceParameterHash)
                    .eq(TbInspirationChannel::getSourceScope, workspacePrivate ? "workspace" : "system")
                    .eq(workspacePrivate, TbInspirationChannel::getWorkspaceId, context.getWorkspaceId())
                    .isNull(!workspacePrivate, TbInspirationChannel::getWorkspaceId)
                    .last("limit 1"));
        }
        if (channel == null) {
            channel = newTemplateInstanceChannel(
                    context,
                    template,
                    normalizedUrl,
                    name,
                    homeUrl,
                    sourceUrlHash,
                    instanceParameterHash,
                    instanceParametersJson
            );
            if (workspacePrivate) {
                applyWorkspaceScope(context, channel, "用户创建的 Workspace 私有参数订阅频道");
            }
            applyFeedMetadata(channel, metadata);
            channelMapper.insert(channel);
        }
        return follow(context, channel, inspirationType, "none", settings);
    }

    private InspirationFollowVO createOrReuseFeed(
            WorkspaceRequestContext context,
            String normalizedUrl,
            String name,
            String inspirationType,
            String homeUrl,
            String activationPlanId,
            InspirationSubscriptionSettingsForm settings,
            JsonNode metadata
    ) {
        requireSourceCreation(false);

        HotspotSubscriptionProviderProperties.sourceConfig(normalizedUrl, "");
        String sourceUrlHash = identityService.sha256(normalizedUrl);
        TbInspirationChannel channel = existingCustomChannel(context, normalizedUrl, sourceUrlHash);
        if (channel == null) {
            channel = newCustomChannel(
                    context,
                    normalizedUrl,
                    name,
                    inspirationType,
                    homeUrl,
                    sourceUrlHash
            );
            applyFeedMetadata(channel, metadata);
            channelMapper.insert(channel);
        }
        return follow(context, channel, inspirationType, activationPlanId, settings);
    }

    private void applyFeedMetadata(TbInspirationChannel channel, JsonNode metadata) {
        if (metadata == null) return;
        String description = metadata.path("description").asText("");
        if (!description.isBlank()) channel.setChannelDescription(description);
        String iconUrl = metadata.path("iconUrl").asText("");
        if (iconUrl.matches("(?i)^https?://.*")) channel.setIconSourceUrl(iconUrl);
    }

    private TbInspirationChannel existingCustomChannel(
            WorkspaceRequestContext context,
            String normalizedUrl,
            String sourceUrlHash
    ) {
        channelMapper.lockCustomSourceUrl(lockKey(context, sourceUrlHash, true));
        if (!sourceScopePolicy.requiresWorkspaceScope(normalizedUrl)) {
            TbInspirationChannel systemChannel = channelMapper.selectOne(
                    new LambdaQueryWrapper<TbInspirationChannel>()
                            .eq(TbInspirationChannel::getSourceScope, "system")
                            .isNull(TbInspirationChannel::getWorkspaceId)
                            .eq(TbInspirationChannel::getEntryType, "executable_channel")
                            .and(source -> {
                                source.eq(TbInspirationChannel::getSourceUrlHash, sourceUrlHash);
                                if (normalizedUrl.startsWith("rsshub://")) {
                                    source.or(route -> route
                                            .apply("f_config_json ->> 'providerType' = 'rsshub'")
                                            .apply("COALESCE(f_config_json ->> 'route', f_config_json ->> 'routeTemplate') = {0}",
                                                    "/" + normalizedUrl.substring("rsshub://".length())));
                                }
                            })
                            .eq(TbInspirationChannel::getSourceKind, "rss")
                            .orderByAsc(TbInspirationChannel::getId)
                            .last("limit 1")
            );
            // 不过滤停用、封禁或关闭订阅的已有来源，由关注服务拒绝，避免新建副本绕过治理。
            if (systemChannel != null) {
                return systemChannel;
            }
        }
        return channelMapper.selectOne(
                new LambdaQueryWrapper<TbInspirationChannel>()
                        .eq(TbInspirationChannel::getSourceScope, "workspace")
                        .eq(TbInspirationChannel::getWorkspaceId, context.getWorkspaceId())
                        .eq(TbInspirationChannel::getSourceUrlHash, sourceUrlHash)
                        .last("limit 1")
        );
    }

    private String lockKey(
            WorkspaceRequestContext context,
            String sourceUrlHash,
            boolean workspacePrivate
    ) {
        return workspacePrivate
                ? "inspiration-workspace-source:" + context.getWorkspaceId() + ":" + sourceUrlHash
                : "inspiration-public-rss:" + sourceUrlHash;
    }

    private void applyWorkspaceScope(
            WorkspaceRequestContext context,
            TbInspirationChannel channel,
            String description
    ) {
        channel.setSourceScope("workspace");
        channel.setWorkspaceId(context.getWorkspaceId());
        channel.setCreatorUserId(context.getOperatorUserId());
        channel.setChannelDescription(description);
        ObjectNode meta = JsonPayloads.objectNode();
        meta.setAll((ObjectNode) JsonPayloads.parseJson(channel.getMetaJson()));
        meta.put("customRss", true);
        meta.put("publicShared", false);
        meta.put("workspacePrivate", true);
        channel.setMetaJson(JsonPayloads.toJsonString(meta));
    }

    private TbInspirationChannel newCustomChannel(
            WorkspaceRequestContext context,
            String normalizedUrl,
            String name,
            String inspirationType,
            String homeUrl,
            String sourceUrlHash
    ) {
        ObjectNode config = HotspotSubscriptionProviderProperties.sourceConfig(normalizedUrl, name);
        config.put("queryMatched", false);
        String configJson = JsonPayloads.toJsonString(config);
        LocalDateTime now = utcNow();

        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setSourceScope("workspace");
        channel.setWorkspaceId(context.getWorkspaceId());
        channel.setCreatorUserId(context.getOperatorUserId());
        channel.setPlatformId(null);
        channel.setChannelKey(customChannelKey(sourceUrlHash));
        channel.setChannelName(name);
        channel.setChannelDescription("用户添加的 Workspace RSS/Atom 订阅");
        channel.setSourceKind("rss");
        channel.setHotlistEnabled(false);
        channel.setSubscriptionEnabled(true);
        channel.setRecommendedInspirationType(normalizeInspirationType(inspirationType));
        channel.setEntryType("executable_channel");
        channel.setPrimaryHotlist(false);
        channel.setTemplateChannelId(null);
        channel.setTemplateVersion("none");
        channel.setInstanceParameterHash(null);
        channel.setSubscriptionCatalogVisible(false);
        channel.setFollowable(true);
        channel.setCollectPolicy("on_follow");
        channel.setCollectMode("rss");
        channel.setAdapterCode("generic_rss");
        channel.setAuthMode("none");
        channel.setSourceUrl(normalizedUrl);
        channel.setSourceUrlHash(sourceUrlHash);
        channel.setHomeUrl(homeUrl);
        channel.setTemplateSchemaJson("{}");
        channel.setConfigSchemaVersion("inspiration-channel-v1");
        channel.setConfigStatus("ready");
        channel.setConfigHash(identityService.sha256(configJson));
        channel.setConfigJson(configJson);
        channel.setCredentialProfileKey("none");
        channel.setFetchCheckpointJson("{}");
        channel.setRefreshIntervalSeconds(defaultRefreshIntervalSeconds());
        channel.setPriority(100);
        channel.setLifecycleStatus("active");
        channel.setComplianceStatus("allowed");
        channel.setComplianceJson("{}");
        channel.setNextCollectTime(now);
        channel.setManualRequired(false);
        channel.setManualRequiredReason("none");
        channel.setSortWeight(0);
        channel.setMetaJson("{\"customRss\":true,\"publicShared\":false,\"workspacePrivate\":true}");
        channel.setOperatorUserId(context.getOperatorUserId());
        return channel;
    }

    private TbInspirationChannel newTemplateInstanceChannel(
            WorkspaceRequestContext context,
            TbInspirationChannel template,
            String normalizedUrl,
            String name,
            String homeUrl,
            String sourceUrlHash,
            String instanceParameterHash,
            String instanceParametersJson
    ) {
        boolean hotlistEnabled = Boolean.TRUE.equals(template.getHotlistEnabled());
        ObjectNode config = HotspotSubscriptionProviderProperties.templateSourceConfig(
                normalizedUrl, name, JsonPayloads.parseJson(template.getConfigJson()), JsonPayloads.parseJson(instanceParametersJson));
        config.put("templateChannelKey", template.getChannelKey());
        config.put("templateVersion", template.getTemplateVersion());
        config.put("feedKind", hotlistEnabled ? "hotlist" : "subscription");
        if (hotlistEnabled) {
            config.put("rankingOrder", "feed_order");
            config.put("snapshotMode", "full");
            config.put("minimumSnapshotItemCount", 1);
        }
        config.set("instanceParameters", JsonPayloads.parseJson(instanceParametersJson));
        String configJson = JsonPayloads.toJsonString(config);
        ObjectNode meta = JsonPayloads.objectNode();
        meta.put("templateInstance", true);
        meta.set("instanceParameters", JsonPayloads.parseJson(instanceParametersJson));
        LocalDateTime now = utcNow();

        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setSourceScope("system");
        channel.setWorkspaceId(null);
        channel.setCreatorUserId(null);
        channel.setPlatformId(template.getPlatformId());
        channel.setChannelKey(templateInstanceKey(template.getId(), instanceParameterHash));
        channel.setChannelName(name);
        channel.setChannelDescription("由“" + template.getChannelName() + "”参数模板创建的 RSS 订阅频道");
        channel.setIconSourceUrl(template.getIconSourceUrl());
        channel.setIconStorageKey(template.getIconStorageKey());
        channel.setSourceKind("rss");
        channel.setHotlistEnabled(hotlistEnabled);
        channel.setSubscriptionEnabled(true);
        channel.setRecommendedInspirationType(normalizeInspirationType(
                template.getRecommendedInspirationType()
        ));
        channel.setEntryType("executable_channel");
        channel.setPrimaryHotlist(false);
        channel.setTemplateChannelId(template.getId());
        channel.setTemplateVersion(template.getTemplateVersion());
        channel.setInstanceParameterHash(instanceParameterHash);
        channel.setRegionOverride(template.getRegionOverride());
        channel.setLanguageOverride(template.getLanguageOverride());
        channel.setTimezoneOverride(template.getTimezoneOverride());
        channel.setSubscriptionCatalogVisible(false);
        channel.setFollowable(true);
        channel.setCollectPolicy(hotlistEnabled ? "always" : "on_follow");
        channel.setCollectMode("rss");
        channel.setAdapterCode("generic_rss");
        channel.setAuthMode("none");
        channel.setSourceUrl(normalizedUrl);
        channel.setSourceUrlHash(sourceUrlHash);
        channel.setHomeUrl(homeUrl);
        channel.setTemplateSchemaJson("{}");
        channel.setConfigSchemaVersion("inspiration-channel-v1");
        channel.setConfigStatus("ready");
        channel.setConfigHash(identityService.sha256(configJson));
        channel.setConfigJson(configJson);
        channel.setCredentialProfileKey("none");
        channel.setFetchCheckpointJson("{}");
        channel.setRefreshIntervalSeconds(template.getRefreshIntervalSeconds());
        channel.setPriority(template.getPriority());
        channel.setLifecycleStatus("active");
        channel.setComplianceStatus("allowed");
        channel.setComplianceJson("{\"templateInstance\":true}");
        channel.setNextCollectTime(now);
        channel.setManualRequired(false);
        channel.setManualRequiredReason("none");
        channel.setSortWeight(0);
        channel.setMetaJson(JsonPayloads.toJsonString(meta));
        channel.setOperatorUserId(context.getOperatorUserId());
        return channel;
    }

    private InspirationFollowVO follow(
            WorkspaceRequestContext context,
            TbInspirationChannel channel,
            String inspirationType,
            String activationPlanId,
            InspirationSubscriptionSettingsForm settings
    ) {
        InspirationFollowCreateForm followForm = new InspirationFollowCreateForm();
        followForm.setFollowScene("subscription");
        followForm.setTargetType("channel");
        followForm.setTargetId(channel.getId());
        followForm.setInspirationType(inspirationType);
        if (settings != null) {
            followForm.setCustomTitle(settings.getCustomTitle());
            followForm.setCategory(settings.getCategory());
            followForm.setIsPrivate(settings.getIsPrivate());
            followForm.setHideFromTimeline(settings.getHideFromTimeline());
        }
        if (activationPlanId != null && !activationPlanId.isBlank() && !"none".equals(activationPlanId)) {
            followForm.setActivationPlanId(activationPlanId);
        }
        return followService.create(context, followForm);
    }

    private String customChannelKey(String sourceUrlHash) {
        return "custom-rss-" + sourceUrlHash;
    }

    private String templateInstanceKey(Long templateId, String instanceParameterHash) {
        return "template-rss-" + templateId + "-" + instanceParameterHash.substring(0, 16);
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private String normalizeInspirationType(String inspirationType) {
        String normalized = inspirationType == null ? "" : inspirationType.trim().toLowerCase();
        return INSPIRATION_TYPES.contains(normalized) ? normalized : "article";
    }
}
