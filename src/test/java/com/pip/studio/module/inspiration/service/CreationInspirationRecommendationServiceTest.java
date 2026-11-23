package com.pip.studio.module.inspiration.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.AccountProfileSnapshotDTO;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import com.pip.studio.module.content.model.dto.ContentCreationCapabilityDTO;
import com.pip.studio.module.account.service.AccountMatchFeatureService;
import com.pip.studio.module.content.service.CreativeBriefService;
import com.pip.studio.module.content.service.CreativeRequirementService;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefPreviewDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementsDTO;
import com.pip.studio.module.content.model.form.CreativeBriefPreviewForm;
import com.pip.studio.common.enums.CreationEntryEnum;
import com.pip.studio.common.enums.CreationMethodEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreationInspirationRecommendationServiceTest {
    private static final long ACCOUNT_ID = 7L;
    private static final WorkspaceRequestContext CONTEXT = WorkspaceRequestContext.builder()
            .workspaceId(11L).operatorUserId(9L).build();

    @Mock private CreativeBriefService briefs;
    private final AccountMatchFeatureService matchFeatures = new AccountMatchFeatureService();
    private final CreativeBriefPreviewForm form = form("", CreativeRequirementsDTO.empty());
    @Mock private PlatformCapabilityQueryService capabilities;
    @Mock private SubscriptionQueryFacade subscriptions;
    @Mock private HotspotLiveQueryService hotspots;

    @Test
    void missingModelStillAllowsBothKindsOfReadOnlyRecommendations() {
        profile();
        capabilities(List.of(PublishCapabilityReasonEnum.MODEL_CONFIGURATION_MISSING));
        when(subscriptions.listSubscriptions(eq(CONTEXT), any())).thenReturn(InspirationSubscriptionPageVO.builder()
                .items(List.of(InspirationSubscriptionItemVO.builder().itemId(42L).title("教育资讯").build())).build());
        when(hotspots.listHotspots(any())).thenReturn(HotspotListVO.builder()
                .items(List.of(HotspotItemVO.builder().id(101L).title("公开热点").build())).build());
        assertThat(service().recommend(CONTEXT, form)).hasSize(1);
        assertThat(service().recommendHotspots(CONTEXT, form)).hasSize(1);
    }

    @Test
    void permissionAndUnknownBlockersCannotBeTreatedAsMissingModels() {
        profile();
        capabilities(List.of(PublishCapabilityReasonEnum.MODEL_CONFIGURATION_MISSING,
                PublishCapabilityReasonEnum.PERMISSION_MISSING));
        assertThat(service().recommend(CONTEXT, form)).isEmpty();
        assertThat(service().recommendHotspots(CONTEXT, form)).isEmpty();
        verifyNoInteractions(subscriptions, hotspots);
    }

    @Test
    void disabledPlatformDoesNotQuerySourcesEvenIfCreationModelExists() {
        profile();
        var available = page(List.of());
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 1, 50)).thenReturn(
                new PublishCapabilityDetailDTO(11L, ACCOUNT_ID, "wechat_mp", 1L, 1L, 1, 1, 1L,
                        Instant.EPOCH, List.of(PublishCapabilityReasonEnum.PLATFORM_DISABLED), null,
                        available.creationForms(), List.of(), 0));
        assertThat(service().recommend(CONTEXT, form)).isEmpty();
        verifyNoInteractions(subscriptions, hotspots);
    }

    @Test
    void unimplementedProductionCannotBeEnabledByEmptyBlockers() {
        profile();
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 1, 50)).thenReturn(
                new PublishCapabilityDetailDTO(11L, ACCOUNT_ID, "wechat_mp", 1L, 1L, 1, 1, 1L,
                        Instant.EPOCH, List.of(), null, List.of(new ContentCreationCapabilityDTO(
                            CreationContentTypeEnum.VIDEO, false, false, List.of())), List.of(), 0));
        assertThat(service().recommend(CONTEXT, form)).isEmpty();
        verifyNoInteractions(subscriptions, hotspots);
    }

    @Test
    void permissionFailureIsNotDowngradedToEmpty() {
        profile();
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 1, 50))
                .thenThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN));
        assertThatThrownBy(() -> service().recommend(CONTEXT, form)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(subscriptions, hotspots);
    }

    @Test
    void temporaryFactorsAndGoalDriveBothRecommendationsWithoutReadingASecondProfile() throws Exception {
        var requirements = new ObjectMapper().readValue("""
                {"domain":"健康","topics":["营养"],"audience":"退休人群","positioning":"生活"}
                """, CreativeRequirementsDTO.class);
        var current = form("跑步", requirements);
        when(briefs.preview(CONTEXT, current)).thenReturn(preview(current));
        capabilities(List.of());
        var keywords = new java.util.ArrayList<String>();
        when(hotspots.listHotspots(any())).thenAnswer(call -> {
            var keyword = ((com.pip.studio.module.inspiration.model.form.HotspotListForm) call.getArgument(0)).getKeyword();
            keywords.add(keyword);
            return HotspotListVO.builder().items(List.of(HotspotItemVO.builder()
                    .id(keyword.equals("跑步") ? 101L : 102L).title(keyword).build())).build();
        });
        when(subscriptions.listSubscriptions(eq(CONTEXT), any())).thenAnswer(call -> {
            var keyword = ((com.pip.studio.module.inspiration.model.form.InspirationSubscriptionListForm) call.getArgument(1)).getKeyword();
            keywords.add(keyword);
            return InspirationSubscriptionPageVO.builder().items(List.of(InspirationSubscriptionItemVO.builder()
                    .itemId(201L).title(keyword).build())).build();
        });

        var hot = service().recommendHotspots(CONTEXT, current);
        var subscriptionsResult = service().recommend(CONTEXT, current);

        assertThat(keywords).contains("跑步", "健康", "营养", "退休人群", "生活").doesNotContain("教育");
        assertThat(hot).extracting(value -> value.hotspotItemId()).containsExactly(102L, 101L);
        assertThat(hot.get(1).reason()).contains("创作目标", "跑步", "字面关联");
        assertThat(subscriptionsResult).hasSize(1);
        verify(briefs, org.mockito.Mockito.times(2)).preview(CONTEXT, current);
    }

    @Test
    void previewVersionOrPermissionFailureStopsEveryCandidateRead() {
        when(briefs.preview(CONTEXT, form)).thenThrow(new BusinessException(Code.ACCOUNT_VERSION_CONFLICT));
        assertThatThrownBy(() -> service().recommend(CONTEXT, form)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(capabilities, subscriptions, hotspots);
    }

    private void profile() {
        when(briefs.preview(CONTEXT, form)).thenReturn(preview(form));
    }

    private CreativeBriefPreviewDTO preview(CreativeBriefPreviewForm value) {
        var profile = new AccountProfileSnapshotDTO(11L, ACCOUNT_ID, 1, 1, 1, "userConfirmed",
                new AccountProfileSpecDTO(null, "教育", List.of(), null, null, null, null, null, null, null));
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var requirements = new CreativeRequirementService(factory.getValidator());
            return new CreativeBriefPreviewDTO(value.input(), profile,
                    requirements.merge(requirements.normalize(value.input().requirements()), profile, CreationContentTypeEnum.ARTICLE),
                    List.of(), true, false);
        }
    }

    private CreativeBriefPreviewForm form(String intent, CreativeRequirementsDTO requirements) {
        return new CreativeBriefPreviewForm(11L, 1, 1, new CreativeBriefInputDTO(CreationEntryEnum.CREATION,
                CreationModeEnum.SOCIAL, CreationMethodEnum.INSPIRATION, CreationContentTypeEnum.ARTICLE,
                null, ACCOUNT_ID, null, intent, requirements, List.of(), null, List.of()));
    }

    private void capabilities(List<PublishCapabilityReasonEnum> blockers) {
        when(capabilities.detail(CONTEXT, ACCOUNT_ID, null, null, null, 1, 50)).thenReturn(page(blockers));
    }

    private PublishCapabilityDetailDTO page(List<PublishCapabilityReasonEnum> blockers) {
        return new PublishCapabilityDetailDTO(11L, ACCOUNT_ID, "wechat_mp", 1L, 1L, 1, 1, 1L,
                Instant.EPOCH, List.of(), null, List.of(new ContentCreationCapabilityDTO(
                    CreationContentTypeEnum.ARTICLE, true, blockers.isEmpty(), blockers)), List.of(), 0);
    }

    private CreationInspirationRecommendationService service() {
        return new CreationInspirationRecommendationService(briefs, matchFeatures, capabilities, subscriptions, hotspots);
    }
}
