package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchPolicyDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminBatchTarget;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminBatchGovernanceMutationService;
import com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationAdminBatchGovernanceJobServiceTest {

    @Mock
    private JobCenterService jobCenterService;
    @Mock
    private JobService jobService;
    @Mock
    private InspirationAdminBatchGovernanceMutationService mutationService;
    @Mock
    private InspirationNewsConfigService configService;

    private InspirationAdminBatchGovernanceJobService service;

    @BeforeEach
    void setUp() {
        when(configService.currentAdminBatchPolicy()).thenReturn(policy());
        service = new InspirationAdminBatchGovernanceJobService(
                jobCenterService,
                jobService,
                mutationService,
                configService,
                Runnable::run
        );
    }

    @Test
    void persistsObjectRowsAndSummaryWithConflictCount() {
        TbJob job = job(401L, false);
        when(jobService.isCancellationRequested(job)).thenReturn(false);
        doAnswer(invocation -> {
            InspirationAdminBatchTarget target = invocation.getArgument(0);
            if (target.getChannelId() == 12L) {
                throw new BusinessException(Code.INSP_VERSION_CONFLICT);
            }
            return null;
        }).when(mutationService).apply(
                any(), anyString(), anyMap(), anyLong(), anyLong(), anyLong(), anyString(), anyInt()
        );

        service.executeClaimedJob(job);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ObjectNode>> resultRows = ArgumentCaptor.forClass(List.class);
        verify(jobService).addJobArtifactRows(
                eq(job),
                eq("inspiration_admin_batch_result_item"),
                eq("灵感渠道批量治理对象结果"),
                resultRows.capture()
        );
        assertThat(resultRows.getValue()).hasSize(2);
        assertThat(resultRows.getValue().get(0).path("status").asText()).isEqualTo("succeeded");
        assertThat(resultRows.getValue().get(1).path("status").asText()).isEqualTo("conflict");

        ArgumentCaptor<JsonNode> summary = ArgumentCaptor.forClass(JsonNode.class);
        verify(jobService).addJobArtifact(
                eq(job),
                eq("inspiration_admin_batch_result"),
                eq("灵感渠道批量治理结果"),
                summary.capture(),
                any(),
                eq("partial")
        );
        assertThat(summary.getValue().path("succeeded").asInt()).isEqualTo(1);
        assertThat(summary.getValue().path("conflicted").asInt()).isEqualTo(1);
        assertThat(summary.getValue().has("results")).isFalse();
        verify(jobService).finishJobRef(eq(401L), eq("completed"), any(), eq("批量治理完成，部分对象未执行"));
    }

    @Test
    void recoveryRecordsChildTaskAndContinuesAfterOneChannelConflicts() {
        TbJob job = job(410L, false);
        job.setExecutionToken("lease");
        job.setInputJson(job.getInputJson().replace("pause_collect", "recover_channels"));
        when(mutationService.submitRecovery(any(), eq(9L), eq(410L), eq("lease"), anyString(), eq(30)))
                .thenThrow(new BusinessException(Code.INSP_VERSION_CONFLICT)).thenReturn(501L);
        service.executeClaimedJob(job);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ObjectNode>> results = ArgumentCaptor.forClass(List.class);
        verify(jobService).addJobArtifactRows(eq(job), anyString(), anyString(), results.capture());
        assertThat(results.getValue().getFirst().path("status").asText()).isEqualTo("conflict");
        assertThat(results.getValue().getLast().path("recoveryJobId").asLong()).isEqualTo(501L);
        assertThat(results.getValue().getLast().path("message").asText()).contains("已提交恢复任务");
        verify(mutationService, never()).apply(any(), anyString(), anyMap(), anyLong(), anyLong(), anyLong(), anyString(), anyInt());
    }

    @Test
    void cancellationKeepsEveryUnprocessedObjectVisible() {
        TbJob job = job(402L, true);
        when(jobService.isCancellationRequested(job)).thenReturn(true);

        service.executeClaimedJob(job);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ObjectNode>> resultRows = ArgumentCaptor.forClass(List.class);
        verify(jobService).addJobArtifactRows(any(), anyString(), anyString(), resultRows.capture());
        assertThat(resultRows.getValue()).allSatisfy(row -> assertThat(row.path("status").asText()).isEqualTo("cancelled"));
        verify(mutationService, never()).apply(
                any(), anyString(), anyMap(), anyLong(), anyLong(), anyLong(), anyString(), anyInt()
        );
        verify(jobService).finishJobRef(eq(402L), eq("canceled"), any(), eq("批量治理已取消，已处理对象保留结果"));
    }

    private TbJob job(Long id, boolean cancelRequested) {
        TbJob job = new TbJob();
        job.setId(id);
        job.setWorkspaceId(BasicConstant.SYSTEM_WORKSPACE_ID);
        job.setCommandId(301L);
        job.setUserId(9L);
        job.setType(HotspotJobTypeEnum.ADMIN_BATCH_GOVERNANCE.getValue());
        job.setStatus("running");
        job.setCancelRequested(cancelRequested);
        job.setInputJson("""
                {
                  "action":"pause_collect",
                  "operator_user_id":9,
                  "reason":"批量维护",
                  "parameters":{},
                  "targets":[
                    {"channelId":11,"channelKey":"demo.one","version":1},
                    {"channelId":12,"channelKey":"demo.two","version":2}
                  ]
                }
                """);
        return job;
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
