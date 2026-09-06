package com.pip.studio.module.inspiration.service.subscription;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationConfigProfile;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationConfigProfileMapper;
import com.pip.studio.module.inspiration.model.form.InspirationFollowCreateForm;
import com.pip.studio.module.inspiration.model.vo.InspirationFollowVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationCustomSubscriptionPersistenceServiceTest {

    @Mock
    private TbInspirationChannelMapper channelMapper;
    @Mock
    private TbInspirationConfigProfileMapper configProfileMapper;
    @Mock
    private HotspotIdentityService identityService;
    @Mock
    private InspirationFollowService followService;

    @BeforeEach
    void initializeChannelMetadata() {
        if (TableInfoHelper.getTableInfo(TbInspirationChannel.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbInspirationChannel.class);
        }
    }

    @Test
    void finalPersistenceRechecksTheMasterAndOpmlSwitchBeforeAnyWrite() {
        var service = new InspirationCustomSubscriptionPersistenceService(
                channelMapper, configProfileMapper, identityService, followService,
                new InspirationSubscriptionSourceScopePolicy());
        var config = org.mockito.Mockito.mock(com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService.class);
        service.setConfigService(config);
        org.mockito.Mockito.doThrow(new BusinessException(Code.INSPIRATION_SOURCE_CREATION_DISABLED))
                .when(config).requireUserSourceCreation(any(Boolean.class));
        var context = WorkspaceRequestContext.builder().workspaceId(10L).operatorUserId(20L).build();
        assertThatThrownBy(() -> service.createOrReuse(context, "https://example.com/feed", "Feed", "article", ""))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.createOrReuseHtmlRecipe(context, "https://example.com/feed", "Feed", "article", "", "", "{}"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.createOrReuseTemplateInstance(context, new TbInspirationChannel(),
                "https://example.com/feed", "Feed", "article", "", "", "{}"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.createOrReuseImportedFeed(context, "https://example.com/feed", "Feed", "article", "", "import"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.createOrReuseImportedSubscription(context, "https://example.com/feed",
                "Feed", "article", "", "import", new com.pip.studio.module.inspiration.model.form.InspirationSubscriptionSettingsForm()))
                .isInstanceOf(BusinessException.class);
        verify(config, times(3)).requireUserSourceCreation(false);
        verify(config, times(2)).requireUserSourceCreation(true);
        verifyNoInteractions(channelMapper, configProfileMapper, identityService, followService);
    }

    @Test
    void createsWorkspaceFeedAndReusesItOnlyInsideThatWorkspace() {
        InspirationCustomSubscriptionPersistenceService service =
                new InspirationCustomSubscriptionPersistenceService(
                        channelMapper,
                        configProfileMapper,
                        identityService,
                        followService,
                        new InspirationSubscriptionSourceScopePolicy()
                );
        var config = org.mockito.Mockito.mock(com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService.class);
        when(config.integer("subscription", "defaultRefreshIntervalSeconds")).thenReturn(900);
        service.setConfigService(config);
        WorkspaceRequestContext firstContext = WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
        WorkspaceRequestContext secondContext = WorkspaceRequestContext.builder()
                .workspaceId(11L)
                .operatorUserId(21L)
                .build();
        String feedUrl = "https://example.com/feed.xml";
        String sourceUrlHash = "a".repeat(64);
        InspirationFollowVO firstFollow = InspirationFollowVO.builder().followId(101L).build();
        InspirationFollowVO secondFollow = InspirationFollowVO.builder().followId(102L).build();
        TbInspirationChannel[] insertedChannel = new TbInspirationChannel[1];

        when(identityService.sha256(anyString())).thenAnswer(invocation ->
                feedUrl.equals(invocation.getArgument(0)) ? sourceUrlHash : "b".repeat(64)
        );
        when(channelMapper.selectOne(any(Wrapper.class))).thenAnswer(invocation -> {
            LambdaQueryWrapper<TbInspirationChannel> query = invocation.getArgument(0);
            String sql = query.getSqlSegment();
            var parameters = query.getParamNameValuePairs().values();
            if (parameters.contains("system")) {
                assertThat(sql).contains("f_workspace_id IS NULL")
                        .doesNotContain("f_lifecycle_status", "f_compliance_status", "f_subscription_enabled");
                return null;
            }
            assertThat(sql).contains("f_workspace_id", "f_source_url_hash");
            return insertedChannel[0] != null && parameters.contains(insertedChannel[0].getWorkspaceId())
                    ? insertedChannel[0] : null;
        });
        doAnswer(invocation -> {
            TbInspirationChannel channel = invocation.getArgument(0);
            channel.setId(3301L);
            insertedChannel[0] = channel;
            return 1;
        }).when(channelMapper).insert(any(TbInspirationChannel.class));
        when(followService.create(eq(firstContext), any())).thenReturn(firstFollow);
        when(followService.create(eq(secondContext), any())).thenReturn(secondFollow);

        InspirationFollowVO first = service.createOrReuse(
                firstContext,
                feedUrl,
                "Example Feed",
                "article",
                "https://example.com"
        );
        service.createOrReuse(firstContext, feedUrl, "Another name", "article", "https://example.com");
        InspirationFollowVO second = service.createOrReuse(
                secondContext,
                feedUrl,
                "Example Feed",
                "article",
                "https://example.com"
        );

        ArgumentCaptor<TbInspirationChannel> channelCaptor =
                ArgumentCaptor.forClass(TbInspirationChannel.class);
        verify(channelMapper, times(2)).insert(channelCaptor.capture());
        TbInspirationChannel channel = channelCaptor.getAllValues().getFirst();
        assertThat(channel.getSourceScope()).isEqualTo("workspace");
        assertThat(channel.getRefreshIntervalSeconds()).isEqualTo(900);
        assertThat(channel.getWorkspaceId()).isEqualTo(10L);
        assertThat(channel.getCreatorUserId()).isEqualTo(20L);
        assertThat(channel.getChannelName()).isEqualTo("Example Feed");
        assertThat(channelCaptor.getAllValues().getLast().getWorkspaceId()).isEqualTo(11L);
        assertThat(channel.getChannelKey()).isEqualTo("custom-rss-" + sourceUrlHash);
        assertThat(channel.getSourceUrlHash()).isEqualTo(sourceUrlHash);
        assertThat(channel.getRecommendedInspirationType()).isEqualTo("article");
        assertThat(channel.getMetaJson()).contains("\"publicShared\":false");
        verify(channelMapper, times(2))
                .lockCustomSourceUrl("inspiration-workspace-source:10:" + sourceUrlHash);
        verify(channelMapper).lockCustomSourceUrl("inspiration-workspace-source:11:" + sourceUrlHash);
        verify(channelMapper, never()).updateById(any(TbInspirationChannel.class));
        verify(followService, times(2)).create(eq(firstContext), any(InspirationFollowCreateForm.class));
        verify(followService).create(eq(secondContext), any(InspirationFollowCreateForm.class));
        assertThat(first).isSameAs(firstFollow);
        assertThat(second).isSameAs(secondFollow);
    }

    @Test
    void keepsSignedFeedInsideCurrentWorkspace() {
        InspirationCustomSubscriptionPersistenceService service =
                new InspirationCustomSubscriptionPersistenceService(
                        channelMapper,
                        configProfileMapper,
                        identityService,
                        followService,
                        new InspirationSubscriptionSourceScopePolicy()
                );
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
        String feedUrl = "https://example.com/private.xml?access_token=secret";
        String sourceUrlHash = "d".repeat(64);
        InspirationFollowVO expected = InspirationFollowVO.builder().followId(103L).build();

        when(identityService.sha256(anyString())).thenReturn("e".repeat(64));
        when(identityService.sha256(feedUrl)).thenReturn(sourceUrlHash);
        when(channelMapper.selectOne(any(Wrapper.class))).thenReturn(null);
        doAnswer(invocation -> {
            TbInspirationChannel channel = invocation.getArgument(0);
            channel.setId(3303L);
            return 1;
        }).when(channelMapper).insert(any(TbInspirationChannel.class));
        when(followService.create(eq(context), any())).thenReturn(expected);

        InspirationFollowVO actual = service.createOrReuse(
                context,
                feedUrl,
                "Private Feed",
                "article",
                "https://example.com"
        );

        ArgumentCaptor<TbInspirationChannel> channelCaptor =
                ArgumentCaptor.forClass(TbInspirationChannel.class);
        verify(channelMapper).insert(channelCaptor.capture());
        TbInspirationChannel channel = channelCaptor.getValue();
        assertThat(channel.getSourceScope()).isEqualTo("workspace");
        assertThat(channel.getWorkspaceId()).isEqualTo(10L);
        assertThat(channel.getCreatorUserId()).isEqualTo(20L);
        assertThat(channel.getMetaJson())
                .contains("\"publicShared\":false")
                .contains("\"workspacePrivate\":true");
        verify(channelMapper).lockCustomSourceUrl(
                "inspiration-workspace-source:10:" + sourceUrlHash
        );
        ArgumentCaptor<LambdaQueryWrapper<TbInspirationChannel>> queryCaptor =
                ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(channelMapper).selectOne(queryCaptor.capture());
        assertThat(queryCaptor.getValue().getSqlSegment()).contains("f_workspace_id");
        assertThat(queryCaptor.getValue().getParamNameValuePairs()).containsValue("workspace").containsValue(10L);
        assertThat(actual).isSameAs(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"rss", "html", "opml"})
    void reusesSystemSourceWithoutChangingIt(String entry) {
        var service = new InspirationCustomSubscriptionPersistenceService(
                channelMapper, configProfileMapper, identityService, followService,
                new InspirationSubscriptionSourceScopePolicy());
        var context = WorkspaceRequestContext.builder().workspaceId(10L).operatorUserId(20L).build();
        TbInspirationChannel system = new TbInspirationChannel();
        system.setId(3301L);
        system.setSourceScope("system");
        system.setChannelName("Managed source");
        system.setSourceKind("html".equals(entry) ? "html" : "rss");
        system.setConfigJson("{\"itemSelector\":\"article\"}");
        when(identityService.sha256("https://example.com/feed")).thenReturn("a".repeat(64));
        when(channelMapper.selectOne(any(Wrapper.class))).thenReturn(system);
        when(followService.create(eq(context), any())).thenReturn(InspirationFollowVO.builder().followId(100L).build());

        if ("html".equals(entry)) {
            service.createOrReuseHtmlRecipe(context, "https://example.com/feed", "User name", "article",
                    "https://example.com", "recipe-hash", "{\"itemSelector\":\"article\"}");
        } else if ("opml".equals(entry)) {
            service.createOrReuseImportedFeed(context, "https://example.com/feed", "User name", "article",
                    "https://example.com", "activation_batch");
        } else {
            service.createOrReuse(context, "https://example.com/feed", "User name", "article", "https://example.com");
        }

        ArgumentCaptor<InspirationFollowCreateForm> followCaptor = ArgumentCaptor.forClass(InspirationFollowCreateForm.class);
        verify(followService).create(eq(context), followCaptor.capture());
        assertThat(followCaptor.getValue().getTargetId()).isEqualTo(3301L);
        assertThat(system.getChannelName()).isEqualTo("Managed source");
        verify(channelMapper, never()).insert(any(TbInspirationChannel.class));
        verify(channelMapper, never()).updateById(any(TbInspirationChannel.class));
        verifyNoInteractions(configProfileMapper);
    }

    @Test
    void importedFeedUsesWorkspaceOwnershipAndKeepsActivationPlan() {
        var service = new InspirationCustomSubscriptionPersistenceService(
                channelMapper, configProfileMapper, identityService, followService,
                new InspirationSubscriptionSourceScopePolicy());
        var context = WorkspaceRequestContext.builder().workspaceId(10L).operatorUserId(20L).build();
        when(identityService.sha256(anyString())).thenReturn("a".repeat(64));
        doAnswer(invocation -> {
            ((TbInspirationChannel) invocation.getArgument(0)).setId(3301L);
            return 1;
        }).when(channelMapper).insert(any(TbInspirationChannel.class));

        service.createOrReuseImportedFeed(context, "https://example.com/feed", "Feed", "article",
                "https://example.com", "activation_batch");

        ArgumentCaptor<TbInspirationChannel> channelCaptor = ArgumentCaptor.forClass(TbInspirationChannel.class);
        verify(channelMapper).insert(channelCaptor.capture());
        assertThat(channelCaptor.getValue().getWorkspaceId()).isEqualTo(10L);
        assertThat(channelCaptor.getValue().getSourceScope()).isEqualTo("workspace");
        ArgumentCaptor<InspirationFollowCreateForm> followCaptor = ArgumentCaptor.forClass(InspirationFollowCreateForm.class);
        verify(followService).create(eq(context), followCaptor.capture());
        assertThat(followCaptor.getValue().getActivationPlanId()).isEqualTo("activation_batch");
    }

    @Test
    void createsHiddenSystemTemplateInstanceAndFollowsIt() {
        InspirationCustomSubscriptionPersistenceService service =
                new InspirationCustomSubscriptionPersistenceService(
                        channelMapper,
                        configProfileMapper,
                        identityService,
                        followService,
                        new InspirationSubscriptionSourceScopePolicy()
                );
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
        TbInspirationChannel template = new TbInspirationChannel();
        template.setId(3202L);
        template.setPlatformId(2005L);
        template.setChannelKey("github-releases-rss-template");
        template.setChannelName("仓库版本模板");
        template.setTemplateVersion("v1");
        template.setAdapterCode("generic_rss");
        template.setRecommendedInspirationType("video");
        template.setRefreshIntervalSeconds(1800);
        template.setPriority(210);
        String feedUrl = "https://github.com/openai/openai-java/releases.atom";
        String parameterHash = "b".repeat(64);
        InspirationFollowVO expected = InspirationFollowVO.builder().followId(101L).build();

        when(identityService.sha256(anyString())).thenReturn("c".repeat(64));
        when(channelMapper.selectOne(any(Wrapper.class))).thenReturn(null);
        doAnswer(invocation -> {
            TbInspirationChannel channel = invocation.getArgument(0);
            channel.setId(3302L);
            return 1;
        }).when(channelMapper).insert(any(TbInspirationChannel.class));
        when(followService.create(any(), any())).thenReturn(expected);

        InspirationFollowVO actual = service.createOrReuseTemplateInstance(
                context,
                template,
                feedUrl,
                "GitHub Releases · openai/openai-java",
                "article",
                "https://github.com/openai/openai-java/releases",
                parameterHash,
                "{\"owner\":\"openai\",\"repo\":\"openai-java\"}"
        );

        ArgumentCaptor<TbInspirationChannel> channelCaptor =
                ArgumentCaptor.forClass(TbInspirationChannel.class);
        verify(channelMapper).insert(channelCaptor.capture());
        TbInspirationChannel channel = channelCaptor.getValue();
        assertThat(channel.getSourceScope()).isEqualTo("system");
        assertThat(channel.getWorkspaceId()).isNull();
        assertThat(channel.getPlatformId()).isEqualTo(2005L);
        assertThat(channel.getTemplateChannelId()).isEqualTo(3202L);
        assertThat(channel.getTemplateVersion()).isEqualTo("v1");
        assertThat(channel.getInstanceParameterHash()).isEqualTo(parameterHash);
        assertThat(channel.getRecommendedInspirationType()).isEqualTo("video");
        assertThat(channel.getSubscriptionCatalogVisible()).isFalse();
        assertThat(channel.getFollowable()).isTrue();
        assertThat(channel.getCollectPolicy()).isEqualTo("on_follow");
        assertThat(channel.getSourceUrl()).isEqualTo(feedUrl);
        assertThat(channel.getMetaJson()).contains("\"templateInstance\":true");

        ArgumentCaptor<InspirationFollowCreateForm> followCaptor =
                ArgumentCaptor.forClass(InspirationFollowCreateForm.class);
        verify(followService).create(org.mockito.ArgumentMatchers.eq(context), followCaptor.capture());
        assertThat(followCaptor.getValue().getTargetId()).isEqualTo(3302L);
        assertThat(followCaptor.getValue().getInspirationType()).isEqualTo("article");
        assertThat(actual).isSameAs(expected);
    }

    @Test
    void reusingHtmlRecipeDoesNotOverwriteSharedConfigurationOrGovernance() {
        InspirationCustomSubscriptionPersistenceService service =
                new InspirationCustomSubscriptionPersistenceService(
                        channelMapper,
                        configProfileMapper,
                        identityService,
                        followService,
                        new InspirationSubscriptionSourceScopePolicy()
                );
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
        String sourceUrl = "https://example.com/news";
        String sourceUrlHash = "f".repeat(64);
        String recipeHash = "a".repeat(64);
        String configJson = "{\"itemSelector\":\"article\"}";
        String configHash = "b".repeat(64);
        TbInspirationChannel existing = new TbInspirationChannel();
        existing.setId(4401L);
        existing.setWorkspaceId(10L);
        existing.setChannelKey("html-rss-" + sourceUrlHash);
        existing.setSourceKind("html");
        existing.setChannelName("Old Name");
        existing.setSourceUrlHash(sourceUrlHash);
        existing.setMetaJson("{\"htmlToRss\":true}");
        existing.setConfigHash("original-config");
        existing.setConfigJson("{\"itemSelector\":\".original\"}");
        existing.setLifecycleStatus("restricted");
        existing.setComplianceStatus("blocked");
        existing.setComplianceJson("{\"reason\":\"admin_block\"}");
        existing.setManualRequired(true);
        existing.setManualRequiredReason("admin_review");
        InspirationFollowVO expected = InspirationFollowVO.builder().followId(104L).build();

        when(identityService.sha256(anyString())).thenAnswer(invocation -> {
            String input = invocation.getArgument(0);
            if (sourceUrl.equals(input)) {
                return sourceUrlHash;
            }
            if (configJson.equals(input)) {
                return configHash;
            }
            return "d".repeat(64);
        });
        when(channelMapper.selectOne(any(Wrapper.class))).thenReturn(null, existing);
        assertThatThrownBy(() -> service.createOrReuseHtmlRecipe(
                context,
                sourceUrl,
                "Updated Name",
                "article",
                "https://example.com",
                recipeHash,
                configJson
        )).isInstanceOf(BusinessException.class).hasMessageContaining("不同的订阅配方");

        verify(channelMapper).lockCustomSourceUrl(
                "inspiration-workspace-source:10:" + sourceUrlHash
        );
        verify(channelMapper, never()).insert(any(TbInspirationChannel.class));
        verify(channelMapper, never()).updateById(any(TbInspirationChannel.class));
        assertThat(existing.getChannelKey()).isEqualTo("html-rss-" + sourceUrlHash);
        assertThat(existing.getSourceUrlHash()).isEqualTo(sourceUrlHash);
        assertThat(existing.getChannelName()).isEqualTo("Old Name");
        assertThat(existing.getConfigHash()).isEqualTo("original-config");
        assertThat(existing.getConfigJson()).isEqualTo("{\"itemSelector\":\".original\"}");
        assertThat(existing.getLifecycleStatus()).isEqualTo("restricted");
        assertThat(existing.getComplianceStatus()).isEqualTo("blocked");
        assertThat(existing.getComplianceJson()).contains("admin_block");
        assertThat(existing.getManualRequired()).isTrue();
        assertThat(existing.getManualRequiredReason()).isEqualTo("admin_review");
        verifyNoInteractions(configProfileMapper);
        verifyNoInteractions(followService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"system", "workspace"})
    void rejectedExistingSourceDoesNotFallBackToAnUngovernedCopy(String scope) {
        var service = new InspirationCustomSubscriptionPersistenceService(
                channelMapper, configProfileMapper, identityService, followService,
                new InspirationSubscriptionSourceScopePolicy());
        var context = WorkspaceRequestContext.builder().workspaceId(10L).operatorUserId(20L).build();
        TbInspirationChannel blocked = htmlChannel(4401L, "workspace".equals(scope) ? 10L : null, "a".repeat(64));
        blocked.setSourceScope(scope);
        blocked.setComplianceStatus("blocked");
        when(identityService.sha256(anyString())).thenReturn("a".repeat(64));
        if ("system".equals(scope)) {
            when(channelMapper.selectOne(any(Wrapper.class))).thenReturn(blocked);
        } else {
            when(channelMapper.selectOne(any(Wrapper.class))).thenReturn(null, blocked);
        }
        assertThatThrownBy(() -> service.createOrReuseHtmlRecipe(context, "https://example.com/news", "Feed",
                "article", "https://example.com", "recipe", "{}")).isInstanceOf(BusinessException.class);

        verify(channelMapper, never()).insert(any(TbInspirationChannel.class));
        verify(channelMapper, never()).updateById(any(TbInspirationChannel.class));
        verifyNoInteractions(configProfileMapper);
        assertThat(blocked.getComplianceStatus()).isEqualTo("blocked");
    }

    @Test
    void publishesExactChannelRecipeVersionAndRepairsSameHashVersionDrift() {
        var service = new InspirationCustomSubscriptionPersistenceService(channelMapper, configProfileMapper,
                identityService, followService, new InspirationSubscriptionSourceScopePolicy());
        var channel = htmlChannel(4401L, null, "source-hash");
        channel.setSourceScope("system");
        channel.setConfigJson("{\"itemSelector\":\"article\"}");
        channel.setTemplateVersion("html-rss-current-8");
        var previous = new TbInspirationConfigProfile();
        previous.setId(7L);
        previous.setConfigHash("same-hash");
        previous.setConfigVersion("old-version");
        when(identityService.sha256(channel.getConfigJson())).thenReturn("same-hash");
        when(configProfileMapper.selectOne(any(Wrapper.class))).thenReturn(previous);

        service.publishHtmlRecipeProfile(channel, 9L, "repair");

        assertThat(previous.getStatus()).isEqualTo("archived");
        verify(configProfileMapper).updateById(previous);
        var profile = ArgumentCaptor.forClass(TbInspirationConfigProfile.class);
        verify(configProfileMapper).insert(profile.capture());
        assertThat(profile.getValue().getConfigVersion()).isEqualTo(channel.getTemplateVersion());
        assertThat(profile.getValue().getScopeKey()).isEqualTo("system:channel:4401");
        assertThat(profile.getValue().getPreviousConfigId()).isEqualTo(7L);
        when(configProfileMapper.selectOne(any(Wrapper.class))).thenReturn(profile.getValue());
        service.publishHtmlRecipeProfile(channel, 9L, "same");
        verify(configProfileMapper, times(1)).insert(any(TbInspirationConfigProfile.class));
        verifyNoInteractions(followService);
    }

    @Test
    void isolatesHtmlRecipeProfilesForSameUrlAcrossWorkspaces() {
        InspirationCustomSubscriptionPersistenceService service =
                new InspirationCustomSubscriptionPersistenceService(
                        channelMapper,
                        configProfileMapper,
                        identityService,
                        followService,
                        new InspirationSubscriptionSourceScopePolicy()
                );
        WorkspaceRequestContext firstContext = WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
        WorkspaceRequestContext secondContext = WorkspaceRequestContext.builder()
                .workspaceId(11L)
                .operatorUserId(21L)
                .build();
        String sourceUrl = "https://example.com/news";
        String sourceUrlHash = "f".repeat(64);
        String recipeHash = "a".repeat(64);
        String configJson = "{\"itemSelector\":\"article\"}";

        when(identityService.sha256(anyString())).thenAnswer(invocation -> {
            String input = invocation.getArgument(0);
            if (sourceUrl.equals(input)) {
                return sourceUrlHash;
            }
            return "b".repeat(64);
        });
        when(channelMapper.selectOne(any(Wrapper.class))).thenReturn(null);
        doAnswer(invocation -> {
            TbInspirationChannel channel = invocation.getArgument(0);
            channel.setId(channel.getWorkspaceId() == 10L ? 4401L : 4402L);
            return 1;
        }).when(channelMapper).insert(any(TbInspirationChannel.class));
        when(configProfileMapper.selectOne(any(Wrapper.class))).thenReturn(null);
        when(followService.create(eq(firstContext), any()))
                .thenReturn(InspirationFollowVO.builder().followId(105L).build());
        when(followService.create(eq(secondContext), any()))
                .thenReturn(InspirationFollowVO.builder().followId(106L).build());

        service.createOrReuseHtmlRecipe(
                firstContext,
                sourceUrl,
                "First Workspace Feed",
                "article",
                "https://example.com",
                recipeHash,
                configJson
        );
        service.createOrReuseHtmlRecipe(
                secondContext,
                sourceUrl,
                "Second Workspace Feed",
                "article",
                "https://example.com",
                recipeHash,
                configJson
        );

        ArgumentCaptor<TbInspirationConfigProfile> profileCaptor =
                ArgumentCaptor.forClass(TbInspirationConfigProfile.class);
        verify(configProfileMapper, times(2)).insert(profileCaptor.capture());
        assertThat(profileCaptor.getAllValues())
                .extracting(TbInspirationConfigProfile::getScopeKey)
                .containsExactly(
                        "workspace:10:channel:4401",
                        "workspace:11:channel:4402"
                );
    }

    private TbInspirationChannel htmlChannel(
            Long channelId,
            Long workspaceId,
            String sourceUrlHash
    ) {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(channelId);
        channel.setWorkspaceId(workspaceId);
        channel.setChannelKey("html-rss-" + sourceUrlHash);
        channel.setChannelName("Existing Feed");
        channel.setSourceUrlHash(sourceUrlHash);
        channel.setMetaJson("{\"htmlToRss\":true}");
        return channel;
    }
}
