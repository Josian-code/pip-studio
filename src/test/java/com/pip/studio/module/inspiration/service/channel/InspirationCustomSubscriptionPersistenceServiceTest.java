package com.pip.studio.module.inspiration.service.channel;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationConfigProfile;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationConfigProfileMapper;
import com.pip.studio.module.inspiration.model.form.InspirationFollowCreateForm;
import com.pip.studio.module.inspiration.model.vo.InspirationFollowVO;
import com.pip.studio.module.inspiration.service.follow.InspirationFollowService;
import com.pip.studio.module.inspiration.service.identity.HotspotIdentityService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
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

    @Test
    void reusesPublicCustomRssAcrossWorkspaces() {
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
        String feedUrl = "https://example.com/feed.xml";
        String sourceUrlHash = "a".repeat(64);
        InspirationFollowVO firstFollow = InspirationFollowVO.builder().followId(101L).build();
        InspirationFollowVO secondFollow = InspirationFollowVO.builder().followId(102L).build();
        TbInspirationChannel[] insertedChannel = new TbInspirationChannel[1];

        when(identityService.sha256(anyString())).thenAnswer(invocation ->
                feedUrl.equals(invocation.getArgument(0)) ? sourceUrlHash : "b".repeat(64)
        );
        when(channelMapper.selectOne(any(Wrapper.class))).thenAnswer(invocation -> insertedChannel[0]);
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
        InspirationFollowVO second = service.createOrReuse(
                secondContext,
                feedUrl,
                "Example Feed",
                "article",
                "https://example.com"
        );

        ArgumentCaptor<TbInspirationChannel> channelCaptor =
                ArgumentCaptor.forClass(TbInspirationChannel.class);
        verify(channelMapper).insert(channelCaptor.capture());
        TbInspirationChannel channel = channelCaptor.getValue();
        assertThat(channel.getSourceScope()).isEqualTo("system");
        assertThat(channel.getWorkspaceId()).isNull();
        assertThat(channel.getCreatorUserId()).isNull();
        assertThat(channel.getChannelKey()).isEqualTo("custom-rss-" + sourceUrlHash);
        assertThat(channel.getSourceUrlHash()).isEqualTo(sourceUrlHash);
        assertThat(channel.getRecommendedInspirationType()).isEqualTo("article");
        assertThat(channel.getMetaJson()).contains("\"publicShared\":true");
        verify(channelMapper, times(2))
                .lockCustomSourceUrl("inspiration-public-rss:" + sourceUrlHash);
        verify(followService).create(eq(firstContext), any(InspirationFollowCreateForm.class));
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
                "inspiration-workspace-rss:10:" + sourceUrlHash
        );
        assertThat(actual).isSameAs(expected);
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
    void updatesHtmlRecipeWithoutChangingWorkspaceChannelIdentity() {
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
        existing.setChannelName("Old Name");
        existing.setSourceUrlHash(sourceUrlHash);
        existing.setMetaJson("{\"htmlToRss\":true}");
        TbInspirationConfigProfile previous = new TbInspirationConfigProfile();
        previous.setId(5501L);
        previous.setConfigHash("c".repeat(64));
        previous.setStatus("published");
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
        when(channelMapper.selectOne(any(Wrapper.class))).thenReturn(existing);
        when(configProfileMapper.selectOne(any(Wrapper.class))).thenReturn(previous);
        when(followService.create(eq(context), any())).thenReturn(expected);

        InspirationFollowVO actual = service.createOrReuseHtmlRecipe(
                context,
                sourceUrl,
                "Updated Name",
                "article",
                "https://example.com",
                recipeHash,
                configJson
        );

        verify(channelMapper).lockCustomSourceUrl(
                "inspiration-workspace-html:10:" + sourceUrlHash
        );
        verify(channelMapper, never()).insert(any(TbInspirationChannel.class));
        verify(channelMapper).updateById(existing);
        assertThat(existing.getChannelKey()).isEqualTo("html-rss-" + sourceUrlHash);
        assertThat(existing.getSourceUrlHash()).isEqualTo(sourceUrlHash);
        assertThat(existing.getChannelName()).isEqualTo("Updated Name");
        assertThat(existing.getInstanceParameterHash()).isEqualTo(recipeHash);
        assertThat(existing.getConfigHash()).isEqualTo(configHash);
        assertThat(existing.getConfigJson()).isEqualTo(configJson);
        assertThat(previous.getStatus()).isEqualTo("archived");
        verify(configProfileMapper).updateById(previous);

        ArgumentCaptor<TbInspirationConfigProfile> profileCaptor =
                ArgumentCaptor.forClass(TbInspirationConfigProfile.class);
        verify(configProfileMapper).insert(profileCaptor.capture());
        TbInspirationConfigProfile published = profileCaptor.getValue();
        assertThat(published.getConfigType()).isEqualTo("html_recipe");
        assertThat(published.getScopeType()).isEqualTo("channel");
        assertThat(published.getScopeKey()).isEqualTo("workspace:10:channel:4401");
        assertThat(published.getConfigHash()).isEqualTo(configHash);
        assertThat(published.getStatus()).isEqualTo("published");
        assertThat(published.getPreviousConfigId()).isEqualTo(5501L);
        assertThat(actual).isSameAs(expected);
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
        TbInspirationChannel firstChannel = htmlChannel(4401L, 10L, sourceUrlHash);
        TbInspirationChannel secondChannel = htmlChannel(4402L, 11L, sourceUrlHash);

        when(identityService.sha256(anyString())).thenAnswer(invocation -> {
            String input = invocation.getArgument(0);
            if (sourceUrl.equals(input)) {
                return sourceUrlHash;
            }
            return "b".repeat(64);
        });
        when(channelMapper.selectOne(any(Wrapper.class)))
                .thenReturn(firstChannel, secondChannel);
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
