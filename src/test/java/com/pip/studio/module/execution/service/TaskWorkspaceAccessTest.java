package com.pip.studio.module.execution.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.model.dto.JobDetail;
import com.pip.studio.module.execution.model.vo.JobEventVO;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 个人任务详情、事件与动作不能借用管理员系统任务的例外。 */
@ExtendWith(MockitoExtension.class)
class TaskWorkspaceAccessTest {
    @Mock TbJobMapper jobs;
    @Mock WorkspaceContextService contexts;
    @Mock WorkspaceService workspaces;
    @Mock PlatformAccountService accounts;
    @Mock ContentService content;
    @Mock JobService facts;
    @InjectMocks JobCenterService service;

    private final TbJob job = new TbJob();

    @BeforeEach
    void setup() {
        job.setId(67L);
        job.setUserId(51L);
        job.setWorkspaceId(42L);
        job.setType("hotspot_global_refresh");
        job.setStatus("failed");
        when(jobs.selectById(67L)).thenReturn(job);
    }

    @Test
    void personalReadsAndWritesCheckMembershipEvenForSystemOperators() {
        when(contexts.resolveExecution(42L, 51L, "web", null, WorkspacePermissionEnum.CONTENT_READ))
                .thenThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN));
        assertTrue(service.canSubscribe(51L, "admin", 67L, null));
        assertFalse(service.canSubscribe(51L, "admin", 67L, 42L));
        assertEquals(Code.TASK_NOT_FOUND, service.jobDetailTyped(51L, "admin", 67L, 42L).code());
        assertEquals(Code.TASK_NOT_FOUND, service.cancelJobTyped(51L, "admin", 67L, 42L).code());
        assertEquals(Code.TASK_NOT_FOUND, service.retryJobTyped(51L, "admin", 67L, 42L).code());
    }

    @Test
    void neverBuildsPayloadForOtherMembersOtherSpacesOrInternalSteps() {
        assertFalse(service.canSubscribe(99L, "admin", 67L, 42L));
        assertFalse(service.canSubscribe(51L, "admin", 67L, 43L));
        job.setParentJobId(12L);
        assertNull(service.jobDetailEvent(51L, "admin", 67L, 2L, 42L));
        job.setParentJobId(null);
        job.setType("inspiration_admin_batch_governance");
        assertEquals(Code.TASK_NOT_FOUND, service.jobDetailTyped(51L, "user", 67L, 42L).code());
        verifyNoInteractions(contexts);
    }

    @Test
    void detailUsesOnlyTheJobWorkspaceAndKeepsTheFinalStateAtTheSameCursor() {
        job.setType("content.article.generate");
        job.setInputJson("{\"private\":\"not-public\"}");
        job.setAccountId(88L);
        job.setArticleId(99L);
        job.setStatus("completed");
        var allowed = WorkspaceRequestContext.builder().workspaceId(42L).operatorUserId(51L)
                .permissions(List.of("execution.read", "content.read", "account.read")).build();
        when(contexts.resolveExecution(42L, 51L, "web", null, WorkspacePermissionEnum.CONTENT_READ)).thenReturn(allowed);
        when(accounts.shellForContext(argThat(c -> c.getWorkspaceId().equals(42L) && c.getOperatorUserId().equals(51L)), eq(88L)))
                .thenReturn(PlatformAccountShellDTO.builder().id(88L).workspaceId(42L).name("原账号").build());
        when(facts.getJobDetail(42L, 67L, 51L)).thenReturn(JobDetail.builder()
                .events(List.of(JobEventVO.builder().eventSeq(7L).eventId(77L).jobId(67L).build())).build());
        var detail = service.jobDetailTyped(51L, "user", 67L, 42L).data();
        assertEquals("原账号", detail.getTaskAccount().getName());
        assertEquals(88L, detail.getTaskAccount().getId());
        assertFalse(detail.getCanViewTaskData());
        assertEquals("{}", detail.getTask().getInputJson());
        assertNull(detail.getTaskData());
        verify(content).findJobTaskArticleSnapshot(42L, 51L, 99L);
        var last = service.jobDetailEvent(51L, "user", 67L, 7L, 42L);
        assertEquals("completed", last.getTask().getStatus());
        assertEquals(7L, last.getJob().getLastEventSeq());
        assertTrue(last.getJob().getEvents().isEmpty());
        assertNull(service.jobDetailEvent(51L, "user", 67L, 7L));
        verify(accounts, never()).activeShell(any());
    }

    @Test
    void duplicateRetryStopsBeforeCreatingOrWakingAnotherJob() {
        var allowed = WorkspaceRequestContext.builder().workspaceId(42L).operatorUserId(51L)
                .permissions(List.of("execution.read", "content.read", "content.write")).build();
        when(contexts.resolveExecution(42L, 51L, "web", null, WorkspacePermissionEnum.CONTENT_READ)).thenReturn(allowed);
        when(jobs.exists(any())).thenReturn(true);
        assertEquals(Code.COMMAND_STATUS_INVALID, service.retryJobTyped(51L, "user", 67L, 42L).code());
        var order = inOrder(facts, jobs);
        order.verify(facts).lockJobCreation("task-retry", "42:67");
        order.verify(jobs).exists(any());
        verify(workspaces).requirePermission(42L, 51L, WorkspacePermissionEnum.CONTENT_WRITE);
        verify(jobs, never()).insert(any(TbJob.class));
        verify(facts, never()).enqueueAfterCommit(any(TbJob.class));
    }

    @Test
    void checksPermissionAgainWhenResumingAnActiveSubscription() {
        job.setParentJobId(20L);
        job.setJobKey("task.retry:20:33");
        var allowed = WorkspaceRequestContext.builder().workspaceId(42L).operatorUserId(51L)
                .permissions(List.of("execution.read", "content.read")).build();
        when(contexts.resolveExecution(42L, 51L, "web", null, WorkspacePermissionEnum.CONTENT_READ))
                .thenReturn(allowed).thenReturn(allowed.toBuilder().permissions(List.of("content.read")).build());
        assertTrue(service.canSubscribe(51L, "user", 67L, 42L));
        assertNull(service.jobDetailEvent(51L, "user", 67L, 2L, 42L));
    }
}
