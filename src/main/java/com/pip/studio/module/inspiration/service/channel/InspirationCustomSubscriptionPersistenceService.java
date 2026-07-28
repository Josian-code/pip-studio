package com.pip.studio.module.inspiration.service.channel;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationConfigProfile;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationConfigProfileMapper;
import com.pip.studio.module.inspiration.model.form.InspirationFollowCreateForm;
import com.pip.studio.module.inspiration.model.vo.InspirationFollowVO;
import com.pip.studio.module.inspiration.service.follow.InspirationFollowService;
import com.pip.studio.module.inspiration.service.identity.HotspotIdentityService;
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

    private static final String HTML_RECIPE_CONFIG_TYPE = "html_recipe";
    private static final String HTML_RECIPE_SCOPE_TYPE = "channel";
    private static final String PROFILE_STATUS_PUBLISHED = "published";
    private static final String PROFILE_STATUS_ARCHIVED = "archived";
    private static final Set<String> INSPIRATION_TYPES =
            Set.of("article", "social", "image", "audio", "video");
    private static final DateTimeFormatter PROFILE_VERSION_FORMATTER =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");

    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationConfigProfileMapper configProfileMapper;
    private final HotspotIdentityService identityService;
    private final InspirationFollowService followService;
    private final InspirationSubscriptionSourceScopePolicy sourceScopePolicy;
    private Clock clock = Clock.systemUTC();

    /**
     * 注入统一 UTC 时钟，确保新订阅渠道可以立即进入到期调度。
     */
    @Autowired(required = false)
    public void setClock(Clock clock) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    /**
     * 全局创建或复用公开无认证 RSS 渠道，并为当前用户创建关注关系。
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
                "none"
        );
    }

    /**
     * 创建或复用 Workspace 私有网页转 RSS 频道，并创建当前用户的订阅关系。
     */
    @Transactional(rollbackFor = Exception.class)
    public InspirationFollowVO createOrReuseHtmlRecipe(
            WorkspaceRequestContext context,
            String normalizedUrl,
            String name,
            String inspirationType,
            String homeUrl,
            String recipeHash,
            String configJson
    ) {
        String sourceUrlHash = identityService.sha256(normalizedUrl);
        channelMapper.lockCustomSourceUrl(
                "inspiration-workspace-html:" + context.getWorkspaceId() + ":" + sourceUrlHash
        );
        TbInspirationChannel channel = channelMapper.selectOne(
                new LambdaQueryWrapper<TbInspirationChannel>()
                        .eq(TbInspirationChannel::getSourceScope, "workspace")
                        .eq(TbInspirationChannel::getWorkspaceId, context.getWorkspaceId())
                        .eq(TbInspirationChannel::getSourceKind, "html")
                        .eq(TbInspirationChannel::getSubscriptionEnabled, true)
                        .eq(TbInspirationChannel::getEntryType, "executable_channel")
                        .eq(TbInspirationChannel::getSourceUrlHash, sourceUrlHash)
                        .last("limit 1")
        );
        if (channel == null) {
            channel = newHtmlRecipeChannel(
                    context,
                    normalizedUrl,
                    name,
                    inspirationType,
                    homeUrl,
                    sourceUrlHash,
                    recipeHash,
                    configJson
            );
            channelMapper.insert(channel);
        } else {
            updateHtmlRecipeChannel(
                    context,
                    channel,
                    normalizedUrl,
                    name,
                    inspirationType,
                    homeUrl,
                    recipeHash,
                    configJson
            );
        }
        publishHtmlRecipeProfile(context, channel, recipeHash, configJson);
        return follow(context, channel, inspirationType, "none");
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
        return createOrReuseFeed(
                context,
                normalizedUrl,
                name,
                inspirationType,
                homeUrl,
                activationPlanId
        );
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
        String sourceUrlHash = identityService.sha256(normalizedUrl);
        boolean workspacePrivate = sourceScopePolicy.requiresWorkspaceScope(normalizedUrl);
        channelMapper.lockCustomSourceUrl(lockKey(context, sourceUrlHash, workspacePrivate));
        TbInspirationChannel channel = existingFeedChannel(context, sourceUrlHash, workspacePrivate);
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
            channelMapper.insert(channel);
        }
        return follow(context, channel, inspirationType, "none");
    }

    private InspirationFollowVO createOrReuseFeed(
            WorkspaceRequestContext context,
            String normalizedUrl,
            String name,
            String inspirationType,
            String homeUrl,
            String activationPlanId
    ) {
        String sourceUrlHash = identityService.sha256(normalizedUrl);
        boolean workspacePrivate = sourceScopePolicy.requiresWorkspaceScope(normalizedUrl);
        channelMapper.lockCustomSourceUrl(lockKey(context, sourceUrlHash, workspacePrivate));
        TbInspirationChannel channel = existingFeedChannel(context, sourceUrlHash, workspacePrivate);
        if (channel == null) {
            channel = newCustomChannel(
                    context,
                    normalizedUrl,
                    name,
                    inspirationType,
                    homeUrl,
                    sourceUrlHash
            );
            if (workspacePrivate) {
                applyWorkspaceScope(context, channel, "用户添加的 Workspace 私有 RSS/Atom 订阅");
            }
            channelMapper.insert(channel);
        }
        return follow(context, channel, inspirationType, activationPlanId);
    }

    private TbInspirationChannel existingFeedChannel(
            WorkspaceRequestContext context,
            String sourceUrlHash,
            boolean workspacePrivate
    ) {
        LambdaQueryWrapper<TbInspirationChannel> query =
                new LambdaQueryWrapper<TbInspirationChannel>()
                        .eq(
                                TbInspirationChannel::getSourceScope,
                                workspacePrivate ? "workspace" : "system"
                        )
                        .eq(
                                workspacePrivate,
                                TbInspirationChannel::getWorkspaceId,
                                context.getWorkspaceId()
                        )
                        .eq(TbInspirationChannel::getSourceKind, "rss")
                        .eq(TbInspirationChannel::getSubscriptionEnabled, true)
                        .eq(TbInspirationChannel::getEntryType, "executable_channel")
                        .eq(TbInspirationChannel::getSourceUrlHash, sourceUrlHash)
                        .last("limit 1");
        return channelMapper.selectOne(query);
    }

    private String lockKey(
            WorkspaceRequestContext context,
            String sourceUrlHash,
            boolean workspacePrivate
    ) {
        return workspacePrivate
                ? "inspiration-workspace-rss:" + context.getWorkspaceId() + ":" + sourceUrlHash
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
        ObjectNode config = JsonPayloads.objectNode();
        config.put("feedUrl", normalizedUrl);
        config.put("sourceName", name);
        config.put("queryMatched", false);
        String configJson = JsonPayloads.toJsonString(config);
        LocalDateTime now = utcNow();

        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setSourceScope("system");
        channel.setWorkspaceId(null);
        channel.setCreatorUserId(null);
        channel.setPlatformId(null);
        channel.setChannelKey(customChannelKey(sourceUrlHash));
        channel.setChannelName(name);
        channel.setChannelDescription("用户添加的公开 RSS/Atom 订阅");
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
        channel.setRefreshIntervalSeconds(1800);
        channel.setPriority(100);
        channel.setLifecycleStatus("active");
        channel.setComplianceStatus("allowed");
        channel.setComplianceJson("{}");
        channel.setNextCollectTime(now);
        channel.setManualRequired(false);
        channel.setManualRequiredReason("none");
        channel.setSortWeight(0);
        channel.setMetaJson("{\"customRss\":true,\"publicShared\":true}");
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
        ObjectNode config = JsonPayloads.objectNode();
        config.put("feedUrl", normalizedUrl);
        config.put("sourceName", name);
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
        channel.setCollectMode(hotlistEnabled ? "adapter" : "rss");
        channel.setAdapterCode(hotlistEnabled ? "rss_hotlist_adapter" : "generic_rss");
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

    private TbInspirationChannel newHtmlRecipeChannel(
            WorkspaceRequestContext context,
            String normalizedUrl,
            String name,
            String inspirationType,
            String homeUrl,
            String sourceUrlHash,
            String recipeHash,
            String configJson
    ) {
        LocalDateTime now = utcNow();
        String version = htmlRecipeVersion(recipeHash, now);
        ObjectNode meta = JsonPayloads.objectNode();
        meta.put("customRss", true);
        meta.put("htmlToRss", true);
        meta.put("publicShared", false);
        meta.put("recipeVersion", version);

        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setSourceScope("workspace");
        channel.setWorkspaceId(context.getWorkspaceId());
        channel.setCreatorUserId(context.getOperatorUserId());
        channel.setPlatformId(null);
        channel.setChannelKey("html-rss-" + sourceUrlHash);
        channel.setChannelName(name);
        channel.setChannelDescription("用户创建的网页转 RSS 订阅");
        channel.setSourceKind("html");
        channel.setHotlistEnabled(false);
        channel.setSubscriptionEnabled(true);
        channel.setRecommendedInspirationType(normalizeInspirationType(inspirationType));
        channel.setEntryType("executable_channel");
        channel.setPrimaryHotlist(false);
        channel.setTemplateChannelId(null);
        channel.setTemplateVersion(version);
        channel.setInstanceParameterHash(recipeHash);
        channel.setSubscriptionCatalogVisible(false);
        channel.setFollowable(true);
        channel.setCollectPolicy("on_follow");
        channel.setCollectMode("html");
        channel.setAdapterCode("generic_html");
        channel.setAuthMode("none");
        channel.setSourceUrl(normalizedUrl);
        channel.setSourceUrlHash(sourceUrlHash);
        channel.setHomeUrl(homeUrl);
        channel.setTemplateSchemaJson("{}");
        channel.setConfigSchemaVersion("inspiration-html-rss-v1");
        channel.setConfigStatus("ready");
        channel.setConfigHash(identityService.sha256(configJson));
        channel.setConfigJson(configJson);
        channel.setCredentialProfileKey("none");
        channel.setFetchCheckpointJson("{}");
        channel.setRefreshIntervalSeconds(1800);
        channel.setPriority(120);
        channel.setLifecycleStatus("active");
        channel.setComplianceStatus("allowed");
        channel.setComplianceJson("{\"htmlToRss\":true,\"respectRobots\":true}");
        channel.setNextCollectTime(now);
        channel.setManualRequired(false);
        channel.setManualRequiredReason("none");
        channel.setSortWeight(0);
        channel.setMetaJson(JsonPayloads.toJsonString(meta));
        channel.setOperatorUserId(context.getOperatorUserId());
        return channel;
    }

    private void updateHtmlRecipeChannel(
            WorkspaceRequestContext context,
            TbInspirationChannel channel,
            String normalizedUrl,
            String name,
            String inspirationType,
            String homeUrl,
            String recipeHash,
            String configJson
    ) {
        LocalDateTime now = utcNow();
        String version = htmlRecipeVersion(recipeHash, now);
        ObjectNode meta = JsonPayloads.objectNode();
        meta.setAll((ObjectNode) JsonPayloads.parseJson(channel.getMetaJson()));
        meta.put("customRss", true);
        meta.put("htmlToRss", true);
        meta.put("publicShared", false);
        meta.put("recipeVersion", version);
        channel.setChannelName(name);
        channel.setRecommendedInspirationType(normalizeInspirationType(inspirationType));
        channel.setSourceUrl(normalizedUrl);
        channel.setHomeUrl(homeUrl);
        channel.setTemplateVersion(version);
        channel.setInstanceParameterHash(recipeHash);
        channel.setConfigSchemaVersion("inspiration-html-rss-v1");
        channel.setConfigStatus("ready");
        channel.setConfigHash(identityService.sha256(configJson));
        channel.setConfigJson(configJson);
        channel.setLifecycleStatus("active");
        channel.setComplianceStatus("allowed");
        channel.setComplianceJson("{\"htmlToRss\":true,\"respectRobots\":true}");
        channel.setNextCollectTime(now);
        channel.setManualRequired(false);
        channel.setManualRequiredReason("none");
        channel.setMetaJson(JsonPayloads.toJsonString(meta));
        channel.setOperatorUserId(context.getOperatorUserId());
        channel.setUpdateTime(now);
        channelMapper.updateById(channel);
    }

    private void publishHtmlRecipeProfile(
            WorkspaceRequestContext context,
            TbInspirationChannel channel,
            String recipeHash,
            String configJson
    ) {
        String configHash = identityService.sha256(configJson);
        String scopeKey = htmlRecipeScopeKey(context, channel);
        TbInspirationConfigProfile current = configProfileMapper.selectOne(
                new LambdaQueryWrapper<TbInspirationConfigProfile>()
                        .eq(TbInspirationConfigProfile::getConfigType, HTML_RECIPE_CONFIG_TYPE)
                        .eq(TbInspirationConfigProfile::getScopeType, HTML_RECIPE_SCOPE_TYPE)
                        .eq(TbInspirationConfigProfile::getScopeKey, scopeKey)
                        .eq(TbInspirationConfigProfile::getStatus, PROFILE_STATUS_PUBLISHED)
                        .last("limit 1")
        );
        if (current != null && configHash.equals(current.getConfigHash())) {
            return;
        }
        LocalDateTime now = utcNow();
        if (current != null) {
            current.setStatus(PROFILE_STATUS_ARCHIVED);
            current.setArchivedTime(now);
            current.setOperatorUserId(context.getOperatorUserId());
            current.setUpdateTime(now);
            configProfileMapper.updateById(current);
        }
        TbInspirationConfigProfile profile = new TbInspirationConfigProfile();
        profile.setConfigType(HTML_RECIPE_CONFIG_TYPE);
        profile.setScopeType(HTML_RECIPE_SCOPE_TYPE);
        profile.setScopeKey(scopeKey);
        profile.setConfigVersion(htmlRecipeVersion(recipeHash, now));
        profile.setSchemaVersion("inspiration-html-rss-v1");
        profile.setConfigHash(configHash);
        profile.setStatus(PROFILE_STATUS_PUBLISHED);
        profile.setTitle(channel.getChannelName() + " 网页转 RSS 配方");
        profile.setSummary("网页转 RSS 当前生效配方");
        profile.setConfigJson(configJson);
        profile.setImpactPreviewJson("{}");
        profile.setBaseConfigId(current == null ? null : current.getId());
        profile.setPreviousConfigId(current == null ? null : current.getId());
        profile.setChangeReason(current == null ? "创建网页转 RSS 频道" : "更新网页转 RSS 配方");
        profile.setPublishedTime(now);
        profile.setArchivedTime(null);
        profile.setOperatorUserId(context.getOperatorUserId());
        profile.setCreateTime(now);
        profile.setUpdateTime(now);
        configProfileMapper.insert(profile);
    }

    private String htmlRecipeScopeKey(
            WorkspaceRequestContext context,
            TbInspirationChannel channel
    ) {
        return "workspace:%d:channel:%d".formatted(
                context.getWorkspaceId(),
                channel.getId()
        );
    }

    private String htmlRecipeVersion(String recipeHash, LocalDateTime now) {
        return "html-rss-"
                + PROFILE_VERSION_FORMATTER.format(now)
                + "-"
                + recipeHash.substring(0, Math.min(12, recipeHash.length()));
    }

    private InspirationFollowVO follow(
            WorkspaceRequestContext context,
            TbInspirationChannel channel,
            String inspirationType,
            String activationPlanId
    ) {
        InspirationFollowCreateForm followForm = new InspirationFollowCreateForm();
        followForm.setFollowScene("subscription");
        followForm.setTargetType("channel");
        followForm.setTargetId(channel.getId());
        followForm.setInspirationType(inspirationType);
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
