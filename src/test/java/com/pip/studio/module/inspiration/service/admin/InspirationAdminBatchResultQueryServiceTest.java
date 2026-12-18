package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.execution.model.dto.JobArtifactBatchResultPageDTO;
import com.pip.studio.module.execution.model.dto.JobArtifactBatchResultRowDTO;
import com.pip.studio.module.execution.service.JobArtifactQueryService;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminBatchResultListForm;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationAdminBatchResultQueryServiceTest {

    @Mock
    private JobArtifactQueryService artifactQueryService;

    @Mock
    private JobService jobService;
    private InspirationAdminBatchResultQueryService service;

    @BeforeEach
    void setUp() {
        service = new InspirationAdminBatchResultQueryService(artifactQueryService, jobService);
    }

    @Test
    void returnsDatabasePagedArtifactRowsWithTaskState() {
        when(artifactQueryService.queryBatchResult(any())).thenReturn(
                JobArtifactBatchResultPageDTO.builder()
                        .jobId(301L)
                        .commandId(201L)
                        .commandStatus("completed")
                        .jobStatus("completed")
                        .jobMessage("批量治理完成")
                        .traceId("trace-301")
                        .jobOutputJson("{}")
                        .summaryPayloadJson("{\"action\":\"pause_collect\",\"total\":2,\"succeeded\":1,\"failed\":1,\"skipped\":0,\"conflicted\":0,\"cancelled\":0}")
                        .itemArtifactCount(2L)
                        .filteredTotal(2L)
                        .rows(List.of(
                                row("succeeded", "{\"channelId\":11,\"channelKey\":\"demo.one\",\"status\":\"succeeded\",\"reasonCode\":\"SUCCESS\",\"message\":\"已完成\"}"),
                                row("failed", "{\"channelId\":12,\"channelKey\":\"demo.two\",\"status\":\"failed\",\"reasonCode\":\"INSP_JOB_NOT_ACCEPTED\",\"message\":\"对象执行失败\"}")
                        ))
                        .build()
        );

        var result = service.list(form(301L));

        assertThat(result.getJobStatus()).isEqualTo("completed");
        assertThat(result.getCommandStatus()).isEqualTo("completed");
        assertThat(result.getArtifactStatus()).isEqualTo("ready");
        assertThat(result.getPaginationMode()).isEqualTo("artifact_rows");
        assertThat(result.getTotalCount()).isEqualTo(2L);
        assertThat(result.getRecords()).extracting("channelKey").containsExactly("demo.one", "demo.two");
    }

    @Test
    void recoveryShowsChildFailureSeparatelyAndDoesNotLeakAnotherChannelsJob() {
        var job = new JobRefDTO(501L, BasicConstant.SYSTEM_WORKSPACE_ID, 201L, null, "recover", "trace",
                9L, null, null, "hotspot", "failed", "{\"channel_id\":11,\"action\":\"recoverHotspotChannel\"}",
                "{}", "来源请求失败", 1, 1, 30, false, "", "", "worker");
        when(jobService.findJobRefs(List.of(501L))).thenReturn(List.of(job));
        when(artifactQueryService.queryBatchResult(any())).thenReturn(JobArtifactBatchResultPageDTO.builder()
                .jobId(301L).jobStatus("completed").jobOutputJson("{}")
                .summaryPayloadJson("{\"action\":\"recover_channels\",\"succeeded\":2}")
                .itemArtifactCount(2L).filteredTotal(2L).rows(List.of(
                        row("succeeded", "{\"channelId\":11,\"recoveryJobId\":501,\"status\":\"succeeded\"}"),
                        row("succeeded", "{\"channelId\":12,\"recoveryJobId\":501,\"status\":\"succeeded\"}")
                )).build());
        var records = service.list(form(301L)).getRecords();
        assertThat(records.getFirst().getStatus()).isEqualTo("succeeded");
        assertThat(records.getFirst().getRecoveryStatus()).isEqualTo("failed");
        assertThat(records.getFirst().getMessage()).isEqualTo("来源请求失败");
        assertThat(records.getLast().getRecoveryStatus()).isNull();
        assertThat(records.getLast().getMessage()).isNotEqualTo("来源请求失败");
    }

    @Test
    void reportsPendingBeforeResultArtifactExists() {
        when(artifactQueryService.queryBatchResult(any())).thenReturn(
                JobArtifactBatchResultPageDTO.builder()
                        .jobId(302L)
                        .jobStatus("running")
                        .commandStatus("unknown")
                        .jobOutputJson("{}")
                        .summaryPayloadJson("")
                        .itemArtifactCount(0L)
                        .filteredTotal(0L)
                        .rows(List.of())
                        .build()
        );

        var result = service.list(form(302L));

        assertThat(result.getArtifactStatus()).isEqualTo("pending");
        assertThat(result.getPaginationMode()).isEqualTo("pending");
        assertThat(result.getRecords()).isEmpty();
    }

    @Test
    void keepsArtifactPaginationModeWhenOffsetExceedsAvailableRows() {
        when(artifactQueryService.queryBatchResult(any())).thenReturn(
                JobArtifactBatchResultPageDTO.builder()
                        .jobId(304L)
                        .commandStatus("completed")
                        .jobStatus("completed")
                        .jobOutputJson("{}")
                        .summaryPayloadJson("{\"action\":\"pause_collect\",\"total\":2,\"succeeded\":2}")
                        .itemArtifactCount(2L)
                        .filteredTotal(2L)
                        .rows(List.of())
                        .build()
        );
        InspirationAdminBatchResultListForm form = form(304L);
        form.setOffset(30);

        var result = service.list(form);

        assertThat(result.getPaginationMode()).isEqualTo("artifact_rows");
        assertThat(result.getTotalCount()).isEqualTo(2L);
        assertThat(result.getRecords()).isEmpty();
    }

    @Test
    void hidesJobsOutsideSystemWorkspace() {
        when(artifactQueryService.queryBatchResult(any()))
                .thenThrow(new com.pip.studio.common.exception.BusinessException(Code.INSP_RESOURCE_NOT_FOUND));

        assertThatThrownBy(() -> service.list(form(303L)))
                .hasMessage(Code.INSP_RESOURCE_NOT_FOUND.getMessage());
    }

    private InspirationAdminBatchResultListForm form(Long jobId) {
        InspirationAdminBatchResultListForm form = new InspirationAdminBatchResultListForm();
        form.setJobId(jobId);
        return form;
    }

    private JobArtifactBatchResultRowDTO row(String status, String payload) {
        return JobArtifactBatchResultRowDTO.builder()
                .status(status)
                .payloadJson(payload)
                .build();
    }
}
