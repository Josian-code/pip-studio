package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchTarget;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelCollectJobForm;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelCollectJobVO;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.execution.service.JobArtifactQueryService;
import com.pip.studio.module.execution.model.dto.JobBatchRecoveryProgressDTO;
import com.pip.studio.module.inspiration.mapper.InspirationNewsAdminMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelGovernanceRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchPolicyDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchImpactRow;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminChangePreviewSnapshot;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminBatchJobForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminBatchPreviewForm;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminBatchPreviewVO;
import com.pip.studio.module.inspiration.service.ops.HotspotCacheService;
import com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationAdminBatchGovernanceServiceTest {

    @Mock
    private TbInspirationChannelMapper channelMapper;
    @Mock
    private TbInspirationPlatformMapper platformMapper;
    @Mock
    private InspirationNewsAdminMapper adminMapper;
    @Mock
    private InspirationAdminChangePreviewCacheService previewCacheService;
    @Mock
    private HotspotCacheService hotspotCacheService;
    @Mock
    private CommandService commandService;
    @Mock
    private JobService jobService;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private InspirationNewsConfigService configService;

    @Mock
    private JobArtifactQueryService artifactQueryService;
    private InspirationAdminBatchGovernanceService service;

    @BeforeEach
    void setUp() {
        service = new InspirationAdminBatchGovernanceService(
                channelMapper,
                platformMapper,
                adminMapper,
                previewCacheService,
                hotspotCacheService,
                commandService,
                jobService,
                auditLogService,
                configService, artifactQueryService
        );
    }

    @Test
    void previewFreezesOnlyExecutableTargetsAndReportsBlockedRows() {
        when(configService.currentAdminBatchPolicy()).thenReturn(policy());
        HotspotChannelGovernanceRow executable = channel(11L, "system", "executable_channel", true, true);
        HotspotChannelGovernanceRow template = channel(12L, "system", "route_template", false, true);
        when(channelMapper.listGovernanceChannels(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()
        )).thenReturn(List.of(executable, template));
        when(hotspotCacheService.queryHash(any())).thenReturn("snapshot-hash");
        InspirationAdminBatchImpactRow impact = new InspirationAdminBatchImpactRow();
        impact.setAffectedSubscriptionCount(6L);
        impact.setAffectedWorkspaceCount(2L);
        when(adminMapper.selectBatchImpact(List.of(11L))).thenReturn(impact);
        when(previewCacheService.save(any(), any(Duration.class))).thenReturn("preview-token");

        InspirationAdminBatchPreviewForm form = new InspirationAdminBatchPreviewForm();
        form.setAction(InspirationAdminBatchGovernanceService.ACTION_PAUSE_COLLECT);
        InspirationAdminBatchPreviewVO result = service.preview(form, 9L);

        assertThat(result.getMatchedCount()).isEqualTo(2);
        assertThat(result.getEligibleCount()).isEqualTo(1);
        assertThat(result.getBlockedCount()).isEqualTo(1);
        assertThat(result.getAffectedSubscriptionCount()).isEqualTo(6L);
        assertThat(result.getBlockingReasonCodes()).containsExactly("entry_not_executable");
        ArgumentCaptor<InspirationAdminChangePreviewSnapshot> snapshot = ArgumentCaptor.forClass(InspirationAdminChangePreviewSnapshot.class);
        verify(previewCacheService).save(snapshot.capture(), eq(Duration.ofSeconds(600)));
        assertThat(snapshot.getValue().getBatchTargetJson()).contains("\"channelId\":11").doesNotContain("\"channelId\":12");
        assertThat(snapshot.getValue().getBatchConfigVersion()).isEqualTo("collection-test-v1");
        assertThat(snapshot.getValue().getBatchPolicyJson()).contains("\"maxTargets\":500");
    }

    @Test
    void recoveryIgnoresListFiltersAndIncludesSubscriptionsAndSelfHealing() {
        var subscription = channel(11L, "system", "executable_channel", false, true);
        subscription.setManualRequired(true);
        subscription.setRecoveryStatus("pending_operator");
        var healing = channel(12L, "workspace", "executable_channel", false, true);
        healing.setWorkspaceId(71L);
        healing.setRecoveryStatus("self_healing");
        var it = channel(13L, "system", "executable_channel", true, true);
        it.setManualRequired(true);
        it.setRecoveryStatus("pending_it");
        when(configService.currentAdminBatchPolicy()).thenReturn(policy());
        when(channelMapper.listGovernanceChannels(any(), eq(List.of()), eq(""), eq("active"), any(), any(), eq(""),
                eq(""), eq("executable_channel"), any(), any(), any(), any(), any(), eq(""), eq("display_abnormal"),
                eq(""), eq(501), eq(0))).thenReturn(List.of(subscription, healing, it));
        var form = new InspirationAdminBatchPreviewForm();
        form.setAction("recover_channels");
        form.getFilter().setCapability("hotlist");
        form.getFilter().setKeyword("test");
        form.setChannelIds(List.of(11L));
        var preview = service.preview(form, 9L);
        assertThat(preview.getEligibleCount()).isEqualTo(2);
        assertThat(preview.getPendingItCount()).isEqualTo(1);
        form.setVerifyIt(true);
        assertThat(service.preview(form, 9L).getEligibleCount()).isEqualTo(3);
        var snapshots = ArgumentCaptor.forClass(InspirationAdminChangePreviewSnapshot.class);
        verify(previewCacheService, times(2)).save(snapshots.capture(), any(Duration.class));
        assertThat(snapshots.getValue().getBatchTargetJson()).contains("recover", "check", "verify_recovery");
    }

    @Test
    void runningChildKeepsTheBatchActiveAndBlocksDuplicateSubmission() {
        var snapshot = InspirationAdminChangePreviewSnapshot.builder().batchAction("recover_channels")
                .batchTargetJson("[{\"channelId\":11}]").reasonRequired(true).build();
        when(previewCacheService.requireBatch("token")).thenReturn(snapshot);
        var progress = new JobBatchRecoveryProgressDTO();
        progress.setJobId(101L);
        progress.setActive(true);
        when(artifactQueryService.recoveryProgress(null)).thenReturn(progress);
        var form = new InspirationAdminBatchJobForm();
        form.setPreviewToken("token");
        form.setIdempotencyKey("key");
        form.setReason("已检查代理");
        var result = service.submit(form, 9L);
        assertThat(result.getAlreadyActive()).isTrue();
        assertThat(result.getJobId()).isEqualTo(101L);
        verify(jobService).lockJobCreation("inspiration-admin-batch", "recover_channels");
        org.mockito.Mockito.verifyNoInteractions(commandService);
    }

    @Test
    void recoveryPreviewIncludesDualChannelsAndExcludesProtectedStates() {
        var row = channel(11L, "system", "executable_channel", true, true);
        row.setManualRequired(true);
        row.setRecoveryStatus("pending_operator");
        String action = InspirationAdminBatchGovernanceService.ACTION_RECOVER_CHANNELS;
        assertThat(service.targetBlockReason(action, null, row)).isEmpty();
        for (String state : List.of("healthy", "repairing", "self_healing", "observing")) {
            row.setRecoveryStatus(state);
            assertThat(service.targetBlockReason(action, null, row)).isEqualTo("not_recoverable");
        }
        row.setRecoveryStatus("pending_operator");
        row.setLifecycleStatus("paused");
        assertThat(service.targetBlockReason(action, null, row)).isEqualTo("lifecycle_not_active");
        row.setLifecycleStatus("active");
        row.setComplianceStatus("blocked");
        assertThat(service.targetBlockReason(action, null, row)).isEqualTo("compliance_blocked");
        row.setComplianceStatus("allowed");
        row.setAuthMode("cookie");
        assertThat(service.targetBlockReason(action, null, row)).isEqualTo("credential_missing");
        row.setSourceScope("workspace");
        assertThat(service.targetBlockReason(action, null, row)).isEqualTo("scope_protected");
    }

    @Test
    void recoveryRechecksVersionAndDispatchesOnlyThroughSingleChannelRepair() {
        var tasks = mock(InspirationAdminChannelTaskService.class);
        var mutation = new InspirationAdminBatchGovernanceMutationService(channelMapper, null, platformMapper,
                hotspotCacheService, auditLogService, jobService, tasks);
        var target = new InspirationAdminBatchTarget(11L, "demo", 3L, "recover");
        var current = new TbInspirationChannel();
        current.setId(11L);
        current.setChannelKey("demo");
        current.setVersion(3L);
        current.setSourceScope("system");
        current.setEntryType("executable_channel");
        current.setLifecycleStatus("active");
        current.setConfigStatus("ready");
        current.setComplianceStatus("allowed");
        current.setRecoveryStatus("pending_operator");
        current.setManualRequired(true);
        when(channelMapper.selectById(11L)).thenReturn(current);
        when(tasks.submit(any(), eq(9L))).thenReturn(InspirationAdminChannelCollectJobVO.builder()
                .accepted(true).jobId(501L).alreadyActive(false).build());
        assertThat(mutation.submitRecovery(target, 9L, 401L, "lease", "异常恢复", 30)).isEqualTo(501L);
        verify(jobService).lockRunningAdminJob(401L, "lease", BasicConstant.SYSTEM_WORKSPACE_ID, 9L);
        verify(channelMapper).lockChannelForUpdate(11L);
        current.setRecoveryStatus("pending_it");
        assertThatThrownBy(() -> mutation.submitRecovery(target, 9L, 401L, "lease", "异常恢复", 30))
                .isInstanceOf(BusinessException.class);
        current.setRecoveryStatus("pending_operator");
        current.setVersion(4L);
        assertThatThrownBy(() -> mutation.submitRecovery(target, 9L, 401L, "lease", "异常恢复", 30))
                .isInstanceOf(BusinessException.class);
        var request = ArgumentCaptor.forClass(InspirationAdminChannelCollectJobForm.class);
        verify(tasks, times(1)).submit(request.capture(), eq(9L));
        assertThat(request.getValue().getAction()).isEqualTo("recover");
        assertThat(request.getValue().getIdempotencyKey()).isEqualTo("batch-recover-401-11");
    }

    @Test
    void submitCreatesOneSystemWorkspaceCommandAndJobFromPreviewSnapshot() {
        InspirationAdminChangePreviewSnapshot snapshot = InspirationAdminChangePreviewSnapshot.builder()
                .batchAction(InspirationAdminBatchGovernanceService.ACTION_PAUSE_COLLECT)
                .batchTargetJson("[{\"channelId\":11,\"channelKey\":\"demo\",\"version\":3}]")
                .changesJson("{\"action\":\"pause_collect\"}")
                .snapshotHash("snapshot-hash")
                .affectedChannelCount(1)
                .matchedCount(1)
                .blockedCount(0)
                .riskLevel("high")
                .reasonRequired(true)
                .build();
        when(previewCacheService.requireBatch("preview-token")).thenReturn(snapshot);
        when(jobService.hasActiveJob(BasicConstant.SYSTEM_WORKSPACE_ID, "inspiration-admin-batch:idem-1")).thenReturn(false);

        InspirationAdminBatchJobForm form = new InspirationAdminBatchJobForm();
        form.setPreviewToken("preview-token");
        form.setIdempotencyKey("idem-1");
        form.setReason("计划维护");
        service.submit(form, 9L);

        ArgumentCaptor<WorkspaceRequestContext> commandContext = ArgumentCaptor.forClass(WorkspaceRequestContext.class);
        ArgumentCaptor<CommandCreateForm> command = ArgumentCaptor.forClass(CommandCreateForm.class);
        verify(commandService).createCommandRef(commandContext.capture(), command.capture());
        assertThat(commandContext.getValue().getWorkspaceId()).isEqualTo(BasicConstant.SYSTEM_WORKSPACE_ID);
        assertThat(commandContext.getValue().getOperatorUserId()).isEqualTo(9L);
        assertThat(command.getValue().getIdempotencyKey()).isEqualTo("inspiration-admin-batch:command:idem-1");
        assertThat(command.getValue().getRequestJson()).contains("\"channelId\":11", "\"operator_user_id\":9");

        ArgumentCaptor<JobCreateForm> job = ArgumentCaptor.forClass(JobCreateForm.class);
        verify(jobService).createJobRef(any(WorkspaceRequestContext.class), job.capture());
        assertThat(job.getValue().getWorkspaceId()).isEqualTo(BasicConstant.SYSTEM_WORKSPACE_ID);
        assertThat(job.getValue().getJobKey()).isEqualTo("inspiration-admin-batch:idem-1");
        assertThat(job.getValue().getInputJson()).contains("\"channelId\":11");
    }

    private HotspotChannelGovernanceRow channel(
            Long id,
            String sourceScope,
            String entryType,
            boolean hotlistEnabled,
            boolean subscriptionEnabled
    ) {
        HotspotChannelGovernanceRow row = new HotspotChannelGovernanceRow();
        row.setChannelId(id);
        row.setChannelKey("channel-" + id);
        row.setSourceScope(sourceScope);
        row.setEntryType(entryType);
        row.setHotlistEnabled(hotlistEnabled);
        row.setSubscriptionEnabled(subscriptionEnabled);
        row.setLifecycleStatus("active");
        row.setConfigStatus("ready");
        row.setComplianceStatus("allowed");
        row.setManualRequired(false);
        row.setVersion(1L);
        return row;
    }

    private InspirationAdminBatchPolicyDTO policy() {
        return new InspirationAdminBatchPolicyDTO(
                "collection-test-v1",
                500,
                600,
                50,
                1,
                30,
                3600,
                2
        );
    }
}
