package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.audit.model.dto.AuditLogQueryDTO;
import com.pip.studio.module.audit.model.dto.AuditLogSummaryDTO;
import com.pip.studio.module.audit.service.AuditLogQueryService;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelRepairListForm;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InspirationAdminChannelRepairQueryServiceTest {
    @Mock AuditLogQueryService audits;
    @Mock JobService jobs;
    @Mock InspirationAdminCatalogQueryService catalog;

    private InspirationAdminChannelRepairQueryService service() {
        return new InspirationAdminChannelRepairQueryService(audits, jobs, catalog);
    }

    private AuditLogSummaryDTO audit(Long channelId, String action, String result, Long jobId) {
        return AuditLogSummaryDTO.builder().auditId(1L).resourceId(channelId)
                .resourceType("inspiration_channel").action(action).result(result).jobId(jobId)
                .summaryJson("{\"summary\":\"来源未就绪\",\"reason\":\"重新检查\"}").build();
    }

    private JobRefDTO job(Long workspaceId, Long channelId, String status) {
        return job(workspaceId, channelId, status,
                "{\"secret\":\"not-exposed\",\"statusCode\":403,\"errorCode\":\"source_forbidden\"}");
    }

    private JobRefDTO job(Long workspaceId, Long channelId, String status, String output) {
        return new JobRefDTO(40L, workspaceId, 20L, null, "", "", 9L, null, null,
                "hotspot_global_refresh", status, "{\"channel_id\":" + channelId + "}",
                output,
                "检查完成", 1, 3, 900, false, "2026-09-06T00:00:00", null, "worker");
    }

    @Test
    void pagesOnlyRepairInitiationsAndLoadsResultsInOneBatch() {
        var form = new InspirationAdminChannelRepairListForm();
        form.setChannelId(10L);
        form.setLimit(20);
        form.setOffset(40);
        when(audits.listSystemAuditLogs(any())).thenReturn(new PageResponseVO<>(
                List.of(audit(10L, "channel.check", "accepted", 40L), audit(10L, "channel.recover", "failed", null)), 62L));
        when(jobs.findJobRefs(List.of(40L))).thenReturn(List.of(job(BasicConstant.SYSTEM_WORKSPACE_ID, 10L, "running")));
        var page = service().list(form);
        assertThat(page.getTotalCount()).isEqualTo(62);
        assertThat(page.getRecords()).extracting("status").containsExactly("running", "failed");
        assertThat(page.getRecords().get(1).getMessage()).isEqualTo("来源未就绪");
        var query = ArgumentCaptor.forClass(AuditLogQueryDTO.class);
        verify(audits).listSystemAuditLogs(query.capture());
        assertThat(query.getValue().getResourceId()).isEqualTo(10L);
        assertThat(query.getValue().getLimit()).isEqualTo(20);
        assertThat(query.getValue().getOffset()).isEqualTo(40);
        assertThat(query.getValue().getActions()).contains("channel.check", "channel.recover").doesNotContain("channel.collect");
        assertThat(query.getValue().getResults()).doesNotContain("succeeded");
        verify(jobs, never()).findJobRef(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"queued", "running", "completed", "failed", "timeout", "canceled", "missing", "wrong-channel", "wrong-workspace"})
    void detailUsesActualExecutionAndNeverInventsSuccess(String scenario) {
        when(audits.getSystemAuditLog(1L)).thenReturn(audit(10L, "channel.recover", "accepted", 40L));
        when(jobs.findJobRef(40L)).thenReturn("missing".equals(scenario) ? null : job(
                "wrong-workspace".equals(scenario) ? 999L : BasicConstant.SYSTEM_WORKSPACE_ID,
                "wrong-channel".equals(scenario) ? 11L : 10L, scenario));
        var record = service().detail(10L, 1L);
        boolean unavailable = List.of("missing", "wrong-channel", "wrong-workspace").contains(scenario);
        assertThat(record.getStatus()).isEqualTo(unavailable ? "unavailable" : scenario);
        assertThat(record.getJobId()).isEqualTo(unavailable ? null : 40L);
        assertThat(record.getStatusCode()).isEqualTo(unavailable ? null : 403);
        assertThat(record.getErrorCode()).isEqualTo(unavailable ? "" : "source_forbidden");
        assertThat(record.getEnabled()).isNull();
        assertThat(record.getValidationItemCount()).isNull();
        assertThat(com.pip.studio.common.util.JsonPayloads.toJsonString(record)).doesNotContain("not-exposed", "inputJson", "outputJson");
    }

    @Test
    void projectsOnlyExplicitEnableAndReadonlyValidationFacts() {
        when(audits.getSystemAuditLog(1L)).thenReturn(audit(10L, "channel.validate_enable", "accepted_existing", 40L));
        when(jobs.findJobRef(40L)).thenReturn(job(BasicConstant.SYSTEM_WORKSPACE_ID, 10L, "completed",
                "{\"taskAction\":\"collect\",\"count\":12}"));
        var reused = service().detail(10L, 1L);
        assertThat(reused.getReused()).isTrue();
        assertThat(reused.getAction()).isEqualTo("check");
        assertThat(reused.getEnabled()).isNull();
        assertThat(reused.getValidationItemCount()).isNull();
        when(jobs.findJobRef(40L)).thenReturn(job(BasicConstant.SYSTEM_WORKSPACE_ID, 10L, "completed",
                "{\"taskAction\":\"validate_enable\",\"enabled\":true}"));
        assertThat(service().detail(10L, 1L).getEnabled()).isTrue();
        when(jobs.findJobRef(40L)).thenReturn(job(BasicConstant.SYSTEM_WORKSPACE_ID, 10L, "failed",
                "{\"taskAction\":\"validate_enable\",\"enabled\":false}"));
        assertThat(service().detail(10L, 1L).getEnabled()).isFalse();
        when(audits.getSystemAuditLog(1L)).thenReturn(audit(10L, "channel.validate", "accepted", 40L));
        when(jobs.findJobRef(40L)).thenReturn(job(BasicConstant.SYSTEM_WORKSPACE_ID, 10L, "completed",
                "{\"taskAction\":\"validate\",\"itemCount\":0,\"factsWritten\":false}"));
        var validation = service().detail(10L, 1L);
        assertThat(validation.getReused()).isFalse();
        assertThat(validation.getValidationItemCount()).isZero();
        assertThat(validation.getEnabled()).isNull();
    }

    @Test
    void reusedReadonlyCheckDoesNotBecomeCollectionAndItVerificationKeepsItsMeaning() {
        when(audits.getSystemAuditLog(1L)).thenReturn(audit(10L, "channel.check", "accepted_existing", 40L));
        when(jobs.findJobRef(40L)).thenReturn(job(BasicConstant.SYSTEM_WORKSPACE_ID, 10L, "completed",
                "{\"taskAction\":\"validate\",\"itemCount\":3}"));
        var validation = service().detail(10L, 1L);
        assertThat(validation.getAction()).isEqualTo("validate");
        assertThat(validation.getValidationItemCount()).isEqualTo(3);
        when(audits.getSystemAuditLog(1L)).thenReturn(audit(10L, "channel.validate", "accepted_existing", 40L));
        when(jobs.findJobRef(40L)).thenReturn(job(BasicConstant.SYSTEM_WORKSPACE_ID, 10L, "completed",
                "{\"taskAction\":\"collect\"}"));
        assertThat(service().detail(10L, 1L).getAction()).isEqualTo("check");
        when(audits.getSystemAuditLog(1L)).thenReturn(audit(10L, "channel.verify_recovery", "accepted", 40L));
        when(jobs.findJobRef(40L)).thenReturn(job(BasicConstant.SYSTEM_WORKSPACE_ID, 10L, "completed",
                "{\"taskAction\":\"recover\"}"));
        assertThat(service().detail(10L, 1L).getAction()).isEqualTo("verify_recovery");
    }

    @ParameterizedTest
    @ValueSource(strings = {"other-channel", "not-repair", "completion"})
    void refusesUnrelatedAuditRecords(String scenario) {
        when(audits.getSystemAuditLog(1L)).thenReturn(audit("other-channel".equals(scenario) ? 11L : 10L,
                "not-repair".equals(scenario) ? "channel.collect" : "channel.recover",
                "completion".equals(scenario) ? "succeeded" : "accepted", 40L));
        assertThatThrownBy(() -> service().detail(10L, 1L)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(jobs);
    }
}
