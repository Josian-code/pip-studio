package com.pip.studio.module.publish.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.publish.mapper.PublishAccountAdminQueryMapper;
import com.pip.studio.module.publish.model.dto.PublishAccountRecordDTO;
import com.pip.studio.module.publish.model.dto.PublishAccountRefDTO;
import com.pip.studio.module.publish.model.dto.PublishManagementStatisticsRowDTO;
import com.pip.studio.module.publish.model.dto.PublishStatisticsDTO;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.IntStream;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_ACCOUNT_READ;
import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PublishAccountAdminQueryServiceTest {
    @Mock private AdminPermissionService adminPermissions;
    @Mock private PublishAccountAdminQueryMapper queries;
    @Mock private com.pip.studio.module.content.service.CreativeRecordQueryService contentQueries;
    @InjectMocks private PublishAccountAdminQueryService service;
    private final CurrentUserIdentity actor = new CurrentUserIdentity(9L, "管理人员", "admin");

    @Test
    void platformPageUsesOneBoundedAggregationAndSuppliesZerosForPlatformsWithoutFacts() {
        var keys = IntStream.range(0, 100).mapToObj(value -> "platform." + value).toList();
        var row = statistics("platform.3", null, null);
        when(queries.selectPlatformStatistics(keys)).thenReturn(List.of(row));

        var result = service.platformStatistics(actor, keys);

        assertThat(result).hasSize(100);
        assertThat(result.get("platform.3").packageCount()).isEqualTo(4);
        assertThat(result.get("platform.3").attemptCount()).isEqualTo(7);
        assertThat(result.get("platform.3").draftSavedCount()).isEqualTo(2);
        assertThat(result.get("platform.3").publicCount()).isEqualTo(1);
        assertThat(result.get("platform.4")).isEqualTo(PublishStatisticsDTO.empty());
        verify(adminPermissions).require(actor, SOCIAL_PLATFORM_READ);
        verify(queries, times(1)).selectPlatformStatistics(keys);
        verifyNoMoreInteractions(queries);
    }

    @Test
    void accountPageAggregatesExactWorkspaceAccountPairsOnceWithoutDefaultWorkspaceLookup() {
        var refs = List.of(new PublishAccountRefDTO(200L, 7L), new PublishAccountRefDTO(300L, 8L));
        when(queries.selectAccountStatistics(refs)).thenReturn(List.of(statistics(null, 300L, 8L)));

        var result = service.accountStatistics(actor, refs);

        assertThat(result.get(7L)).isEqualTo(PublishStatisticsDTO.empty());
        assertThat(result.get(8L).attemptCount()).isEqualTo(7);
        verify(adminPermissions).require(actor, SOCIAL_PLATFORM_ACCOUNT_READ);
        verify(queries, times(1)).selectAccountStatistics(refs);
        verifyNoMoreInteractions(queries);
    }

    @Test
    void duplicatePairsDoNotDuplicateStatisticsAndConflictingSpacesAreRejectedBeforeSql() {
        var ref = new PublishAccountRefDTO(200L, 7L);
        when(queries.selectAccountStatistics(List.of(ref))).thenReturn(List.of());
        assertThat(service.accountStatistics(actor, List.of(ref, ref))).hasSize(1);
        assertThatThrownBy(() -> service.accountStatistics(actor,
                List.of(ref, new PublishAccountRefDTO(300L, 7L)))).isInstanceOf(BusinessException.class);
        verify(queries, times(1)).selectAccountStatistics(anyList());
    }

    @Test
    void platformAndAccountPermissionsBlockQueriesEvenForAnAdminRole() {
        doThrow(new BusinessException(Code.ADMIN_PERMISSION_DENIED))
                .when(adminPermissions).require(actor, SOCIAL_PLATFORM_READ);
        doThrow(new BusinessException(Code.ADMIN_PERMISSION_DENIED))
                .when(adminPermissions).require(actor, SOCIAL_PLATFORM_ACCOUNT_READ);

        assertThatThrownBy(() -> service.platformStatistics(actor, List.of("douyin"))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.accountStatistics(actor, 200L, 7L)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.pageAccountRecords(actor, 200L, 7L, 1, 20)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.pageAccountAttempts(actor, 200L, 7L, 1, 20)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(queries);
    }

    @Test
    void oversizedBatchesAndIncompleteAccountLocatorsCannotStartAnUnboundedQuery() {
        assertThatThrownBy(() -> service.platformStatistics(actor,
                IntStream.range(0, 101).mapToObj(value -> "p." + value).toList())).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.platformStatistics(actor, List.of("a".repeat(65)))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.accountStatistics(actor,
                IntStream.range(0, 101).mapToObj(value -> new PublishAccountRefDTO(200L, (long) value + 1)).toList()))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.accountStatistics(actor, null, 7L)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.accountStatistics(actor, 200L, null)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.pageAccountRecords(actor, 0L, 7L, 1, 20)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(queries);
    }

    @Test
    void emptyBatchStillChecksPermissionAndDoesNotMeanAllPlatformsOrAccounts() {
        assertThat(service.platformStatistics(actor, List.of())).isEmpty();
        assertThat(service.accountStatistics(actor, List.of())).isEmpty();
        verify(adminPermissions).require(actor, SOCIAL_PLATFORM_READ);
        verify(adminPermissions).require(actor, SOCIAL_PLATFORM_ACCOUNT_READ);
        verifyNoInteractions(queries);
    }

    @Test
    void packagePageKeepsRetryCountSeparateAndDelegatesOffsetAndLimitToTheDatabase() {
        var row = record(200L, 7L, "draftSaved");
        when(queries.countAccountPackages(200L, 7L)).thenReturn(45L);
        when(queries.selectAccountPackagePage(200L, 7L, 40L, 20)).thenReturn(List.of(row));

        var page = service.pageAccountRecords(actor, 200L, 7L, 3, null);

        assertThat(page.getTotalCount()).isEqualTo(45);
        assertThat(page.getRecords()).containsExactly(row);
        assertThat(page.getRecords().getFirst().deliveryStatus()).isEqualTo("draftSaved");
        verify(queries).selectAccountPackagePage(200L, 7L, 40L, 20);
        verify(queries, never()).selectAccountAttemptPage(any(), any(), anyLong(), anyInt());
    }

    @Test
    void attemptHistoryPagesActualAttemptsAndDoesNotSilentlyUseThePackageList() {
        when(queries.countAccountAttempts(200L, 7L)).thenReturn(47L);
        when(queries.selectAccountAttemptPage(200L, 7L, 20L, 20))
                .thenReturn(List.of(record(200L, 7L, "unknown")));

        var page = service.pageAccountAttempts(actor, 200L, 7L, 2, 20);

        assertThat(page.getTotalCount()).isEqualTo(47);
        assertThat(page.getRecords().getFirst().deliveryStatus()).isEqualTo("unknown");
        verify(queries).selectAccountAttemptPage(200L, 7L, 20L, 20);
        verify(queries, never()).countAccountPackages(any(), any());
    }

    @Test
    void invalidPaginationFailsBeforeCountingAndZeroResultsDoNotReadRows() {
        assertThatThrownBy(() -> service.pageAccountRecords(actor, 200L, 7L, 0, 20)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.pageAccountRecords(actor, 200L, 7L, 1_000_001, 20)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.pageAccountAttempts(actor, 200L, 7L, 1, 101)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(queries);
        assertThat(service.pageAccountRecords(actor, 200L, 7L, null, null).getRecords()).isEmpty();
        verify(queries).countAccountPackages(200L, 7L);
        verifyNoMoreInteractions(queries);
    }

    @Test
    void incompatibleAccountProjectionCannotEscapeTheRequestedWorkspace() {
        when(queries.selectAccountStatistics(anyList())).thenReturn(List.of(statistics(null, 300L, 7L)));
        assertThatThrownBy(() -> service.accountStatistics(actor, 200L, 7L)).isInstanceOf(BusinessException.class);
        when(queries.countAccountPackages(200L, 7L)).thenReturn(1L);
        when(queries.selectAccountPackagePage(200L, 7L, 0L, 20)).thenReturn(List.of(record(300L, 7L, "public")));
        assertThatThrownBy(() -> service.pageAccountRecords(actor, 200L, 7L, 1, 20)).isInstanceOf(BusinessException.class);
    }

    private PublishManagementStatisticsRowDTO statistics(String platformKey, Long workspaceId, Long accountId) {
        var row = new PublishManagementStatisticsRowDTO();
        row.setPlatformKey(platformKey); row.setWorkspaceId(workspaceId); row.setAccountId(accountId);
        row.setPackageCount(4); row.setAttemptCount(7); row.setDraftSavedCount(2);
        row.setUnderReviewCount(1); row.setPublicCount(1);
        row.setLastAttemptTime(LocalDateTime.of(2026, 10, 9, 12, 0));
        return row;
    }

    @Test
    void recordClassificationUsesItsFrozenBodyAndRejectsAnUnrelatedWork() {
        var row = record(200L, 7L, "draftSaved").withContentBodyId(99L);
        when(queries.countAccountPackages(200L, 7L)).thenReturn(1L);
        when(queries.selectAccountPackagePage(200L, 7L, 0L, 20)).thenReturn(List.of(row));
        when(contentQueries.adminCreationOrigins(actor, 200L, List.of(99L))).thenReturn(java.util.Map.of(99L,
                new com.pip.studio.module.content.model.dto.ContentCreationOriginDTO(99L, row.contentItemId(), "general", "independent")));
        var result = service.pageAccountRecords(actor, 200L, 7L, 1, 20).getRecords().getFirst();
        assertThat(result.creationMode()).isEqualTo("general");
        assertThat(result.creationMethod()).isEqualTo("independent");
        assertThat(result.deliveryStatus()).isEqualTo("draftSaved");
        when(contentQueries.adminCreationOrigins(actor, 200L, List.of(99L))).thenReturn(java.util.Map.of(99L,
                new com.pip.studio.module.content.model.dto.ContentCreationOriginDTO(99L, 9999L, "social", "inspiration")));
        assertThatThrownBy(() -> service.pageAccountRecords(actor, 200L, 7L, 1, 20)).isInstanceOf(BusinessException.class);
    }

    private PublishAccountRecordDTO record(Long workspaceId, Long accountId, String status) {
        return new PublishAccountRecordDTO(workspaceId, accountId, 10L, 11L, 12L, 13L, 14L, 15L, 16L,
                null, "wechat_mp", "wechat_article", "article", "真实草稿作品", "prepared", "succeeded",
                "saveDraft", status, "draftSaved", "succeeded", null, null, null, true,
                LocalDateTime.of(2026, 10, 9, 12, 0), null, null, null, null, null, null);
    }
}
