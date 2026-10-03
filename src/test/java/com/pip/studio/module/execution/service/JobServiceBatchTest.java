package com.pip.studio.module.execution.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.entity.TbJobEvent;
import com.pip.studio.module.execution.mapper.TbJobArtifactMapper;
import com.pip.studio.module.execution.mapper.TbJobEventMapper;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Job 批量创建和幂等冲突测试。
 */
class JobServiceBatchTest {

    @Test
    void batchCreateWritesOnlyNewJobsAndEventsThenDispatchesNewRows() {
        if (TableInfoHelper.getTableInfo(TbJob.class) == null) {
            TableInfoHelper.initTableInfo(
                    new MapperBuilderAssistant(new Configuration(), ""),
                    TbJob.class
            );
        }
        TbJobMapper jobMapper = mock(TbJobMapper.class);
        TbJobEventMapper jobEventMapper = mock(TbJobEventMapper.class);
        TbJobArtifactMapper jobArtifactMapper = mock(TbJobArtifactMapper.class);
        WorkspaceService workspaceService = mock(WorkspaceService.class);
        CommandService commandService = mock(CommandService.class);
        JobQueueDispatchService queueDispatchService = mock(JobQueueDispatchService.class);
        List<TbJob> persisted = new ArrayList<>();
        TbJob existing = queuedJob(100L, "existing-key");
        persisted.add(existing);

        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(commandService.requireCommandRef(10L, 30L)).thenReturn(commandRef());
        when(jobMapper.selectList(any())).thenAnswer(invocation -> List.copyOf(persisted));
        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Collection<TbJob> rows = invocation.getArgument(0);
            persisted.addAll(rows);
            return rows.size();
        }).when(jobMapper).insertBatchIgnoreDuplicate(any());
        when(jobEventMapper.insertBatch(any())).thenAnswer(invocation -> {
            Collection<?> rows = invocation.getArgument(0);
            return rows.size();
        });

        JobService service = new JobService(
                jobMapper,
                jobEventMapper,
                jobArtifactMapper,
                workspaceService,
                commandService,
                queueDispatchService,
                org.mockito.Mockito.mock(com.pip.studio.module.publish.service.PublishRecoveryService.class),
                org.mockito.Mockito.mock(com.pip.studio.module.publish.service.PublishPlanStatusService.class),
                org.mockito.Mockito.mock(JobHandoffArtifactQueryService.class)
        );
        List<JobRefDTO> result = service.createJobRefsBatch(
                WorkspaceRequestContext.builder()
                        .workspaceId(10L)
                        .operatorUserId(20L)
                        .traceId("batch-trace")
                        .build(),
                List.of(
                        jobForm("existing-key"),
                        jobForm("new-key")
                )
        );

        assertThat(result).extracting(JobRefDTO::jobKey)
                .containsExactly("existing-key", "new-key");
        ArgumentCaptor<Collection<TbJob>> insertedCaptor = collectionCaptor();
        verify(jobMapper).insertBatchIgnoreDuplicate(insertedCaptor.capture());
        assertThat(insertedCaptor.getValue()).extracting(TbJob::getJobKey)
                .containsExactly("new-key");
        ArgumentCaptor<Collection<TbJobEvent>> eventCaptor = collectionCaptor();
        verify(jobEventMapper).insertBatch(eventCaptor.capture());
        assertThat(eventCaptor.getValue()).hasSize(1);
        assertThat(eventCaptor.getValue().iterator().next().getJobId())
                .isEqualTo(insertedCaptor.getValue().iterator().next().getId());
        ArgumentCaptor<Collection<TbJob>> dispatchCaptor = collectionCaptor();
        verify(queueDispatchService).enqueueAll(dispatchCaptor.capture());
        assertThat(dispatchCaptor.getValue()).extracting(TbJob::getJobKey)
                .containsExactly("new-key");
        verify(commandService, times(1)).requireCommandRef(eq(10L), eq(30L));
    }

    private JobCreateForm jobForm(String jobKey) {
        JobCreateForm form = new JobCreateForm();
        form.setWorkspaceId(10L);
        form.setCommandId(30L);
        form.setJobKey(jobKey);
        form.setJobType("hotspot_global_refresh");
        form.setInputJson("{\"channel_key\":\"" + jobKey + "\"}");
        form.setMessage("热点刷新任务已提交");
        form.setTimeoutSeconds(900);
        form.setMaxAttempts(3);
        return form;
    }

    private CommandRefDTO commandRef() {
        return new CommandRefDTO(
                30L,
                10L,
                20L,
                null,
                "inspiration.collect_hotspots",
                "schedule",
                "command-30",
                "approved",
                false,
                "normal",
                null,
                "{}",
                null,
                "{}",
                0L,
                "{}",
                "",
                "",
                "batch-trace",
                null,
                null,
                "{}"
        );
    }

    private TbJob queuedJob(Long jobId, String jobKey) {
        TbJob job = new TbJob();
        job.setId(jobId);
        job.setWorkspaceId(10L);
        job.setCommandId(30L);
        job.setJobKey(jobKey);
        job.setTraceId("existing-trace");
        job.setUserId(20L);
        job.setType("hotspot_global_refresh");
        job.setStatus("queued");
        job.setInputJson("{\"channel_key\":\"" + jobKey + "\"}");
        job.setOutputJson("{}");
        job.setMessage("热点刷新任务已提交");
        job.setAttempts(0);
        job.setMaxAttempts(3);
        job.setTimeoutSeconds(900);
        job.setCancelRequested(false);
        return job;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private <T> ArgumentCaptor<Collection<T>> collectionCaptor() {
        return (ArgumentCaptor) ArgumentCaptor.forClass(Collection.class);
    }
}
