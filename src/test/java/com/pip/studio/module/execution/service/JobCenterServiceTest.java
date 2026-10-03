package com.pip.studio.module.execution.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.execution.entity.TbJobArtifact;
import com.pip.studio.module.execution.entity.TbJobEvent;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.execution.model.dto.JobDetail;
import com.pip.studio.module.execution.model.dto.JobEventSummary;
import com.pip.studio.module.execution.model.form.JobEventAppendForm;
import com.pip.studio.module.execution.model.vo.JobArtifactVO;
import com.pip.studio.module.execution.model.vo.JobEventVO;
import com.pip.studio.module.execution.model.vo.JobVO;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.admin.service.SystemSettingService;
import com.pip.studio.module.user.service.UserService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobCenterServiceTest {

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        if (TableInfoHelper.getTableInfo(TbJob.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbJob.class);
        }
    }

    @Mock
    private TbJobMapper jobMapper;

    @Mock
    private ContentService contentService;

    @Mock
    private UserService userService;

    @Mock
    private PlatformAccountService platformAccountService;

    @Mock
    private SystemSettingService systemSettingService;

    @Mock
    private JobQueueDispatchService jobQueueDispatchService;

    @Mock
    private WorkspaceContextService workspaceContextResolver;

    @Mock
    private CommandService commandApplicationService;

    @Mock
    private JobService jobApplicationService;

    @Mock
    private WorkspaceService workspaceService;

    @Test
    void cancelTaskCreatesCommandAndRecordsJobEvent() {
        UserRefDTO user = user(77L);
        TbJob task = queuedTask(501L);
        task.setWorkspaceId(100L);
        task.setUserId(user.userId());
        task.setCommandId(222L);
        WorkspaceRequestContext context = workspaceContext();
        TbCommandRequest command = command(900L, "task.cancel", context);
        when(jobMapper.selectById(task.getId())).thenReturn(task);
        when(workspaceContextResolver.resolveCurrent("web")).thenReturn(context);
        when(commandApplicationService.createCommand(eq(context), any(CommandCreateForm.class))).thenReturn(command);
        when(jobMapper.updateById(task)).thenReturn(1);

        JobCenterService.OperationResult result = service().cancelJob(user, task.getId());

        assertThat(result.code()).isEqualTo(Code.SUCCESS);
        assertThat(task.getCancelRequested()).isTrue();
        assertThat(task.getStatus()).isEqualTo("canceled");
        assertThat(task.getMessage()).isEqualTo("任务已取消");

        ArgumentCaptor<CommandCreateForm> commandCaptor = ArgumentCaptor.forClass(CommandCreateForm.class);
        verify(commandApplicationService).createCommand(eq(context), commandCaptor.capture());
        CommandCreateForm request = commandCaptor.getValue();
        assertThat(request.getWorkspaceId()).isEqualTo(100L);
        assertThat(request.getCommandType()).isEqualTo("task.cancel");
        assertThat(request.getIdempotencyKey()).isEqualTo("task.cancel:501");
        assertThat(request.getRequestJson()).contains("\"targetTaskId\":501", "\"sourceCommandId\":222");

        ArgumentCaptor<JobEventAppendForm> eventCaptor = ArgumentCaptor.forClass(JobEventAppendForm.class);
        verify(jobApplicationService).appendEvent(any(WorkspaceRequestContext.class), eventCaptor.capture());
        JobEventAppendForm event = eventCaptor.getValue();
        assertThat(event.getWorkspaceId()).isEqualTo(100L);
        assertThat(event.getCommandId()).isEqualTo(900L);
        assertThat(event.getJobId()).isEqualTo(501L);
        assertThat(event.getType()).isEqualTo("task.cancel.requested");
        assertThat(event.getPayload().toString()).contains("\"beforeStatus\":\"queued\"", "\"afterStatus\":\"canceled\"");
    }

    @Test
    void retryTaskCreatesCommandBindsNewJobAndRecordsJobEvent() {
        UserRefDTO user = user(77L);
        TbJob source = queuedTask(501L);
        source.setWorkspaceId(100L);
        source.setUserId(user.userId());
        source.setAccountId(12L);
        source.setCommandId(222L);
        source.setTraceId("old-trace");
        source.setStatus("failed");
        source.setInputJson("{\"source_type\":\"title\",\"payload\":{\"title\":\"旧任务\"}}");
        WorkspaceRequestContext context = workspaceContext();
        TbCommandRequest command = command(901L, "task.retry", context);
        AtomicReference<TbJob> insertedTask = new AtomicReference<>();
        when(jobMapper.selectById(source.getId())).thenReturn(source);
        when(jobMapper.selectById(777L)).thenAnswer(invocation -> insertedTask.get());
        when(systemSettingService.getValueJson(eq("queue_settings"))).thenReturn("");
        when(workspaceContextResolver.resolveCurrent("web")).thenReturn(context);
        when(commandApplicationService.createCommand(eq(context), any(CommandCreateForm.class))).thenReturn(command);
        doAnswer(invocation -> {
            TbJob created = invocation.getArgument(0);
            created.setId(777L);
            insertedTask.set(created);
            return 1;
        }).when(jobMapper).insert(any(TbJob.class));

        JobCenterService.OperationResult result = service().retryJob(user, source.getId());

        assertThat(result.code()).isEqualTo(Code.SUCCESS);
        TbJob created = insertedTask.get();
        assertThat(created).isNotNull();
        assertThat(created.getWorkspaceId()).isEqualTo(100L);
        assertThat(created.getCommandId()).isEqualTo(901L);
        assertThat(created.getParentJobId()).isEqualTo(501L);
        assertThat(created.getJobKey()).isEqualTo("task.retry:501:901");
        assertThat(created.getTraceId()).isEqualTo("trace-1");
        assertThat(created.getStatus()).isEqualTo("queued");
        verify(jobQueueDispatchService).enqueue(created);

        ArgumentCaptor<CommandCreateForm> commandCaptor = ArgumentCaptor.forClass(CommandCreateForm.class);
        verify(commandApplicationService).createCommand(eq(context), commandCaptor.capture());
        CommandCreateForm request = commandCaptor.getValue();
        assertThat(request.getCommandType()).isEqualTo("task.retry");
        assertThat(request.getRequestJson()).contains("\"targetTaskId\":501", "\"sourceCommandId\":222");

        ArgumentCaptor<JobEventAppendForm> eventCaptor = ArgumentCaptor.forClass(JobEventAppendForm.class);
        verify(jobApplicationService).appendEvent(any(WorkspaceRequestContext.class), eventCaptor.capture());
        JobEventAppendForm event = eventCaptor.getValue();
        assertThat(event.getCommandId()).isEqualTo(901L);
        assertThat(event.getJobId()).isEqualTo(777L);
        assertThat(event.getType()).isEqualTo("task.retry.created");
        assertThat(event.getPayload().toString()).contains("\"beforeStatus\":\"failed\"", "\"afterStatus\":\"queued\"");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"recoverHotspotChannel", "validateAndEnableHotspotChannel"})
    void genericTaskRetryCannotBypassChannelRepairEscalation(String action) {
        UserRefDTO user = user(77L);
        TbJob source = queuedTask(501L);
        source.setWorkspaceId(100L);
        source.setUserId(user.userId());
        source.setType("hotspot_global_refresh");
        source.setStatus("failed");
        source.setInputJson("{\"action\":\"" + action + "\",\"channel_id\":71}");
        when(jobMapper.selectById(501L)).thenReturn(source);
        var result = service().retryJob(user, 501L);
        assertThat(result.code()).isEqualTo(Code.TASK_RETRY_FAILED);
        verify(jobMapper, never()).insert(any(TbJob.class));
    }

    @Test
    void adminCanCancelUserChannelTaskWithoutImpersonatingItsCreator() {
        var admin = new UserRefDTO(9L, "admin", "admin");
        TbJob task = queuedTask(501L);
        task.setWorkspaceId(999L);
        task.setUserId(77L);
        task.setType("hotspot_global_refresh");
        task.setInputJson("{\"action\":\"refreshHotspotChannel\",\"channel_id\":71}");
        when(jobMapper.selectById(501L)).thenReturn(task);
        when(commandApplicationService.createCommand(any(), any())).thenAnswer(invocation ->
                command(901L, "task.cancel", invocation.getArgument(0)));
        assertThat(service().cancelJob(admin, 501L).code()).isEqualTo(Code.SUCCESS);
        var context = ArgumentCaptor.forClass(WorkspaceRequestContext.class);
        verify(commandApplicationService).createCommand(context.capture(), any());
        assertThat(context.getValue().getWorkspaceId()).isEqualTo(com.pip.studio.common.constant.BasicConstant.SYSTEM_WORKSPACE_ID);
        assertThat(context.getValue().getOperatorUserId()).isEqualTo(9L);
        assertThat(task.getUserId()).isEqualTo(77L);
        assertThat(task.getWorkspaceId()).isEqualTo(999L);
        verify(workspaceContextResolver, never()).resolveCurrent(anyString());
    }

    @Test
    void channelAdminAuthorityDoesNotGrantAccessToOtherUsersArticleJobs() {
        TbJob task = queuedTask(501L);
        task.setUserId(77L);
        task.setType("article_generate");
        when(jobMapper.selectById(501L)).thenReturn(task);
        assertThat(service().cancelJob(new UserRefDTO(9L, "admin", "admin"), 501L).code()).isEqualTo(Code.TASK_NOT_FOUND);
        task.setType("hotspot_global_refresh");
        assertThat(service().cancelJob(user(9L), 501L).code()).isEqualTo(Code.TASK_NOT_FOUND);
        verify(jobMapper, never()).updateById(any(TbJob.class));
    }

    @Test
    void adminRetryOfWorkspaceChannelUsesSystemCommandAndExplicitAdminCollection() {
        var admin = new UserRefDTO(9L, "admin", "admin");
        TbJob source = queuedTask(501L);
        source.setWorkspaceId(999L);
        source.setUserId(77L);
        source.setType("hotspot_global_refresh");
        source.setStatus("failed");
        source.setInputJson("{\"action\":\"refreshHotspotChannel\",\"channel_key\":\"user-feed\",\"channel_id\":71}");
        when(jobMapper.selectById(501L)).thenReturn(source);
        when(commandApplicationService.createCommand(any(), any())).thenAnswer(invocation ->
                command(901L, "task.retry", invocation.getArgument(0)));
        doAnswer(invocation -> {
            ((TbJob) invocation.getArgument(0)).setId(777L);
            return 1;
        }).when(jobMapper).insert(any(TbJob.class));
        assertThat(service().retryJob(admin, 501L).code()).isEqualTo(Code.SUCCESS);
        var created = ArgumentCaptor.forClass(TbJob.class);
        verify(jobMapper).insert(created.capture());
        assertThat(created.getValue().getUserId()).isEqualTo(9L);
        assertThat(created.getValue().getWorkspaceId()).isEqualTo(com.pip.studio.common.constant.BasicConstant.SYSTEM_WORKSPACE_ID);
        assertThat(created.getValue().getInputJson()).contains("\"action\":\"adminCollectHotspotChannel\"", "\"channel_id\":71");
        assertThat(source.getUserId()).isEqualTo(77L);
        assertThat(source.getWorkspaceId()).isEqualTo(999L);
    }

    @Test
    void taskDetailIncludesJobEventsAndArtifacts() {
        UserRefDTO user = user(77L);
        TbJob task = queuedTask(501L);
        task.setWorkspaceId(100L);
        task.setUserId(user.userId());
        task.setCommandId(222L);
        task.setStatus("running");
        task.setMessage("正在执行");
        task.setOutputJson("{\"stage\":\"running\"}");

        TbJobEvent event = new TbJobEvent();
        event.setId(7001L);
        event.setWorkspaceId(100L);
        event.setCommandId(222L);
        event.setJobId(task.getId());
        event.setEventSeq(1L);
        event.setType("job.started");
        event.setStage("任务开始");
        event.setCreateTime(LocalDateTime.of(2026, 6, 9, 10, 30));
        event.setMessage("任务开始执行");
        event.setPayloadJson("{\"stage\":\"running\"}");
        event.setVisibility("user");
        event.setTraceId("trace-1");
        event.setStatus("running");

        TbJobArtifact artifact = new TbJobArtifact();
        artifact.setId(8001L);
        artifact.setWorkspaceId(100L);
        artifact.setCommandId(222L);
        artifact.setJobId(task.getId());
        artifact.setArtifactType("media.articleInlineImages");
        artifact.setArtifactName("正文配图");
        artifact.setStorageKind("database");
        artifact.setPayloadJson("{\"articleId\":401}");
        artifact.setSummaryJson("{\"count\":2}");
        artifact.setStatus("completed");

        when(jobMapper.selectById(task.getId())).thenReturn(task);
        when(jobApplicationService.getJobDetail(100L, task.getId(), user.userId()))
                .thenReturn(JobDetail.builder()
                        .job(jobVO(task))
                        .events(List.of(jobEventVO(event)))
                        .artifacts(List.of(jobArtifactVO(artifact)))
                        .build());

        JobCenterService.OperationResult result = service().jobDetail(user, task.getId());

        assertThat(result.code()).isEqualTo(Code.SUCCESS);
        JsonNode payload = result.payload();
        JsonNode job = payload.get("job");
        assertThat(job.get("jobId").asLong()).isEqualTo(task.getId());
        assertThat(job.get("workspaceId").asLong()).isEqualTo(100L);
        assertThat(job.get("eventCount").asInt()).isEqualTo(1);
        assertThat(job.get("artifactCount").asInt()).isEqualTo(1);

        JsonNode events = job.get("events");
        JsonNode serializedEvent = events.get(0);
        assertThat(serializedEvent.get("eventId").asLong()).isEqualTo(7001L);
        assertThat(serializedEvent.get("commandId").asLong()).isEqualTo(222L);
        assertThat(serializedEvent.get("eventSeq").asLong()).isEqualTo(1L);
        assertThat(serializedEvent.get("type").asText()).isEqualTo("job.started");
        assertThat(serializedEvent.get("stage").asText()).isEqualTo("任务开始");
        assertThat(serializedEvent.get("createdAt").asText()).isEqualTo("2026-06-09 10:30:00");
        assertThat(serializedEvent.get("payload").get("stage").asText()).isEqualTo("running");

        JsonNode artifacts = job.get("artifacts");
        JsonNode serializedArtifact = artifacts.get(0);
        assertThat(serializedArtifact.get("artifactId").asLong()).isEqualTo(8001L);
        assertThat(serializedArtifact.get("artifactType").asText()).isEqualTo("media.articleInlineImages");
        assertThat(serializedArtifact.get("payload").get("articleId").asLong()).isEqualTo(401L);
        assertThat(serializedArtifact.get("summary").get("count").asInt()).isEqualTo(2);

        JsonNode eventPayload = service().jobDetailEventPayload(user, task.getId());
        assertThat(eventPayload.path("job").path("eventCount").asInt()).isEqualTo(1);
        assertThat(eventPayload.path("job").path("artifacts").get(0).path("artifactId").asLong()).isEqualTo(8001L);
    }

    @Test
    void channelHotspotTaskDetailExposesPublicCollectOutcomeWithoutRawPayload() {
        UserRefDTO user = user(77L);
        TbJob task = queuedTask(501L);
        task.setWorkspaceId(100L);
        task.setUserId(user.userId());
        task.setType("hotspot_global_refresh");
        task.setStatus("failed");
        task.setMessage("adapter 采集超时");
        task.setInputJson("{\"channelKey\":\"xiaohongshu-hot\",\"rawConfigJson\":{\"cookie\":\"hidden\"}}");
        task.setOutputJson("""
                {
                  "stage":"failed",
                  "channelKey":"xiaohongshu-hot",
                  "ingestedCount":0,
                  "failedCount":1,
                  "errorCode":"adapter.timeout",
                  "errorMessage":"adapter 采集超时",
                  "rawPayloadDigest":"private-debug"
                }
                """);
        when(jobMapper.selectById(task.getId())).thenReturn(task);

        JobCenterService.OperationResult result = service().jobDetail(user, task.getId());

        assertThat(result.code()).isEqualTo(Code.SUCCESS);
        JsonNode taskPayload = result.payload().path("task");
        assertThat(taskPayload.path("displayType").asText()).isEqualTo("刷新全球热点渠道");
        assertThat(taskPayload.path("output").path("channelKey").asText()).isEqualTo("xiaohongshu-hot");
        assertThat(taskPayload.path("output").has("workerId")).isFalse();
        assertThat(taskPayload.path("output").path("failedCount").asInt()).isEqualTo(1);
        assertThat(taskPayload.path("output").path("errorCode").asText()).isEqualTo("adapter.timeout");
        assertThat(taskPayload.path("output").path("errorMessage").asText()).isEqualTo("adapter 采集超时");
        assertThat(taskPayload.path("input")).isEmpty();
        assertThat(taskPayload.path("output").has("rawPayloadDigest")).isFalse();
    }

    @Test
    void jobDetailEventPayloadFiltersEventsAfterLastSeq() {
        UserRefDTO user = user(77L);
        TbJob task = queuedTask(501L);
        task.setWorkspaceId(100L);
        task.setUserId(user.userId());
        task.setStatus("running");

        TbJobEvent started = new TbJobEvent();
        started.setId(7001L);
        started.setWorkspaceId(100L);
        started.setJobId(task.getId());
        started.setEventSeq(1L);
        started.setType("job.started");
        started.setStage("任务开始");
        started.setCreateTime(LocalDateTime.of(2026, 6, 9, 10, 30));
        started.setMessage("任务开始执行");
        started.setPayloadJson("{\"stage\":\"running\"}");
        started.setVisibility("user");
        started.setStatus("running");

        TbJobEvent progressed = new TbJobEvent();
        progressed.setId(7002L);
        progressed.setWorkspaceId(100L);
        progressed.setJobId(task.getId());
        progressed.setEventSeq(2L);
        progressed.setType("job.progress");
        progressed.setStage("任务进度");
        progressed.setCreateTime(LocalDateTime.of(2026, 6, 9, 10, 31));
        progressed.setMessage("正文已生成");
        progressed.setPayloadJson("{\"stage\":\"draft\"}");
        progressed.setVisibility("user");
        progressed.setStatus("running");

        when(jobMapper.selectById(task.getId())).thenReturn(task);
        when(jobApplicationService.getJobDetail(100L, task.getId(), user.userId()))
                .thenReturn(JobDetail.builder()
                        .job(jobVO(task))
                        .events(List.of(jobEventVO(started), jobEventVO(progressed)))
                        .artifacts(List.of())
                        .build());

        JsonNode payload = service().jobDetailEventPayload(user, task.getId(), 1L);

        JsonNode job = payload.path("job");
        JsonNode events = job.path("events");
        assertThat(events).hasSize(1);
        assertThat(events.get(0).path("eventSeq").asLong()).isEqualTo(2L);
        assertThat(events.get(0).path("type").asText()).isEqualTo("job.progress");
        assertThat(job.path("eventCount").asInt()).isEqualTo(2);
        assertThat(job.path("lastEventSeq").asLong()).isEqualTo(2L);
        assertThat(job.path("latestEvent").path("eventSeq").asLong()).isEqualTo(2L);
        assertThat(job.path("hasNewEvents").asBoolean()).isTrue();

        assertThat(service().jobDetailEventPayload(user, task.getId(), 2L)).isNull();
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void taskListPayloadIncludesJobEventSummary() {
        UserRefDTO user = user(77L);
        TbJob task = queuedTask(501L);
        task.setWorkspaceId(100L);
        task.setUserId(user.userId());
        task.setStatus("running");

        TbJobEvent event = new TbJobEvent();
        event.setId(7001L);
        event.setWorkspaceId(100L);
        event.setJobId(task.getId());
        event.setEventSeq(2L);
        event.setType("job.progress");
        event.setStage("任务进度");
        event.setCreateTime(LocalDateTime.of(2026, 6, 9, 10, 31));
        event.setMessage("已完成正文生成");
        event.setPayloadJson("{\"stage\":\"draft\"}");
        event.setVisibility("user");
        event.setStatus("running");

        when(jobMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(task));
        when(jobApplicationService.summarizeJobEvents(100L, List.of(task.getId()), user.userId()))
                .thenReturn(List.of(JobEventSummary.builder()
                        .jobId(task.getId())
                        .eventCount(2)
                        .lastEventSeq(2L)
                        .latestEvent(jobEventVO(event))
                        .build()));

        JsonNode payload = service().tasksPayload(user);

        JsonNode taskRow = payload.path("tasks").get(0);
        JsonNode job = taskRow.path("job");
        assertThat(taskRow.path("jobId").asLong()).isEqualTo(task.getId());
        assertThat(taskRow.path("workspaceId").asLong()).isEqualTo(100L);
        assertThat(job.path("jobId").asLong()).isEqualTo(task.getId());
        assertThat(job.path("eventCount").asInt()).isEqualTo(2);
        assertThat(job.path("lastEventSeq").asLong()).isEqualTo(2L);
        assertThat(job.path("latestEvent").path("type").asText()).isEqualTo("job.progress");
        assertThat(job.path("latestEvent").path("payload").path("stage").asText()).isEqualTo("draft");

        JsonNode eventPayload = service().jobListEventPayload(user);
        JsonNode eventTaskRow = eventPayload.path("tasks").get(0);
        assertThat(eventTaskRow.path("job").path("lastEventSeq").asLong()).isEqualTo(2L);
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void claimQueuedTaskWritesLeaseOwnerExpireTimeAndHeartbeat() {
        TbJob queued = queuedTask(501L);
        TbJob claimed = queuedTask(501L);
        claimed.setStatus("running");
        when(jobMapper.selectById(queued.getId())).thenReturn(queued, claimed);
        when(jobMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        TbJob result = service().claimQueuedJobById(
                queued.getId(),
                List.of("article_generate"),
                "worker-a",
                "正在执行",
                180,
                true
        );

        assertThat(result).isSameAs(claimed);
        ArgumentCaptor<LambdaUpdateWrapper> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(jobMapper).update(isNull(), captor.capture());
        String sqlSet = captor.getValue().getSqlSet();
        assertThat(sqlSet)
                .contains("f_worker_id")
                .contains("f_execution_token")
                .contains("f_lease_expires_at")
                .contains("f_lease_owner")
                .contains("f_lease_expire_time")
                .contains("f_last_heartbeat_time");
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void renewRunningJobLeaseRequiresCurrentOwnerAndExtendsHeartbeat() {
        when(jobMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        boolean renewed = service().renewRunningJobLease(501L, "worker-a", "token-a", 180);

        assertThat(renewed).isTrue();
        ArgumentCaptor<LambdaUpdateWrapper> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(jobMapper).update(isNull(), captor.capture());
        assertThat(captor.getValue().getSqlSegment())
                .contains("f_id")
                .contains("f_status")
                .contains("f_lease_owner")
                .contains("f_worker_id")
                .contains("f_execution_token");
        assertThat(captor.getValue().getSqlSet())
                .contains("f_lease_expires_at")
                .contains("f_lease_expire_time")
                .contains("f_last_heartbeat_time");
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void staleExecutionTokenCannotRenewRunningJobLease() {
        when(jobMapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(0);

        boolean renewed = service().renewRunningJobLease(501L, "worker-a", "stale-token", 180);

        assertThat(renewed).isFalse();
        ArgumentCaptor<LambdaUpdateWrapper> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(jobMapper).update(isNull(), captor.capture());
        assertThat(captor.getValue().getSqlSegment())
                .contains("f_worker_id")
                .contains("f_execution_token");
    }

    @Test
    void requeueJobClearsLeaseFieldsBeforeRedisWakeup() {
        TbJob task = queuedTask(501L);
        task.setStatus("running");
        task.setWorkerId("worker-a");
        task.setExecutionToken("token-a");
        task.setLeaseExpiresAt("2026-06-09T01:00:00Z");
        task.setLeaseOwner("worker-a");
        task.setLeaseExpireTime("2026-06-09T01:00:00Z");
        task.setLastHeartbeatTime("2026-06-09T00:59:00Z");
        when(jobMapper.selectById(task.getId())).thenReturn(task, task);
        when(jobMapper.updateById(task)).thenReturn(1);

        String message = service().requeueAdminTasks("task:" + task.getId());

        assertThat(message).isEqualTo("任务已重新入队。");
        assertThat(task.getStatus()).isEqualTo("queued");
        assertThat(task.getWorkerId()).isNull();
        assertThat(task.getExecutionToken()).isNull();
        assertThat(task.getLeaseExpiresAt()).isNull();
        assertThat(task.getLeaseOwner()).isNull();
        assertThat(task.getLeaseExpireTime()).isNull();
        assertThat(task.getLastHeartbeatTime()).isNull();
        verify(jobQueueDispatchService).enqueue(task);
    }

    @Test
    void recoverQueuedTasksLostFromRedisReplaysEveryDatabaseQueuedJob() {
        TbJob queued = queuedTask(601L);
        when(jobMapper.selectList(any())).thenReturn(List.of(queued));

        service().recoverQueuedTasksLostFromRedis();

        verify(jobQueueDispatchService).enqueue(queued);
        verify(jobQueueDispatchService, never()).isQueueEmpty(anyString());
    }

    @Test
    void recoveredLegacyPublishWithPreviousAttemptIsUnknownNotQueuedAgain() {
        TbJob queued = queuedTask(601L);
        queued.setWorkspaceId(100L);
        queued.setType("sticker_publish");
        queued.setAttempts(1);
        when(jobMapper.selectList(any())).thenReturn(List.of(queued));

        service().recoverQueuedTasksLostFromRedis();

        @SuppressWarnings({"unchecked", "rawtypes"})
        ArgumentCaptor<LambdaUpdateWrapper<TbJob>> update = ArgumentCaptor.forClass((Class) LambdaUpdateWrapper.class);
        verify(jobMapper).update(isNull(), update.capture());
        assertThat(update.getValue().getSqlSegment()).contains("f_status", "f_attempts");
        assertThat(update.getValue().getParamNameValuePairs().values()).contains("unknown", "queued", 1);
        verify(jobQueueDispatchService, never()).enqueue(any(TbJob.class));
    }

    @Test
    void canceledQueuedLegacyPublishWithRemoteClueStaysUnknown() {
        TbJob queued = queuedTask(601L);
        queued.setWorkspaceId(100L);
        queued.setType("article_publish");
        queued.setCancelRequested(true);
        queued.setOutputJson("{\"media_id\":\"remote-1\"}");
        when(jobMapper.selectList(any())).thenReturn(List.of(), List.of(queued));

        service().recoverStaleRunningTasks();

        @SuppressWarnings({"unchecked", "rawtypes"})
        ArgumentCaptor<LambdaUpdateWrapper<TbJob>> update = ArgumentCaptor.forClass((Class) LambdaUpdateWrapper.class);
        verify(jobMapper).update(isNull(), update.capture());
        assertThat(update.getValue().getSqlSegment()).contains("f_status");
        assertThat(update.getValue().getParamNameValuePairs().values()).contains("unknown", "queued");
        verify(jobMapper, never()).updateById(any(TbJob.class));
    }

    @Test
    void unknownLegacyPublishCannotBeCanceledAfterExternalEffectMayHaveOccurred() {
        TbJob task = queuedTask(501L);
        task.setWorkspaceId(100L);
        task.setUserId(77L);
        task.setType("article_publish");
        task.setStatus("unknown");
        when(jobMapper.selectById(501L)).thenReturn(task);

        assertThat(service().cancelJob(user(77L), 501L).code()).isEqualTo(Code.COMMAND_STATUS_INVALID);
        verify(jobMapper, never()).updateById(any(TbJob.class));
        verify(commandApplicationService, never()).createCommand(any(), any());
    }

    @Test
    void queuedLegacyPublishWithPreviousAttemptCannotBeCanceledAsIfNeverStarted() {
        TbJob task = queuedTask(501L);
        task.setWorkspaceId(100L);
        task.setUserId(77L);
        task.setType("sticker_publish");
        task.setAttempts(1);
        when(jobMapper.selectById(501L)).thenReturn(task);

        assertThat(service().cancelJob(user(77L), 501L).code()).isEqualTo(Code.COMMAND_STATUS_INVALID);
        @SuppressWarnings({"unchecked", "rawtypes"})
        ArgumentCaptor<LambdaUpdateWrapper<TbJob>> update = ArgumentCaptor.forClass((Class) LambdaUpdateWrapper.class);
        verify(jobMapper).update(isNull(), update.capture());
        assertThat(update.getValue().getSqlSegment()).contains("f_status", "f_attempts");
        assertThat(update.getValue().getParamNameValuePairs().values()).contains("unknown", "queued", 1);
        verify(commandApplicationService, never()).createCommand(any(), any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"article_publish", "sticker_publish"})
    void staleLegacyPublishBecomesUnknownWithoutQueueingAnotherAttempt(String type) {
        TbJob stale = queuedTask(701L);
        stale.setType(type);
        stale.setWorkspaceId(100L);
        stale.setStatus("running");
        stale.setAttempts(1);
        stale.setVersion(4L);
        stale.setExecutionToken("worker-token");
        stale.setLeaseExpireTime("2026-09-01T00:00:00Z");
        stale.setLeaseExpiresAt("2026-09-01T00:00:00Z");
        when(jobMapper.selectList(any())).thenReturn(List.of(stale), List.of());

        service().recoverStaleRunningTasks();

        @SuppressWarnings({"unchecked", "rawtypes"})
        ArgumentCaptor<LambdaUpdateWrapper<TbJob>> update = ArgumentCaptor.forClass((Class) LambdaUpdateWrapper.class);
        verify(jobMapper).update(isNull(), update.capture());
        assertThat(update.getValue().getSqlSegment()).contains("f_status", "f_execution_token", "f_lease_expire_time");
        assertThat(update.getValue().getParamNameValuePairs().values())
                .contains("unknown", "running", "worker-token", "2026-09-01T00:00:00Z", 4L, 5L);
        verify(jobQueueDispatchService, never()).enqueue(any(TbJob.class));
        assertThat(stale.getStatus()).isEqualTo("running");
    }

    private JobCenterService service() {
        return new JobCenterService(
                jobMapper,
                contentService,
                userService,
                platformAccountService,
                systemSettingService,
                jobQueueDispatchService,
                workspaceContextResolver,
                commandApplicationService,
                jobApplicationService,
                org.mockito.Mockito.mock(com.pip.studio.module.content.service.CreativeGenerationService.class),
                org.mockito.Mockito.mock(com.pip.studio.module.content.service.CreativeReplicaAnalysisService.class),
                org.mockito.Mockito.mock(com.pip.studio.module.content.service.ContentEditService.class),
                org.mockito.Mockito.mock(com.pip.studio.module.content.service.ContentImageEditService.class),
                org.mockito.Mockito.mock(com.pip.studio.module.inspiration.service.subscription.SubscriptionExpansionService.class),
                workspaceService
        );
    }

    private TbJob queuedTask(Long taskId) {
        TbJob task = new TbJob();
        task.setId(taskId);
        task.setType("article_generate");
        task.setStatus("queued");
        task.setAttempts(0);
        task.setTimeoutSeconds(180);
        task.setCancelRequested(false);
        task.setInputJson("{}");
        task.setOutputJson("{}");
        return task;
    }

    private UserRefDTO user(Long userId) {
        return new UserRefDTO(userId, "tester", "user", false);
    }

    private WorkspaceRequestContext workspaceContext() {
        return WorkspaceRequestContext.builder()
                .workspaceId(100L)
                .operatorUserId(77L)
                .activePlatformAccountId(12L)
                .requestSource("web")
                .traceId("trace-1")
                .build();
    }

    private TbCommandRequest command(Long commandId, String commandType, WorkspaceRequestContext context) {
        TbCommandRequest command = new TbCommandRequest();
        command.setId(commandId);
        command.setWorkspaceId(context.getWorkspaceId());
        command.setOperatorUserId(context.getOperatorUserId());
        command.setActivePlatformAccountId(context.getActivePlatformAccountId());
        command.setCommandType(commandType);
        command.setCommandSource(context.getRequestSource());
        command.setTraceId(context.getTraceId());
        return command;
    }

    private JobVO jobVO(TbJob job) {
        return JobVO.builder()
                .jobId(job.getId())
                .workspaceId(job.getWorkspaceId())
                .commandId(job.getCommandId())
                .parentJobId(job.getParentJobId())
                .jobKey(job.getJobKey())
                .traceId(job.getTraceId())
                .userId(job.getUserId())
                .accountId(job.getAccountId())
                .articleId(job.getArticleId())
                .jobType(job.getType())
                .status(job.getStatus())
                .inputJson(job.getInputJson())
                .outputJson(job.getOutputJson())
                .message(job.getMessage())
                .attempts(job.getAttempts())
                .maxAttempts(job.getMaxAttempts())
                .timeoutSeconds(job.getTimeoutSeconds())
                .createTime(job.getCreateTime())
                .updateTime(job.getUpdateTime())
                .build();
    }

    private JobEventVO jobEventVO(TbJobEvent event) {
        return JobEventVO.builder()
                .eventId(event.getId())
                .jobId(event.getJobId())
                .commandId(event.getCommandId())
                .eventSeq(event.getEventSeq())
                .type(event.getType())
                .stage(event.getStage())
                .status(event.getStatus())
                .message(event.getMessage())
                .payload(event.getPayloadJson() == null ? null : com.pip.studio.common.util.JsonPayloads.parseJson(event.getPayloadJson()))
                .createdAt(event.getCreateTime())
                .visibility(event.getVisibility())
                .traceId(event.getTraceId())
                .build();
    }

    private JobArtifactVO jobArtifactVO(TbJobArtifact artifact) {
        return JobArtifactVO.builder()
                .artifactId(artifact.getId())
                .jobId(artifact.getJobId())
                .commandId(artifact.getCommandId())
                .artifactType(artifact.getArtifactType())
                .artifactName(artifact.getArtifactName())
                .storageKind(artifact.getStorageKind())
                .storageKey(artifact.getStorageKey())
                .contentType(artifact.getContentType())
                .checksum(artifact.getChecksum())
                .sizeBytes(artifact.getSizeBytes())
                .payloadJson(artifact.getPayloadJson())
                .summaryJson(artifact.getSummaryJson())
                .status(artifact.getStatus())
                .build();
    }
}
