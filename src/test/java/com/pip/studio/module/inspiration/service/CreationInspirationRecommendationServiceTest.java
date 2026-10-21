package com.pip.studio.module.inspiration.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.service.AccountProfileService;
import com.pip.studio.module.inspiration.model.vo.HotspotListVO;
import com.pip.studio.module.inspiration.model.vo.HotspotItemVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionItemVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionPageVO;
import com.pip.studio.module.inspiration.service.application.CreationInspirationRecommendationService;
import com.pip.studio.module.inspiration.service.application.SubscriptionQueryFacade;
import com.pip.studio.module.inspiration.service.hotspot.HotspotLiveQueryService;
import com.pip.studio.module.publish.model.dto.PublishCapabilityDetailDTO;
import com.pip.studio.module.publish.service.PlatformCapabilityQueryService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreationInspirationRecommendationServiceTest {
    private static final long ACCOUNT_ID = 7L;
    private static final WorkspaceRequestContext CONTEXT = WorkspaceRequestContext.builder()
            .workspaceId(11L).operatorUserId(9L).build();

    @Mock private AccountProfileService profiles;
    @Mock private PlatformCapabilityQueryService capabilities;
    @Mock private SubscriptionQueryFacade subscriptions;
    @Mock private HotspotLiveQueryService hotspots;

    @Test
    void subscriptionRecommendationFindsCreatableSceneOnSecondPage() {
        profile();
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 1, 50))
                .thenReturn(page(51, scenes("video", false, 1, 50)));
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 2, 50))
                .thenReturn(page(51, List.of(scene(51, "image", true))));
        when(subscriptions.listSubscriptions(eq(CONTEXT), any()))
                .thenReturn(InspirationSubscriptionPageVO.builder()
                        .items(List.of(InspirationSubscriptionItemVO.builder()
                                .itemId(42L).title("教育资讯").build())).build());

        assertThat(service().recommend(CONTEXT, ACCOUNT_ID)).hasSize(1);
        verify(capabilities).detail(CONTEXT, ACCOUNT_ID, null, null, null, 2, 50);
    }

    @Test
    void hotspotRecommendationAlsoChecksLaterScenePages() {
        profile();
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 1, 50))
                .thenReturn(page(51, scenes("article", false, 1, 50)));
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 2, 50))
                .thenReturn(page(51, List.of(scene(51, "article", true))));
        when(hotspots.listHotspots(any())).thenReturn(HotspotListVO.builder().items(List.of()).build());

        assertThat(service().recommendHotspots(CONTEXT, ACCOUNT_ID)).isEmpty();
        verify(hotspots).listHotspots(any());
    }

    @Test
    void hotspotRecommendationKeepsHotspotWithoutPrimaryChannelItem() {
        profile();
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 1, 50))
                .thenReturn(page(1, List.of(scene(1, "article", true))));
        when(hotspots.listHotspots(any())).thenReturn(HotspotListVO.builder()
                .items(List.of(HotspotItemVO.builder()
                        .id(101L)
                        .channelItemId(null)
                        .title("只有归一热点来源")
                        .displayTitle("只有归一热点来源")
                        .build()))
                .build());

        assertThat(service().recommendHotspots(CONTEXT, ACCOUNT_ID))
                .extracting(value -> value.hotspotItemId())
                .containsExactly(101L);
    }

    @Test
    void exhaustedBlockedScenesDoNotQueryPrivateSources() {
        profile();
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 1, 50))
                .thenReturn(page(51, scenes("image", false, 1, 50)));
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 2, 50))
                .thenReturn(page(51, List.of(scene(51, "image", false))));

        assertThat(service().recommend(CONTEXT, ACCOUNT_ID)).isEmpty();
        verifyNoInteractions(subscriptions, hotspots);
    }

    @Test
    void moreScenesThanBudgetRemainUndeterminedInsteadOfAbsent() {
        profile();
        for (int number = 1; number <= 4; number++) {
            when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, number, 50))
                    .thenReturn(page(201, scenes("video", false, (number - 1) * 50 + 1, 50)));
        }
        when(subscriptions.listSubscriptions(eq(CONTEXT), any()))
                .thenReturn(InspirationSubscriptionPageVO.builder().items(List.of()).build());

        assertThat(service().recommend(CONTEXT, ACCOUNT_ID)).isEmpty();
        verify(capabilities, never()).detail(CONTEXT, ACCOUNT_ID, null, null, null, 5, 50);
        verify(subscriptions).listSubscriptions(eq(CONTEXT), any());
    }

    @Test
    void disabledPlatformDoesNotBecomeUndeterminedAtPageBudget() {
        profile();
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 1, 50)).thenReturn(
                new PublishCapabilityDetailDTO(11L, ACCOUNT_ID, "wechat_mp", 1L, 1L, 1, 1, 1L,
                        Instant.EPOCH, List.of(PublishCapabilityReasonEnum.PLATFORM_DISABLED), null, List.of(),
                        scenes("image", false, 1, 50), 201));

        assertThat(service().recommend(CONTEXT, ACCOUNT_ID)).isEmpty();
        verify(capabilities, never()).detail(CONTEXT, ACCOUNT_ID, null, null, null, 2, 50);
        verifyNoInteractions(subscriptions, hotspots);
    }

    @Test
    void changedPageTotalDoesNotProveAbsence() {
        profile();
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 1, 50))
                .thenReturn(page(51, scenes("image", false, 1, 50)));
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 2, 50))
                .thenReturn(page(50, List.of()));
        when(subscriptions.listSubscriptions(eq(CONTEXT), any()))
                .thenReturn(InspirationSubscriptionPageVO.builder().items(List.of()).build());

        assertThat(service().recommend(CONTEXT, ACCOUNT_ID)).isEmpty();
        verify(subscriptions).listSubscriptions(eq(CONTEXT), any());
    }

    @Test
    void sameTotalWithDuplicatedPageBoundaryDoesNotProveAbsence() {
        profile();
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 1, 50))
                .thenReturn(page(51, scenes("image", false, 1, 50)));
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 2, 50))
                .thenReturn(page(51, List.of(scene(50, "image", false))));
        when(subscriptions.listSubscriptions(eq(CONTEXT), any()))
                .thenReturn(InspirationSubscriptionPageVO.builder().items(List.of()).build());

        assertThat(service().recommend(CONTEXT, ACCOUNT_ID)).isEmpty();
        verify(subscriptions).listSubscriptions(eq(CONTEXT), any());
    }

    @Test
    void sameTotalWithChangedPlatformVersionDoesNotProveAbsence() {
        profile();
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 1, 50))
                .thenReturn(page(51, scenes("image", false, 1, 50)));
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 2, 50))
                .thenReturn(new PublishCapabilityDetailDTO(11L, ACCOUNT_ID, "wechat_mp", 2L, 1L,
                        1, 1, 1L, Instant.EPOCH, List.of(), null, List.of(),
                        List.of(scene(51, "image", false)), 51));
        when(subscriptions.listSubscriptions(eq(CONTEXT), any()))
                .thenReturn(InspirationSubscriptionPageVO.builder().items(List.of()).build());

        assertThat(service().recommend(CONTEXT, ACCOUNT_ID)).isEmpty();
        verify(subscriptions).listSubscriptions(eq(CONTEXT), any());
    }

    @Test
    void emptyCatalogDoesNotQueryPrivateSources() {
        profile();
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 1, 50))
                .thenReturn(page(0, List.of()));

        assertThat(service().recommend(CONTEXT, ACCOUNT_ID)).isEmpty();
        verifyNoInteractions(subscriptions, hotspots);
    }

    @Test
    void inconsistentZeroTotalRemainsUndetermined() {
        profile();
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 1, 50))
                .thenReturn(page(0, List.of(scene(1, "image", false))));
        when(subscriptions.listSubscriptions(eq(CONTEXT), any()))
                .thenReturn(InspirationSubscriptionPageVO.builder().items(List.of()).build());

        assertThat(service().recommend(CONTEXT, ACCOUNT_ID)).isEmpty();
        verify(subscriptions).listSubscriptions(eq(CONTEXT), any());
    }

    @Test
    void permissionFailureIsNotDowngradedToUnknownOrEmpty() {
        profile();
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 1, 50))
                .thenThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN));

        assertThatThrownBy(() -> service().recommend(CONTEXT, ACCOUNT_ID))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(subscriptions, hotspots);
    }

    private void profile() {
        when(profiles.snapshot(CONTEXT, ACCOUNT_ID)).thenReturn(new AccountProfileSnapshotDTO(
                11L, ACCOUNT_ID, 1, 1, 1, "userConfirmed",
                new AccountProfileSpecDTO(null, "教育", List.of(), null, null, null, null, null, null, null)));
    }

    private PublishCapabilityDetailDTO page(long total, List<PublishCapabilityDetailDTO.SceneDTO> records) {
        return new PublishCapabilityDetailDTO(11L, ACCOUNT_ID, "wechat_mp", 1L, 1L, 1, 1, 1L,
                Instant.EPOCH, List.of(), null, List.of(), records, total);
    }

    private List<PublishCapabilityDetailDTO.SceneDTO> scenes(String type, boolean available, int first, int count) {
        return IntStream.range(first, first + count).mapToObj(index -> scene(index, type, available)).toList();
    }

    private PublishCapabilityDetailDTO.SceneDTO scene(long id, String type, boolean available) {
        var ref = new PlatformSceneRefDTO(id, "wechat_mp", "scene-" + id, "场景", type, null,
                "serverApi", "saveDraft", "draftSaved", 1L, null, !available, false, 1L);
        var check = PublishCapabilityDetailDTO.CheckDTO.of(available ? List.of()
                : List.of(PublishCapabilityReasonEnum.SCENE_DISABLED), List.of());
        return new PublishCapabilityDetailDTO.SceneDTO(ref, null, null, null, null, check, check, check);
    }

    private CreationInspirationRecommendationService service() {
        return new CreationInspirationRecommendationService(profiles, capabilities, subscriptions, hotspots);
    }
}
