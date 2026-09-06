package com.pip.studio.module.inspiration.service.subscription;

import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.entity.TbInspirationUserFollow;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationLatestCursorRow;
import com.pip.studio.module.inspiration.model.form.InspirationFollowCancelForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowCreateForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowReadAllForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowReadForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowUpdateForm;
import com.pip.studio.module.inspiration.model.vo.InspirationFollowVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotRefreshOrchestrationService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.ArgumentCaptor;

@ExtendWith(MockitoExtension.class)
class InspirationFollowServiceTest {

    @Mock
    private TbInspirationUserFollowMapper followMapper;
    @Mock
    private TbInspirationPlatformMapper platformMapper;
    @Mock
    private TbInspirationChannelMapper channelMapper;
    @Mock
    private TbInspirationChannelItemMapper channelItemMapper;
    @Mock
    private WorkspaceService workspaceService;
    @Mock
    private HotspotRefreshOrchestrationService refreshOrchestrationService;

    private InspirationFollowService service;

    @BeforeEach
    void setUp() {
        service = new InspirationFollowService(
                followMapper,
                platformMapper,
                channelMapper,
                channelItemMapper,
                workspaceService,
                refreshOrchestrationService
        );
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
    }

    @Test
    void personalSettingsUpdatePreservesOmittedFieldsAndDoesNotChangeSharedChannel() {
        TbInspirationChannel channel = subscriptionChannel();
        channel.setConfigJson("{\"providerType\":\"rsshub\",\"route\":\"/example/news\"}");
        channel.setSourceUrl(null);
        TbInspirationUserFollow follow = new TbInspirationUserFollow();
        follow.setId(501L);
        follow.setWorkspaceId(10L);
        follow.setUserId(20L);
        follow.setTargetId(99L);
        follow.setTargetType("channel");
        follow.setFollowScene("subscription");
        follow.setFollowStatus("active");
        follow.setInspirationType("article");
        follow.setCustomTitle("Old");
        follow.setCategory("Work");
        follow.setIsPrivate(true);
        follow.setHideFromTimeline(true);
        when(followMapper.selectOne(any())).thenReturn(follow);
        when(followMapper.selectById(501L)).thenReturn(follow);
        when(channelMapper.selectById(99L)).thenReturn(channel);
        InspirationFollowUpdateForm form = new InspirationFollowUpdateForm();
        form.setFollowId(501L);
        form.setCustomTitle("  ");
        form.setCategory(" Research ");
        form.setInspirationType("audio");
        InspirationFollowVO result = service.update(context(), form);
        assertThat(result.getCustomTitle()).isEmpty();
        assertThat(result.getCategory()).isEqualTo("Research");
        assertThat(result.getIsPrivate()).isTrue();
        assertThat(result.getHideFromTimeline()).isTrue();
        assertThat(result.getInspirationType()).isEqualTo("audio");
        assertThat(result.getSourceUrl()).isEqualTo("rsshub://example/news");
        verify(channelMapper, never()).updateById(any(TbInspirationChannel.class));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"rss", "json", "html"})
    void firstSubscriptionFollowSubmitsImmediateCollectionAfterCommit(String sourceKind) {
        TbInspirationChannel channel = subscriptionChannel();
        channel.setSourceKind(sourceKind);
        channel.setCollectMode(sourceKind);
        channel.setMetaJson("{}");
        when(channelMapper.selectById(99L)).thenReturn(channel);
        when(followMapper.countActiveSubscriptionWorkspaces(99L)).thenReturn(0L);
        when(followMapper.selectOne(any())).thenReturn(null);
        doAnswer(invocation -> {
            TbInspirationUserFollow follow = invocation.getArgument(0);
            follow.setId(501L);
            return 1;
        }).when(followMapper).insert(any(TbInspirationUserFollow.class));
        when(followMapper.selectById(501L)).thenAnswer(invocation -> {
            TbInspirationUserFollow follow = new TbInspirationUserFollow();
            follow.setId(501L);
            follow.setWorkspaceId(10L);
            follow.setUserId(20L);
            follow.setFollowScene("subscription");
            follow.setTargetType("channel");
            follow.setTargetId(99L);
            follow.setFollowStatus("active");
            follow.setPinned(false);
            follow.setSortWeight(0);
            return follow;
        });
        InspirationFollowCreateForm form = new InspirationFollowCreateForm();
        form.setFollowScene("subscription");
        form.setTargetType("channel");
        form.setTargetId(99L);
        form.setInspirationType("article");

        TransactionSynchronizationManager.initSynchronization();
        try {
            service.create(context(), form);

            verify(followMapper).lockFollowTarget("inspiration-follow:subscription:channel:99");
            verify(channelMapper).markSubscriptionActivationPending(
                    eq(99L),
                    any(),
                    eq("first_follow")
            );
            verify(refreshOrchestrationService, never()).submitSourceRefreshJob(any(), any());
            assertThat(TransactionSynchronizationManager.getSynchronizations()).hasSize(1);
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(synchronization -> synchronization.afterCommit());
            verify(refreshOrchestrationService).submitSourceRefreshJob(
                    argThat(context -> "first_follow".equals(context.getRequestSource())
                            && context.getTraceId().startsWith("first-follow:99:501:")),
                    eq("openai-news")
            );
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void repeatedActiveSubscriptionDoesNotSubmitAnotherCollection() {
        TbInspirationChannel channel = subscriptionChannel();
        TbInspirationUserFollow follow = followRow(501L, "subscription", "article");
        when(channelMapper.selectById(99L)).thenReturn(channel);
        when(followMapper.countActiveSubscriptionWorkspaces(99L)).thenReturn(1L);
        when(followMapper.selectOne(any())).thenReturn(follow);
        when(followMapper.selectById(501L)).thenReturn(follow);
        InspirationFollowCreateForm form = new InspirationFollowCreateForm();
        form.setFollowScene("subscription");
        form.setTargetType("channel");
        form.setTargetId(99L);
        form.setInspirationType("article");

        service.create(context(), form);

        verify(channelMapper, never()).markSubscriptionActivationPending(any(), any(), any());
        verify(refreshOrchestrationService, never()).submitSourceRefreshJob(any(), any());
    }

    @ParameterizedTest
    @CsvSource({"active,allowed,true", "active,blocked,false", "disabled,allowed,false", "restricted,allowed,false"})
    void maintenanceSubscriptionCannotBeFollowed(String lifecycle, String compliance, boolean manualRequired) {
        TbInspirationChannel channel = subscriptionChannel();
        channel.setManualRequired(manualRequired);
        channel.setLifecycleStatus(lifecycle);
        channel.setComplianceStatus(compliance);
        when(channelMapper.selectById(99L)).thenReturn(channel);
        InspirationFollowCreateForm form = new InspirationFollowCreateForm();
        form.setFollowScene("subscription");
        form.setTargetType("channel");
        form.setTargetId(99L);
        form.setInspirationType("article");

        assertThatThrownBy(() -> service.create(context(), form))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class)
                .hasMessage("该订阅渠道正在维护中，暂时无法订阅");

        verify(followMapper, never()).lockFollowTarget(any());
        verify(followMapper, never()).insert(any(TbInspirationUserFollow.class));
    }

    @Test
    void reactivatedSubscriptionSubmitsImmediateCollectionAgain() {
        TbInspirationChannel channel = subscriptionChannel();
        TbInspirationUserFollow follow = followRow(501L, "subscription", "article");
        follow.setFollowStatus("inactive");
        when(channelMapper.selectById(99L)).thenReturn(channel);
        when(followMapper.countActiveSubscriptionWorkspaces(99L)).thenReturn(0L);
        when(followMapper.selectOne(any())).thenReturn(follow);
        when(followMapper.selectById(501L)).thenReturn(follow);
        InspirationFollowCreateForm form = new InspirationFollowCreateForm();
        form.setFollowScene("subscription");
        form.setTargetType("channel");
        form.setTargetId(99L);
        form.setInspirationType("article");

        service.create(context(), form);

        assertThat(follow.getFollowStatus()).isEqualTo("active");
        verify(channelMapper).markSubscriptionActivationPending(
                eq(99L),
                any(),
                eq("first_follow")
        );
        verify(refreshOrchestrationService).submitSourceRefreshJob(
                argThat(context -> "first_follow".equals(context.getRequestSource())),
                eq("openai-news")
        );
    }

    @Test
    void immediateCollectionSubmissionFailureDoesNotRollbackSubscription() {
        TbInspirationChannel channel = subscriptionChannel();
        when(channelMapper.selectById(99L)).thenReturn(channel);
        when(followMapper.countActiveSubscriptionWorkspaces(99L)).thenReturn(0L);
        when(followMapper.selectOne(any())).thenReturn(null);
        doAnswer(invocation -> {
            TbInspirationUserFollow follow = invocation.getArgument(0);
            follow.setId(504L);
            return 1;
        }).when(followMapper).insert(any(TbInspirationUserFollow.class));
        when(followMapper.selectById(504L)).thenAnswer(invocation ->
                followRow(504L, "subscription", "article")
        );
        doThrow(new IllegalStateException("queue unavailable"))
                .when(refreshOrchestrationService)
                .submitSourceRefreshJob(any(), eq("openai-news"));
        InspirationFollowCreateForm form = new InspirationFollowCreateForm();
        form.setFollowScene("subscription");
        form.setTargetType("channel");
        form.setTargetId(99L);
        form.setInspirationType("article");

        InspirationFollowVO result = service.create(context(), form);

        assertThat(result.getFollowId()).isEqualTo(504L);
        verify(followMapper).insert(any(TbInspirationUserFollow.class));
        verify(refreshOrchestrationService).submitSourceRefreshJob(any(), eq("openai-news"));
    }

    @Test
    void channelFollowKeepsChannelIconAndPlatformLogoSeparate() {
        TbInspirationUserFollow follow = followRow(501L, "subscription", "social");
        TbInspirationChannel channel = subscriptionChannel();
        channel.setPlatformId(88L);
        channel.setIconSourceUrl("assets/images/channel-icons/twitter-anthropic.svg");
        TbInspirationPlatform platform = new TbInspirationPlatform();
        platform.setId(88L);
        platform.setPlatformKey("twitter");
        platform.setPlatformName("X (Twitter)");
        platform.setLogoSourceUrl("assets/images/platform-logos/twitter.svg");
        platform.setLogoStorageKey("platform-logo/twitter.svg");
        when(followMapper.selectList(any())).thenReturn(List.of(follow));
        when(channelMapper.selectBatchIds(any())).thenReturn(List.of(channel));
        when(platformMapper.selectBatchIds(any())).thenReturn(List.of(platform));
        when(followMapper.listUnreadCounts(10L, 20L)).thenReturn(List.of());

        InspirationFollowVO result = service.list(context(), "subscription", "social").getFirst();

        assertThat(result.getIconSourceUrl()).isEqualTo("assets/images/channel-icons/twitter-anthropic.svg");
        assertThat(result.getPlatformName()).isEqualTo("X (Twitter)");
        assertThat(result.getPlatformLogoSourceUrl()).isEqualTo("assets/images/platform-logos/twitter.svg");
        assertThat(result.getPlatformLogoStorageKey()).isEqualTo("platform-logo/twitter.svg");
    }

    @Test
    void batchSubscriptionStoresActivationPlanOnFollowRelation() {
        TbInspirationChannel channel = subscriptionChannel();
        when(channelMapper.selectById(99L)).thenReturn(channel);
        when(followMapper.countActiveSubscriptionWorkspaces(99L)).thenReturn(0L);
        when(followMapper.selectOne(any())).thenReturn(null);
        doAnswer(invocation -> {
            TbInspirationUserFollow follow = invocation.getArgument(0);
            follow.setId(503L);
            return 1;
        }).when(followMapper).insert(any(TbInspirationUserFollow.class));
        when(followMapper.selectById(503L)).thenAnswer(invocation -> {
            TbInspirationUserFollow follow = new TbInspirationUserFollow();
            follow.setId(503L);
            follow.setWorkspaceId(10L);
            follow.setUserId(20L);
            follow.setFollowScene("subscription");
            follow.setTargetType("channel");
            follow.setTargetId(99L);
            follow.setFollowStatus("active");
            follow.setActivationPlanId("activation_test_batch");
            follow.setPinned(false);
            follow.setSortWeight(0);
            return follow;
        });
        InspirationFollowCreateForm form = new InspirationFollowCreateForm();
        form.setFollowScene("subscription");
        form.setTargetType("channel");
        form.setTargetId(99L);
        form.setInspirationType("article");
        form.setActivationPlanId("activation_test_batch");

        service.create(context(), form);

        ArgumentCaptor<TbInspirationUserFollow> followCaptor =
                ArgumentCaptor.forClass(TbInspirationUserFollow.class);
        verify(followMapper).insert(followCaptor.capture());
        assertThat(followCaptor.getValue().getActivationPlanId()).isEqualTo("activation_test_batch");
        verify(channelMapper).markSubscriptionActivationPending(
                eq(99L),
                any(),
                eq("first_follow")
        );
        verify(refreshOrchestrationService, never()).submitSourceRefreshJob(any(), any());
    }

    @Test
    void cancelSubscriptionUsesSameChannelGlobalLock() {
        TbInspirationChannel channel = subscriptionChannel();
        TbInspirationUserFollow follow = new TbInspirationUserFollow();
        follow.setId(501L);
        follow.setWorkspaceId(10L);
        follow.setUserId(20L);
        follow.setFollowScene("subscription");
        follow.setTargetType("channel");
        follow.setTargetId(99L);
        follow.setFollowStatus("active");
        follow.setPinned(true);
        follow.setSortWeight(0);

        when(followMapper.selectOne(any())).thenReturn(follow);
        when(followMapper.selectById(501L)).thenReturn(follow);
        when(followMapper.countActiveSubscriptionWorkspaces(99L)).thenReturn(0L);
        when(followMapper.listUnreadCounts(10L, 20L)).thenReturn(List.of());
        when(channelMapper.selectById(99L)).thenReturn(channel);

        InspirationFollowCancelForm form = new InspirationFollowCancelForm();
        form.setFollowId(501L);
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.cancel(context(), form);

            verify(followMapper).lockFollowTarget("inspiration-follow:subscription:channel:99");
            verify(channelMapper).markSubscriptionActivationCancelled(99L, "no_active_followers");
            verify(refreshOrchestrationService, never()).cancelQueuedSourceRefreshJobs("openai-news");
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(synchronization -> synchronization.afterCommit());
            verify(refreshOrchestrationService).cancelQueuedSourceRefreshJobs("openai-news");
            assertThat(follow.getFollowStatus()).isEqualTo("inactive");
            assertThat(follow.getPinned()).isFalse();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void cancelSubscriptionKeepsQueuedCollectionWhenAnotherWorkspaceStillFollows() {
        TbInspirationChannel channel = subscriptionChannel();
        TbInspirationUserFollow follow = new TbInspirationUserFollow();
        follow.setId(502L);
        follow.setWorkspaceId(10L);
        follow.setUserId(20L);
        follow.setFollowScene("subscription");
        follow.setTargetType("channel");
        follow.setTargetId(99L);
        follow.setFollowStatus("active");
        follow.setPinned(false);

        when(followMapper.selectOne(any())).thenReturn(follow);
        when(followMapper.selectById(502L)).thenReturn(follow);
        when(followMapper.countActiveSubscriptionWorkspaces(99L)).thenReturn(1L);
        when(followMapper.listUnreadCounts(10L, 20L)).thenReturn(List.of());
        when(channelMapper.selectById(99L)).thenReturn(channel);

        InspirationFollowCancelForm form = new InspirationFollowCancelForm();
        form.setFollowId(502L);
        service.cancel(context(), form);

        verify(refreshOrchestrationService, never()).cancelQueuedSourceRefreshJobs(any());
    }

    @Test
    void readRejectsSystemScopedItemForWorkspacePrivateChannel() {
        TbInspirationChannel channel = subscriptionChannel();
        channel.setSourceScope("workspace");
        channel.setWorkspaceId(10L);
        TbInspirationUserFollow follow = new TbInspirationUserFollow();
        follow.setId(501L);
        follow.setWorkspaceId(10L);
        follow.setUserId(20L);
        follow.setFollowScene("subscription");
        follow.setTargetType("channel");
        follow.setTargetId(99L);
        follow.setFollowStatus("active");
        TbInspirationChannelItem systemItem = new TbInspirationChannelItem();
        systemItem.setId(801L);
        systemItem.setChannelId(99L);
        systemItem.setWorkspaceId(null);
        systemItem.setFeedTime(java.time.LocalDateTime.of(2026, 7, 12, 8, 0));

        when(followMapper.selectOne(any())).thenReturn(follow);
        when(channelMapper.selectById(99L)).thenReturn(channel);
        when(channelItemMapper.selectOne(any())).thenReturn(systemItem);
        InspirationFollowReadForm form = new InspirationFollowReadForm();
        form.setChannelId(99L);
        form.setChannelItemId(801L);

        assertThatThrownBy(() -> service.read(context(), form))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
        verify(followMapper, never()).updateById(any(TbInspirationUserFollow.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"active", "paused", "restricted"})
    void readAllCanAdvanceOnlyTheSelectedReadableSubscriptionChannel(String lifecycle) {
        TbInspirationChannel channel = subscriptionChannel();
        channel.setLifecycleStatus(lifecycle);
        TbInspirationUserFollow follow = followRow(501L, "subscription", "article");
        InspirationLatestCursorRow latest = new InspirationLatestCursorRow();
        latest.setChannelId(99L);
        latest.setChannelItemId(801L);
        latest.setFeedTime(LocalDateTime.of(2026, 7, 29, 9, 30));
        when(followMapper.selectOne(any())).thenReturn(follow);
        when(channelMapper.selectById(99L)).thenReturn(channel);
        when(channelItemMapper.listLatestSubscriptionCursors(10L, 20L, 99L)).thenReturn(List.of(latest));
        when(followMapper.selectList(any())).thenReturn(List.of(follow));
        when(channelMapper.selectBatchIds(any())).thenReturn(List.of(channel));
        when(followMapper.listUnreadCounts(10L, 20L)).thenReturn(List.of());
        InspirationFollowReadAllForm form = new InspirationFollowReadAllForm();
        form.setChannelId(99L);

        service.readAll(context(), form);

        assertThat(follow.getLastReadChannelItemId()).isEqualTo(801L);
        assertThat(follow.getLastReadFeedTime()).isEqualTo(latest.getFeedTime());
        verify(channelItemMapper).listLatestSubscriptionCursors(10L, 20L, 99L);
        verify(followMapper).updateById(follow);
    }

    @ParameterizedTest
    @ValueSource(strings = {"active", "paused", "restricted"})
    void readCanAdvanceHistoricalContentDuringMaintenance(String lifecycle) {
        TbInspirationChannel channel = subscriptionChannel();
        channel.setLifecycleStatus(lifecycle);
        channel.setConfigStatus("invalid");
        channel.setManualRequired(true);
        TbInspirationUserFollow follow = followRow(501L, "subscription", "article");
        TbInspirationChannelItem item = new TbInspirationChannelItem();
        item.setId(801L);
        item.setChannelId(99L);
        item.setFeedTime(LocalDateTime.of(2026, 9, 5, 0, 0));
        when(channelMapper.selectById(99L)).thenReturn(channel);
        when(followMapper.selectOne(any())).thenReturn(follow);
        when(followMapper.selectById(501L)).thenReturn(follow);
        when(channelItemMapper.selectOne(any())).thenReturn(item);
        InspirationFollowReadForm form = new InspirationFollowReadForm();
        form.setChannelId(99L);
        form.setChannelItemId(801L);

        service.read(context(), form);

        assertThat(follow.getLastReadChannelItemId()).isEqualTo(801L);
        verify(followMapper).updateById(follow);
    }

    @ParameterizedTest
    @CsvSource({"disabled,allowed", "candidate,allowed", "active,blocked", "paused,blocked", "restricted,blocked"})
    void unreadableChannelsCannotAdvanceReadOrReadAllCursors(String lifecycle, String compliance) {
        TbInspirationChannel channel = subscriptionChannel();
        channel.setLifecycleStatus(lifecycle);
        channel.setComplianceStatus(compliance);
        when(channelMapper.selectById(99L)).thenReturn(channel);
        when(followMapper.selectOne(any())).thenReturn(followRow(501L, "subscription", "article"));
        InspirationFollowReadForm readForm = new InspirationFollowReadForm();
        readForm.setChannelId(99L);
        readForm.setChannelItemId(801L);
        InspirationFollowReadAllForm readAllForm = new InspirationFollowReadAllForm();
        readAllForm.setChannelId(99L);

        assertThatThrownBy(() -> service.read(context(), readForm))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
        assertThatThrownBy(() -> service.readAll(context(), readAllForm))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
        verify(followMapper, never()).updateById(any(TbInspirationUserFollow.class));
        verify(channelItemMapper, never()).listLatestSubscriptionCursors(any(), any(), any());
    }

    @Test
    void dualCapabilityChannelRequiresExplicitFollowScene() {
        TbInspirationChannel channel = subscriptionChannel();
        channel.setHotlistEnabled(true);
        when(channelMapper.selectById(99L)).thenReturn(channel);
        InspirationFollowCreateForm form = new InspirationFollowCreateForm();
        form.setTargetType("channel");
        form.setTargetId(99L);
        form.setInspirationType("article");

        assertThatThrownBy(() -> service.create(context(), form))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);

        verify(followMapper, never()).lockFollowTarget(any());
        verify(followMapper, never()).insert(any(TbInspirationUserFollow.class));
    }

    @ParameterizedTest
    @CsvSource({"review", "restricted", "blocked"})
    void contentUseRestrictionsAlsoBlockNewHotlistBookmarks(String compliance) {
        TbInspirationChannel channel = subscriptionChannel();
        channel.setHotlistEnabled(true);
        channel.setComplianceStatus(compliance);
        when(channelMapper.selectById(99L)).thenReturn(channel);
        var form = new InspirationFollowCreateForm();
        form.setFollowScene("hotlist");
        form.setTargetType("channel");
        form.setTargetId(99L);
        assertThatThrownBy(() -> service.create(context(), form))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class);
        verify(followMapper, never()).insert(any(TbInspirationUserFollow.class));
    }

    @Test
    void dualCapabilityChannelCreatesIndependentHotlistAndSubscriptionRelations() {
        TbInspirationChannel channel = subscriptionChannel();
        channel.setHotlistEnabled(true);
        when(channelMapper.selectById(99L)).thenReturn(channel);
        when(followMapper.countActiveSubscriptionWorkspaces(99L)).thenReturn(0L);
        when(followMapper.selectOne(any())).thenReturn(null);
        doAnswer(invocation -> {
            TbInspirationUserFollow follow = invocation.getArgument(0);
            follow.setId("hotlist".equals(follow.getFollowScene()) ? 601L : 602L);
            return 1;
        }).when(followMapper).insert(any(TbInspirationUserFollow.class));
        when(followMapper.selectById(601L)).thenAnswer(invocation -> followRow(
                601L,
                "hotlist",
                "hotlist"
        ));
        when(followMapper.selectById(602L)).thenAnswer(invocation -> followRow(
                602L,
                "subscription",
                "article"
        ));

        InspirationFollowCreateForm hotlistForm = new InspirationFollowCreateForm();
        hotlistForm.setFollowScene("hotlist");
        hotlistForm.setTargetType("channel");
        hotlistForm.setTargetId(99L);
        InspirationFollowCreateForm subscriptionForm = new InspirationFollowCreateForm();
        subscriptionForm.setFollowScene("subscription");
        subscriptionForm.setTargetType("channel");
        subscriptionForm.setTargetId(99L);
        subscriptionForm.setInspirationType("article");

        service.create(context(), hotlistForm);
        service.create(context(), subscriptionForm);

        ArgumentCaptor<TbInspirationUserFollow> followCaptor =
                ArgumentCaptor.forClass(TbInspirationUserFollow.class);
        verify(followMapper, times(2)).insert(followCaptor.capture());
        assertThat(followCaptor.getAllValues())
                .extracting(TbInspirationUserFollow::getFollowScene)
                .containsExactly("hotlist", "subscription");
        verify(followMapper).lockFollowTarget("inspiration-follow:hotlist:channel:99");
        verify(followMapper).lockFollowTarget("inspiration-follow:subscription:channel:99");
        verify(channelMapper).markSubscriptionActivationPending(
                eq(99L),
                any(),
                eq("first_follow")
        );
    }

    @Test
    void cancelHotlistRelationDoesNotCancelSubscriptionCollection() {
        TbInspirationUserFollow hotlistFollow = followRow(603L, "hotlist", "hotlist");
        when(followMapper.selectOne(any())).thenReturn(hotlistFollow);
        when(followMapper.selectById(603L)).thenReturn(hotlistFollow);
        when(channelMapper.selectById(99L)).thenReturn(subscriptionChannel());
        InspirationFollowCancelForm form = new InspirationFollowCancelForm();
        form.setFollowId(603L);

        service.cancel(context(), form);

        assertThat(hotlistFollow.getFollowStatus()).isEqualTo("inactive");
        verify(followMapper).lockFollowTarget("inspiration-follow:hotlist:channel:99");
        verify(followMapper, never()).countActiveSubscriptionWorkspaces(99L);
        verify(channelMapper, never()).markSubscriptionActivationCancelled(any(), any());
        verify(refreshOrchestrationService, never()).cancelQueuedSourceRefreshJobs(any());
    }

    @Test
    void managedWorkspaceHtmlChannelCanBeSubscribedAndCollected() {
        assertManagedHtmlSubscription("workspace", 10L);
    }

    @Test
    void managedSystemHtmlChannelCanBeSubscribedAndCollected() {
        assertManagedHtmlSubscription("system", null);
    }

    private void assertManagedHtmlSubscription(String scope, Long workspaceId) {
        TbInspirationChannel channel = subscriptionChannel();
        channel.setChannelKey("workspace-html-feed");
        channel.setSourceScope(scope);
        channel.setWorkspaceId(workspaceId);
        channel.setSourceKind("html");
        channel.setCollectMode("html");
        channel.setAdapterCode("generic_html");
        channel.setConfigStatus("ready");
        channel.setMetaJson("{\"htmlToRss\":true}");
        when(channelMapper.selectById(99L)).thenReturn(channel);
        when(followMapper.countActiveSubscriptionWorkspaces(99L)).thenReturn(0L);
        when(followMapper.selectOne(any())).thenReturn(null);
        doAnswer(invocation -> {
            TbInspirationUserFollow follow = invocation.getArgument(0);
            follow.setId(701L);
            return 1;
        }).when(followMapper).insert(any(TbInspirationUserFollow.class));
        when(followMapper.selectById(701L)).thenAnswer(invocation ->
                followRow(701L, "subscription", "article")
        );
        InspirationFollowCreateForm form = new InspirationFollowCreateForm();
        form.setFollowScene("subscription");
        form.setTargetType("channel");
        form.setTargetId(99L);
        form.setInspirationType("article");

        InspirationFollowVO result = service.create(context(), form);

        assertThat(result.getFollowId()).isEqualTo(701L);
        verify(channelMapper).markSubscriptionActivationPending(
                eq(99L),
                any(),
                eq("first_follow")
        );
        verify(refreshOrchestrationService).submitSourceRefreshJob(
                any(),
                eq("workspace-html-feed")
        );
    }

    @Test
    void htmlChannelWithoutSubscriptionCapabilityCannotBeSubscribed() {
        TbInspirationChannel channel = subscriptionChannel();
        channel.setSourceScope("workspace");
        channel.setWorkspaceId(10L);
        channel.setSourceKind("html");
        channel.setCollectMode("html");
        channel.setAdapterCode("generic_html");
        channel.setConfigStatus("ready");
        channel.setMetaJson("{}");
        channel.setSubscriptionEnabled(false);
        when(channelMapper.selectById(99L)).thenReturn(channel);
        InspirationFollowCreateForm form = new InspirationFollowCreateForm();
        form.setFollowScene("subscription");
        form.setTargetType("channel");
        form.setTargetId(99L);
        form.setInspirationType("article");

        assertThatThrownBy(() -> service.create(context(), form))
                .isInstanceOf(com.pip.studio.common.exception.BusinessException.class)
                .extracting(error -> ((com.pip.studio.common.exception.BusinessException) error).getCodeInt())
                .isEqualTo(com.pip.studio.common.code.Code.PARAM_VERIFY_FAILED.getCode());

        verify(followMapper, never()).insert(any(TbInspirationUserFollow.class));
    }

    private TbInspirationChannel subscriptionChannel() {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(99L);
        channel.setChannelKey("openai-news");
        channel.setChannelName("OpenAI News");
        channel.setSourceScope("system");
        channel.setSourceKind("rss");
        channel.setHotlistEnabled(false);
        channel.setSubscriptionEnabled(true);
        channel.setEntryType("executable_channel");
        channel.setFollowable(true);
        channel.setLifecycleStatus("active");
        channel.setConfigStatus("ready");
        channel.setComplianceStatus("allowed");
        channel.setManualRequired(false);
        channel.setMetaJson("{}");
        return channel;
    }

    private TbInspirationUserFollow followRow(Long id, String scene, String inspirationType) {
        TbInspirationUserFollow follow = new TbInspirationUserFollow();
        follow.setId(id);
        follow.setWorkspaceId(10L);
        follow.setUserId(20L);
        follow.setFollowScene(scene);
        follow.setTargetType("channel");
        follow.setTargetId(99L);
        follow.setInspirationType(inspirationType);
        follow.setFollowStatus("active");
        follow.setPinned(false);
        follow.setSortWeight(0);
        return follow;
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .requestSource("web")
                .traceId("test")
                .build();
    }
}
