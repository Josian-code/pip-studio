package com.pip.studio.module.inspiration.service;

import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.module.inspiration.model.vo.HotspotRefreshVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotGlobalRefreshSchedulerService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotRefreshOrchestrationService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotGlobalRefreshSchedulerServiceTest {

    @Mock
    private HotspotRefreshOrchestrationService hotspotRefreshOrchestrationService;

    @Test
    void dispatchDueRefreshScansOncePerTwoSecondWindowAndSubmitsDueSourceJobsOnly() {
        when(hotspotRefreshOrchestrationService.submitDueSourceRefreshJobs(any(WorkspaceRequestContext.class))).thenReturn(HotspotRefreshVO.builder()
                .ok(true)
                .channelCount(35)
                .refreshedCount(3)
                .build());
        HotspotGlobalRefreshSchedulerService scheduler = new HotspotGlobalRefreshSchedulerService(
                hotspotRefreshOrchestrationService
        );

        HotspotRefreshVO first = scheduler.dispatchDueRefresh(Instant.parse("2026-07-01T08:00:10Z"));
        HotspotRefreshVO duplicate = scheduler.dispatchDueRefresh(Instant.parse("2026-07-01T08:00:11Z"));
        HotspotRefreshVO next = scheduler.dispatchDueRefresh(Instant.parse("2026-07-01T08:00:12Z"));

        assertThat(first).isNotNull();
        assertThat(duplicate).isNull();
        assertThat(next).isNotNull();

        ArgumentCaptor<WorkspaceRequestContext> contextCaptor = ArgumentCaptor.forClass(WorkspaceRequestContext.class);
        verify(hotspotRefreshOrchestrationService, org.mockito.Mockito.times(2)).submitDueSourceRefreshJobs(contextCaptor.capture());
        verify(hotspotRefreshOrchestrationService, never()).submitRefreshJob(any());
        assertThat(contextCaptor.getAllValues())
                .extracting(WorkspaceRequestContext::getWorkspaceId)
                .containsExactly(BasicConstant.SYSTEM_WORKSPACE_ID, BasicConstant.SYSTEM_WORKSPACE_ID);
        assertThat(contextCaptor.getAllValues())
                .extracting(WorkspaceRequestContext::getOperatorUserId)
                .containsExactly(BasicConstant.SYSTEM_PRINCIPAL_USER_ID, BasicConstant.SYSTEM_PRINCIPAL_USER_ID);
        assertThat(contextCaptor.getAllValues())
                .extracting(WorkspaceRequestContext::getMemberRole)
                .containsExactly(WorkspaceService.ROLE_OWNER, WorkspaceService.ROLE_OWNER);
        assertThat(contextCaptor.getAllValues())
                .extracting(WorkspaceRequestContext::getRequestSource)
                .containsExactly("schedule", "schedule");
        assertThat(contextCaptor.getAllValues())
                .extracting(WorkspaceRequestContext::getTraceId)
                .containsExactly("scheduled-source-scanner:891446405", "scheduled-source-scanner:891446406");
    }

    @Test
    void dispatchDueRefreshScansAgainAfterSkippedWindows() {
        when(hotspotRefreshOrchestrationService.submitDueSourceRefreshJobs(any(WorkspaceRequestContext.class))).thenReturn(HotspotRefreshVO.builder()
                .ok(true)
                .channelCount(35)
                .refreshedCount(3)
                .build());
        HotspotGlobalRefreshSchedulerService scheduler = new HotspotGlobalRefreshSchedulerService(
                hotspotRefreshOrchestrationService
        );

        HotspotRefreshVO first = scheduler.dispatchDueRefresh(Instant.parse("2026-07-01T08:00:10Z"));
        HotspotRefreshVO later = scheduler.dispatchDueRefresh(Instant.parse("2026-07-01T09:00:10Z"));

        assertThat(first).isNotNull();
        assertThat(later).isNotNull();
        ArgumentCaptor<WorkspaceRequestContext> contextCaptor = ArgumentCaptor.forClass(WorkspaceRequestContext.class);
        verify(hotspotRefreshOrchestrationService, org.mockito.Mockito.times(2)).submitDueSourceRefreshJobs(contextCaptor.capture());
        verify(hotspotRefreshOrchestrationService, never()).submitRefreshJob(any());
        assertThat(contextCaptor.getAllValues())
                .extracting(WorkspaceRequestContext::getTraceId)
                .containsExactly("scheduled-source-scanner:891446405", "scheduled-source-scanner:891448205");
    }

    @Test
    void dispatchDueRefreshRetriesSameWindowWhenJobSubmissionFails() {
        when(hotspotRefreshOrchestrationService.submitDueSourceRefreshJobs(any(WorkspaceRequestContext.class)))
                .thenThrow(new IllegalStateException("job center unavailable"))
                .thenReturn(HotspotRefreshVO.builder()
                        .ok(true)
                        .channelCount(35)
                        .refreshedCount(3)
                        .build());
        HotspotGlobalRefreshSchedulerService scheduler = new HotspotGlobalRefreshSchedulerService(
                hotspotRefreshOrchestrationService
        );

        assertThatThrownBy(() -> scheduler.dispatchDueRefresh(Instant.parse("2026-07-01T08:00:10Z")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("job center unavailable");
        HotspotRefreshVO retry = scheduler.dispatchDueRefresh(Instant.parse("2026-07-01T08:00:11Z"));

        assertThat(retry).isNotNull();
        ArgumentCaptor<WorkspaceRequestContext> contextCaptor = ArgumentCaptor.forClass(WorkspaceRequestContext.class);
        verify(hotspotRefreshOrchestrationService, org.mockito.Mockito.times(2)).submitDueSourceRefreshJobs(contextCaptor.capture());
        verify(hotspotRefreshOrchestrationService, never()).submitRefreshJob(any());
        assertThat(contextCaptor.getAllValues())
                .extracting(WorkspaceRequestContext::getTraceId)
                .containsExactly("scheduled-source-scanner:891446405", "scheduled-source-scanner:891446405");
    }

    @Test
    void currentPolicyCanPauseResumeAndChangeScanIntervalWithoutRestart() {
        var config = org.mockito.Mockito.mock(com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService.class);
        var policy = com.pip.studio.module.inspiration.service.ops.InspirationConfigPolicy.effective("collection", null)
                .put("scheduledEnabled", false).put("scanIntervalSeconds", 30);
        when(config.effectiveConfig("collection")).thenReturn(policy);
        when(hotspotRefreshOrchestrationService.submitDueSourceRefreshJobs(any()))
                .thenReturn(HotspotRefreshVO.builder().ok(true).build());
        var scheduler = new HotspotGlobalRefreshSchedulerService(hotspotRefreshOrchestrationService);
        scheduler.setConfigService(config);
        Instant now = Instant.parse("2026-09-05T08:00:00Z");
        assertThat(scheduler.dispatchDueRefresh(now)).isNull();
        verify(hotspotRefreshOrchestrationService, never()).submitDueSourceRefreshJobs(any());
        policy.put("scheduledEnabled", true);
        assertThat(scheduler.dispatchDueRefresh(now.plusSeconds(2))).isNotNull();
        assertThat(scheduler.dispatchDueRefresh(now.plusSeconds(10))).isNull();
        policy.put("scanIntervalSeconds", 5);
        assertThat(scheduler.dispatchDueRefresh(now.plusSeconds(12))).isNotNull();
    }

    @Test
    void systemPrincipalAndWorkspaceSeedsAreNonInteractiveAndActiveMembers() throws Exception {
        String userSeed = java.nio.file.Files.readString(java.nio.file.Path.of("sql/user/02_init_data.sql"));
        String workspaceSeed = java.nio.file.Files.readString(java.nio.file.Path.of("sql/workspace/02_init_data.sql"));

        assertThat(userSeed)
                .contains(String.valueOf(BasicConstant.SYSTEM_PRINCIPAL_USER_ID))
                .contains("NULL,\n    'Pip Studio System',\n    NULL,\n    'system',\n    'system'")
                .contains("\"loginAllowed\":false");
        assertThat(workspaceSeed)
                .contains(String.valueOf(BasicConstant.SYSTEM_WORKSPACE_ID))
                .contains(String.valueOf(BasicConstant.SYSTEM_WORKSPACE_MEMBER_ID))
                .contains("\"systemWorkspace\":true")
                .contains("'owner',\n    'active'");
    }

}
