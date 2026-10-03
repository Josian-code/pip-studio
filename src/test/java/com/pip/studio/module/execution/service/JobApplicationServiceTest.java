package com.pip.studio.module.execution.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.entity.TbJobArtifact;
import com.pip.studio.module.execution.mapper.TbJobArtifactMapper;
import com.pip.studio.module.execution.entity.TbJobEvent;
import com.pip.studio.module.execution.mapper.TbJobEventMapper;
import com.pip.studio.module.execution.model.dto.JobDetail;
import com.pip.studio.module.execution.model.dto.JobEventSummary;
import com.pip.studio.module.execution.model.form.JobArtifactAddForm;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.model.vo.JobArtifactVO;
import com.pip.studio.module.execution.model.vo.JobEventVO;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.entity.TbWorkspaceMember;
import com.pip.studio.module.execution.service.JobQueueDispatchService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobApplicationServiceTest {

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        initTableInfo(TbJob.class);
        initTableInfo(TbJobEvent.class);
        initTableInfo(TbJobArtifact.class);
    }

    @Mock
    private TbJobMapper jobMapper;

    @Mock
    private TbJobEventMapper jobEventMapper;

    @Mock
    private TbJobArtifactMapper jobArtifactMapper;

    @Mock
    private WorkspaceService workspaceApplicationService;

    @Mock
    private CommandService commandApplicationService;

    @Mock
    private JobQueueDispatchService jobQueueDispatchService;

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void createJobDefersRedisWakeupUntilTransactionCommit() {
        when(workspaceApplicationService.isActiveMember(100L, 77L)).thenReturn(true);
        when(jobMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);
        when(jobEventMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);
        org.mockito.Mockito.doAnswer(invocation -> {
            TbJob job = invocation.getArgument(0);
            job.setId(501L);
            return 1;
        }).when(jobMapper).insert(any(TbJob.class));

        TransactionSynchronizationManager.initSynchronization();
        try {
            TbJob created = service().createJob(context(), jobCreateForm());

            assertThat(created.getId()).isEqualTo(501L);
            verify(jobQueueDispatchService, never()).enqueue(any(TbJob.class));

            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(synchronization -> synchronization.afterCommit());

            verify(jobQueueDispatchService).enqueue(created);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void activeHotspotChannelKeysUsesOneBatchMapperQueryAndNormalizesInput() {
        when(jobMapper.selectActiveHotspotChannelKeys(any())).thenReturn(List.of("channel-1", "channel-3"));

        Set<String> activeKeys = service().activeHotspotChannelKeys(List.of(
                "channel-1",
                " channel-1 ",
                "",
                "channel-2",
                "channel-3"
        ));

        assertThat(activeKeys).containsExactlyInAnyOrder("channel-1", "channel-3");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.Collection<String>> keysCaptor = ArgumentCaptor.forClass(java.util.Collection.class);
        verify(jobMapper).selectActiveHotspotChannelKeys(keysCaptor.capture());
        assertThat(keysCaptor.getValue()).containsExactly("channel-1", "channel-2", "channel-3");
    }

    @Test
    void activeHotspotChannelKeysSkipsMapperForEmptyInput() {
        assertThat(service().activeHotspotChannelKeys(List.of("", "   "))).isEmpty();

        verify(jobMapper, never()).selectActiveHotspotChannelKeys(any());
    }

    @Test
    void locksHotspotChannelJobCreationWithStableGlobalKey() {
        service().lockHotspotChannelJobCreation(" channel-1 ");

        verify(jobMapper).lockHotspotChannelJob("hotspot-channel-job:channel-1");
    }

    @Test
    void cancelsQueuedHotspotChannelJobsWithExplicitReason() {
        when(jobMapper.cancelQueuedHotspotChannelJobs(any(), any(), any())).thenReturn(2);

        int canceled = service().cancelQueuedHotspotChannelJobs("channel-1", "最后一个订阅已取消");

        assertThat(canceled).isEqualTo(2);
        verify(jobMapper).cancelQueuedHotspotChannelJobs(
                org.mockito.ArgumentMatchers.eq("channel-1"),
                any(),
                org.mockito.ArgumentMatchers.eq("最后一个订阅已取消")
        );
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void getJobDetailReadsWorkspaceScopedJobEventsAndArtifacts() {
        TbJob job = job();
        TbJobEvent event = event();
        TbJobArtifact artifact = artifact();
        when(workspaceApplicationService.isActiveMember(100L, 77L)).thenReturn(true);
        when(jobMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(job);
        when(jobEventMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(event));
        when(jobArtifactMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(artifact));

        JobDetail detail = service().getJobDetail(100L, 501L, 77L);

        assertThat(detail.getJob().getJobId()).isEqualTo(job.getId());
        assertThat(detail.getEvents()).extracting(JobEventVO::getEventId).containsExactly(event.getId());
        assertThat(detail.getArtifacts()).extracting(JobArtifactVO::getArtifactId).containsExactly(artifact.getId());

        ArgumentCaptor<LambdaQueryWrapper> jobQueryCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(jobMapper).selectOne(jobQueryCaptor.capture());
        assertThat(jobQueryCaptor.getValue().getCustomSqlSegment())
                .contains("f_workspace_id")
                .contains("f_id");

        ArgumentCaptor<LambdaQueryWrapper> eventQueryCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(jobEventMapper).selectList(eventQueryCaptor.capture());
        assertThat(eventQueryCaptor.getValue().getCustomSqlSegment())
                .contains("f_workspace_id")
                .contains("f_job_id")
                .contains("f_event_seq");

        ArgumentCaptor<LambdaQueryWrapper> artifactQueryCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(jobArtifactMapper).selectList(artifactQueryCaptor.capture());
        assertThat(artifactQueryCaptor.getValue().getCustomSqlSegment())
                .contains("f_workspace_id")
                .contains("f_job_id")
                .contains("f_create_time");
        assertThat(artifactQueryCaptor.getValue().getParamNameValuePairs().values())
                .contains("inspiration_admin_batch_result_item");
    }

    @Test
    void cancellationCheckReloadsLatestJobAndValidatesExecutionToken() {
        TbJob claimed = new TbJob();
        claimed.setId(501L);
        claimed.setStatus("running");
        claimed.setExecutionToken("lease-1");

        TbJob latest = new TbJob();
        latest.setId(501L);
        latest.setStatus("running");
        latest.setExecutionToken("lease-1");
        latest.setCancelRequested(true);
        when(jobMapper.selectById(501L)).thenReturn(latest);

        assertThat(service().isCancellationRequested(claimed)).isTrue();
        verify(jobMapper).selectById(501L);
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void adminBatchRetryInputContainsOnlyFailedAndConflictTargets() {
        TbJob source = new TbJob();
        source.setId(501L);
        source.setWorkspaceId(100L);
        source.setType(HotspotJobTypeEnum.ADMIN_BATCH_GOVERNANCE.getValue());
        source.setInputJson("""
                {"action":"pause_collect","targets":[
                  {"channelId":11,"channelKey":"a","version":1},
                  {"channelId":12,"channelKey":"b","version":2},
                  {"channelId":13,"channelKey":"c","version":3}
                ],"parameters":{}}
                """);
        TbJobArtifact failed = artifact();
        failed.setArtifactType("inspiration_admin_batch_result_item");
        failed.setStatus("failed");
        failed.setPayloadJson("{\"channelId\":11,\"channelKey\":\"a\",\"status\":\"failed\"}");
        TbJobArtifact conflict = artifact();
        conflict.setId(702L);
        conflict.setArtifactType("inspiration_admin_batch_result_item");
        conflict.setStatus("conflict");
        conflict.setPayloadJson("{\"channelId\":13,\"channelKey\":\"c\",\"status\":\"conflict\"}");
        when(jobArtifactMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(failed, conflict));

        var retryInput = service().buildAdminBatchRetryInput(source);

        assertThat(retryInput.path("retry_of_job_id").asLong()).isEqualTo(501L);
        assertThat(retryInput.path("retry_target_count").asInt()).isEqualTo(2);
        assertThat(retryInput.path("targets").findValuesAsText("channelKey")).containsExactly("a", "c");
        ArgumentCaptor<LambdaQueryWrapper> queryCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(jobArtifactMapper).selectList(queryCaptor.capture());
        assertThat(queryCaptor.getValue().getCustomSqlSegment())
                .contains("f_workspace_id")
                .contains("f_job_id")
                .contains("f_artifact_type")
                .contains("f_status");
    }

    @Test
    void getJobDetailRejectsNonWorkspaceMemberBeforeReadingJobFacts() {
        when(workspaceApplicationService.isActiveMember(100L, 88L)).thenReturn(false);

        assertThatThrownBy(() -> service().getJobDetail(100L, 501L, 88L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.ACCESS_DENIED.getCode());

        verify(jobMapper, never()).selectOne(any());
        verify(jobEventMapper, never()).selectList(any());
        verify(jobArtifactMapper, never()).selectList(any());
    }

    @Test
    void addArtifactDefaultsToInlineJsonAndClearsStorageKey() {
        when(workspaceApplicationService.isActiveMember(100L, 77L)).thenReturn(true);
        when(jobMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(jobWithoutCommand());

        TbJobArtifact artifact = service().addArtifact(context(), artifactForm());

        assertThat(artifact.getStorageKind()).isEqualTo("inline");
        assertThat(artifact.getStorageKey()).isBlank();
        assertThat(artifact.getContentType()).isEqualTo("application/json");
        assertThat(artifact.getPayloadJson()).isEqualTo("{\"ok\":true}");
        assertThat(artifact.getSummaryJson()).isEqualTo("{}");
        verify(jobArtifactMapper).insert(any(TbJobArtifact.class));
    }

    @Test
    void addArtifactRejectsLocalStorageKindAndUnsafeStorageKey() {
        when(workspaceApplicationService.isActiveMember(100L, 77L)).thenReturn(true);
        when(jobMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(jobWithoutCommand());

        JobArtifactAddForm localKind = artifactForm();
        localKind.setStorageKind("local");
        localKind.setStorageKey("data/export/result.json");
        assertThatThrownBy(() -> service().addArtifact(context(), localKind))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.JOB_ARTIFACT_INVALID.getCode());

        JobArtifactAddForm localPath = artifactForm();
        localPath.setStorageKind("object_storage");
        localPath.setStorageKey("../data/export/result.json");
        assertThatThrownBy(() -> service().addArtifact(context(), localPath))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.JOB_ARTIFACT_INVALID.getCode());

        verify(jobArtifactMapper, never()).insert(any(TbJobArtifact.class));
    }

    @Test
    void addArtifactAcceptsControlledExternalStorageKey() {
        when(workspaceApplicationService.isActiveMember(100L, 77L)).thenReturn(true);
        when(jobMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(jobWithoutCommand());

        JobArtifactAddForm form = artifactForm();
        form.setStorageKind("object_storage");
        form.setStorageKey("pipfile/100/execution/2026/07/10/result.json");
        form.setContentType("application/json");
        form.setChecksum("sha256:abc123");

        TbJobArtifact artifact = service().addArtifact(context(), form);

        assertThat(artifact.getStorageKind()).isEqualTo("object_storage");
        assertThat(artifact.getStorageKey()).isEqualTo("pipfile/100/execution/2026/07/10/result.json");
        assertThat(artifact.getChecksum()).isEqualTo("sha256:abc123");
        verify(jobArtifactMapper).insert(any(TbJobArtifact.class));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void summarizeJobEventsReturnsLatestEventAndCountByWorkspace() {
        TbJobEvent started = event();
        started.setId(601L);
        started.setEventSeq(1L);
        started.setType("job.started");
        started.setMessage("开始执行");

        TbJobEvent completed = event();
        completed.setId(602L);
        completed.setEventSeq(2L);
        completed.setType("job.completed");
        completed.setMessage("执行完成");

        when(workspaceApplicationService.isActiveMember(100L, 77L)).thenReturn(true);
        when(jobEventMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(started, completed));

        List<JobEventSummary> summaries = service().summarizeJobEvents(100L, List.of(501L), 77L);

        JobEventSummary summary = summaries.getFirst();
        assertThat(summary).isNotNull();
        assertThat(summary.getEventCount()).isEqualTo(2);
        assertThat(summary.getLastEventSeq()).isEqualTo(2L);
        assertThat(summary.getLatestEvent().getEventId()).isEqualTo(completed.getId());

        ArgumentCaptor<LambdaQueryWrapper> eventQueryCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(jobEventMapper).selectList(eventQueryCaptor.capture());
        assertThat(eventQueryCaptor.getValue().getCustomSqlSegment())
                .contains("f_workspace_id")
                .contains("f_job_id")
                .contains("f_event_seq");
    }

    private JobService service() {
        return new JobService(
                jobMapper,
                jobEventMapper,
                jobArtifactMapper,
                workspaceApplicationService,
                commandApplicationService,
                jobQueueDispatchService,
                org.mockito.Mockito.mock(com.pip.studio.module.publish.service.PublishRecoveryService.class),
                org.mockito.Mockito.mock(com.pip.studio.module.publish.service.PublishPlanStatusService.class),
                org.mockito.Mockito.mock(JobHandoffArtifactQueryService.class)
        );
    }

    private static void initTableInfo(Class<?> entityType) {
        if (TableInfoHelper.getTableInfo(entityType) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), entityType);
        }
    }

    private TbWorkspaceMember member() {
        TbWorkspaceMember member = new TbWorkspaceMember();
        member.setWorkspaceId(100L);
        member.setUserId(77L);
        member.setRole("owner");
        member.setStatus("active");
        return member;
    }

    private com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext context() {
        return com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext.builder()
                .workspaceId(100L)
                .operatorUserId(77L)
                .requestSource("test")
                .traceId("trace-test")
                .build();
    }

    private JobCreateForm jobCreateForm() {
        JobCreateForm form = new JobCreateForm();
        form.setJobType("hotspot_global_refresh");
        form.setJobKey("hotspot-channel-refresh:test");
        form.setInputJson("{\"action\":\"refreshHotspotChannel\",\"channel_key\":\"baidu-hot\"}");
        form.setMessage("热点刷新任务已提交");
        form.setTimeoutSeconds(900);
        form.setMaxAttempts(1);
        return form;
    }

    private JobArtifactAddForm artifactForm() {
        JobArtifactAddForm form = new JobArtifactAddForm();
        form.setWorkspaceId(100L);
        form.setJobId(501L);
        form.setArtifactType("execution.export");
        form.setArtifactName("导出产物");
        form.setPayloadJson("{\"ok\":true}");
        return form;
    }

    private TbJob job() {
        TbJob job = new TbJob();
        job.setId(501L);
        job.setWorkspaceId(100L);
        job.setCommandId(900L);
        job.setType("article_generate");
        job.setStatus("completed");
        return job;
    }

    private TbJob jobWithoutCommand() {
        TbJob job = job();
        job.setCommandId(null);
        return job;
    }

    private TbJobEvent event() {
        TbJobEvent event = new TbJobEvent();
        event.setId(601L);
        event.setWorkspaceId(100L);
        event.setCommandId(900L);
        event.setJobId(501L);
        event.setEventSeq(1L);
        event.setType("job.completed");
        event.setStage("生成完成");
        event.setStatus("completed");
        return event;
    }

    private TbJobArtifact artifact() {
        TbJobArtifact artifact = new TbJobArtifact();
        artifact.setId(701L);
        artifact.setWorkspaceId(100L);
        artifact.setCommandId(900L);
        artifact.setJobId(501L);
        artifact.setArtifactType("content.articleDraft");
        artifact.setArtifactName("文章正文");
        artifact.setStatus("active");
        return artifact;
    }
}
