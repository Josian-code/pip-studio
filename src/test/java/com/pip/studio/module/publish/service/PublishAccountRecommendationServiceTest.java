package com.pip.studio.module.publish.service;

import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.module.account.model.dto.AccountRecommendationCandidatesDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountSummaryDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.service.AccountMatchFeatureService;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.content.model.dto.ContentRecommendationSignalsDTO;
import com.pip.studio.module.content.service.ContentRecommendationSignalsService;
import com.pip.studio.module.publish.model.dto.PublishCapabilityDetailDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 有界推荐资产；检查真实编排调用数，不代替授权环境的物理分页/规模运行验收。 */
@ExtendWith(MockitoExtension.class)
class PublishAccountRecommendationServiceTest {
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(1L).operatorUserId(2L).build();
    @Mock private WorkspaceService workspace;
    @Mock private ContentRecommendationSignalsService content;
    @Mock private PlatformAccountService accounts;
    @Mock private PlatformCapabilityQueryService capabilities;
    @Mock private PublishRecommendationFeedbackService feedback;
    private PublishAccountRecommendationService service;

    @BeforeEach
    void setup() {
        service = new PublishAccountRecommendationService(workspace, content, accounts, new AccountMatchFeatureService(), capabilities, feedback);
        when(content.frozenSignals(context, 3L)).thenReturn(new ContentRecommendationSignalsDTO("image", "AI", "Guide", "Steps", "Readers", "Clear", List.of()));
        when(feedback.markedCandidates(eq(context), eq(3L), anyList())).thenReturn(Set.of());
    }

    @Test
    void laterPagesAreFilteredByContentTypeAndSecondAccountOfSamePlatformCanBeSelected() {
        candidates(List.of(account(10, "fixture_platform"), account(11, "fixture_platform")), false);
        when(capabilities.detail(eq(context), eq(10L), isNull(), eq(3L), isNull(), eq("image"), eq(1), eq(50)))
                .thenReturn(page(10, "fixture_platform", 0, 1L, List.of()));
        when(capabilities.detail(eq(context), eq(11L), isNull(), eq(3L), isNull(), eq("image"), eq(1), eq(50)))
                .thenReturn(page(11, "fixture_platform", 51, 1L, scenes("fixture_platform", 1, 50, false)));
        when(capabilities.detail(eq(context), eq(11L), isNull(), eq(3L), isNull(), eq("image"), eq(2), eq(50)))
                .thenReturn(page(11, "fixture_platform", 51, 1L, scenes("fixture_platform", 51, 1, true)));
        var result = service.recommend(context, 3L);
        assertThat(result.records()).hasSize(1);
        assertThat(result.records().getFirst().accountId()).isEqualTo("11");
        assertThat(result.records().getFirst().sceneKey()).endsWith("0051");
        assertThat(result.scan().checkedAccounts()).isEqualTo(2);
        assertThat(result.scan().checkedScenes()).isEqualTo(51);
        assertThat(result.scan().sceneTruncated()).isFalse();
        verify(accounts).recommendationCandidateBatch(eq(context), eq("image"), anyList(), anyList(), anyList(),
                eq("ai guide steps"));
    }

    @Test
    void capabilityBudgetCannotBeMisreportedAsCompleteOrCandidateRecallOverflow() {
        candidates(IntStream.rangeClosed(1, 25).mapToObj(id -> account(id, "platform_" + id)).toList(), false);
        when(capabilities.detail(eq(context), anyLong(), isNull(), eq(3L), isNull(), eq("image"), eq(1), eq(50)))
                .thenAnswer(call -> page(call.getArgument(1), "platform_" + call.getArgument(1), 0, 1L, List.of()));
        var result = service.recommend(context, 3L);
        assertThat(result.records()).isEmpty();
        assertThat(result.scan().capabilityTruncated()).isTrue();
        assertThat(result.scan().candidateTruncated()).isFalse();
        assertThat(result.scan().checkedAccounts()).isEqualTo(24);
        verify(capabilities, times(24)).detail(eq(context), anyLong(), isNull(), eq(3L), isNull(), eq("image"), eq(1), eq(50));
    }

    @Test
    void tenPlatformLimitReportsUnvisitedCandidatesAndNeverChecksEleventh() {
        candidates(IntStream.rangeClosed(1, 11).mapToObj(id -> account(id, "platform_" + id)).toList(), false);
        when(capabilities.detail(eq(context), anyLong(), isNull(), eq(3L), isNull(), eq("image"), eq(1), eq(50)))
                .thenAnswer(call -> page(call.getArgument(1), "platform_" + call.getArgument(1), 1, 1L,
                        scenes("platform_" + call.getArgument(1), 1, 1, true)));
        var result = service.recommend(context, 3L);
        assertThat(result.records()).hasSize(10);
        assertThat(result.scan().platformTruncated()).isTrue();
        assertThat(result.scan().checkedAccounts()).isEqualTo(10);
        verify(capabilities, never()).detail(eq(context), eq(11L), any(), any(), any(), any(), anyInt(), anyInt());
    }

