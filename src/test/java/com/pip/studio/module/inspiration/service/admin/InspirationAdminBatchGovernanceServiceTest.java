package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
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
import com.pip.studio.module.inspiration.service.cache.HotspotCacheService;
import com.pip.studio.module.inspiration.service.config.InspirationNewsConfigService;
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
                configService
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