    @Test
    void sceneBudgetStopsAtFourPagesAndReportsTruncationWithEmptyRecords() {
        candidates(List.of(account(10, "fixture_platform")), true);
        when(capabilities.detail(eq(context), eq(10L), isNull(), eq(3L), isNull(), eq("image"), anyInt(), eq(50)))
                .thenAnswer(call -> page(10, "fixture_platform", 201, 1L,
                        scenes("fixture_platform", (call.<Integer>getArgument(6) - 1) * 50 + 1, 50, false)));
        var result = service.recommend(context, 3L);
        assertThat(result.records()).isEmpty();
        assertThat(result.scan().candidateTruncated()).isTrue();
        assertThat(result.scan().sceneTruncated()).isTrue();
        assertThat(result.scan().checkedScenes()).isEqualTo(200);
        verify(capabilities, times(4)).detail(eq(context), eq(10L), isNull(), eq(3L), isNull(), eq("image"), anyInt(), eq(50));
    }

    @Test
    void duplicatePageStopsInsteadOfRestartingUntilStable() {
        candidates(List.of(account(10, "fixture_platform")), false);
        var first = page(10, "fixture_platform", 101, 1L, scenes("fixture_platform", 1, 50, false));
        when(capabilities.detail(eq(context), eq(10L), isNull(), eq(3L), isNull(), eq("image"), anyInt(), eq(50)))
                .thenReturn(first);
        var result = service.recommend(context, 3L);
        assertThat(result.scan().snapshotChanged()).isTrue();
        assertThat(result.scan().checkedScenes()).isEqualTo(50);
        verify(capabilities, times(2)).detail(eq(context), eq(10L), isNull(), eq(3L), isNull(), eq("image"), anyInt(), eq(50));
    }

    @Test
    void changedAccountVersionPreservesOnlyPreviouslyCheckedResult() {
        candidates(List.of(account(10, "fixture_platform")), false);
        when(capabilities.detail(eq(context), eq(10L), isNull(), eq(3L), isNull(), eq("image"), eq(1), eq(50)))
                .thenReturn(page(10, "fixture_platform", 51, 1L, scenes("fixture_platform", 1, 50, false)));
        when(capabilities.detail(eq(context), eq(10L), isNull(), eq(3L), isNull(), eq("image"), eq(2), eq(50)))
                .thenReturn(page(10, "fixture_platform", 51, 2L, scenes("fixture_platform", 51, 1, true)));
        var result = service.recommend(context, 3L);
        assertThat(result.records()).isEmpty();
        assertThat(result.scan().snapshotChanged()).isTrue();
        assertThat(result.scan().checkedScenes()).isEqualTo(50);
    }

    private void candidates(List<PlatformAccountSummaryDTO> values, boolean truncated) {
        when(accounts.recommendationCandidateBatch(eq(context), eq("image"), anyList(), anyList(), anyList(), anyString()))
                .thenReturn(new AccountRecommendationCandidatesDTO(values, truncated));
    }

    private PlatformAccountSummaryDTO account(long id, String platform) {
        return new PlatformAccountSummaryDTO(id, 1L, platform, platform, true, "Account", "identity", "authorized",
                false, List.of("AI"), 1, "Readers", "Clear", 3, 3, null, 1, "userConfirmed", "");
    }

    private PublishCapabilityDetailDTO page(long account, String platform, long total, Long accountVersion,
            List<PublishCapabilityDetailDTO.SceneDTO> scenes) {
        return new PublishCapabilityDetailDTO(1L, account, platform, 1L, accountVersion, 1, 1, 1L,
                Instant.now(), List.of(), null, List.of(), scenes, total);
    }

    private List<PublishCapabilityDetailDTO.SceneDTO> scenes(String platform, int first, int count, boolean available) {
        return IntStream.range(first, first + count).mapToObj(id -> {
            var scene = new PlatformSceneRefDTO((long) id, platform, platform + ".image." + String.format("%04d", id),
                    "Gallery", "image", "imageGallery", "serverApi", "saveDraft", "draftSaved", 1L, null, false, false, 1L);
            var check = PublishCapabilityDetailDTO.CheckDTO.of(available ? List.of()
                    : List.of(PublishCapabilityReasonEnum.SCENE_DISABLED), List.of());
            return new PublishCapabilityDetailDTO.SceneDTO(scene, 1, "hash", "fixture_adapter",
                    new PublishCapabilityDetailDTO.AdapterDTO("fixture_adapter", 1, true, true, false, false, false, false),
                    check, check, check);
        }).toList();
    }
}
