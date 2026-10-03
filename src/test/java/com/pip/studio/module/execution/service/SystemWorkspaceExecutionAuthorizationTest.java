package com.pip.studio.module.execution.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.entity.TbJobEvent;
import com.pip.studio.module.execution.mapper.*;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.operation.service.OperatingBriefService;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserReferenceService;
import com.pip.studio.module.workspace.entity.TbWorkspaceMember;
import com.pip.studio.module.workspace.mapper.TbWorkspaceMapper;
import com.pip.studio.module.workspace.mapper.TbWorkspaceMemberMapper;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SystemWorkspaceExecutionAuthorizationTest {

    @ParameterizedTest
    @CsvSource({
            "true, admin, false, true",
            "true, user, false, false",
            "true, missing, false, false",
            "false, admin, false, false",
            "false, user, true, true",
            "true, system, true, true"
    })
    void commandAndJobUseRealSystemAdminWithoutGrantingTenantMembership(
            boolean systemWorkspace, String role, boolean member, boolean allowed
    ) {
        for (Class<?> entity : new Class<?>[]{TbWorkspaceMember.class, TbCommandRequest.class, TbJob.class, TbJobEvent.class}) {
            if (TableInfoHelper.getTableInfo(entity) == null) {
                TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), entity);
            }
        }
        long workspaceId = systemWorkspace ? BasicConstant.SYSTEM_WORKSPACE_ID : 100L;
        long operatorId = "system".equals(role) ? BasicConstant.SYSTEM_PRINCIPAL_USER_ID : 9L;
        var members = mock(TbWorkspaceMemberMapper.class);
        var users = mock(UserReferenceService.class);
        var audit = mock(AuditLogService.class);
        if (member) {
            when(members.selectOne(any())).thenReturn(new TbWorkspaceMember());
        }
        if (!"missing".equals(role)) {
            when(users.userRef(operatorId)).thenReturn(new UserRefDTO(operatorId, "operator", role));
        }
        var workspace = new WorkspaceService(mock(TbWorkspaceMapper.class), members, users, audit);
        var commands = mock(TbCommandRequestMapper.class);
        var jobs = mock(TbJobMapper.class);
        var commandService = new CommandService(commands, mock(TbCommandConfirmationMapper.class), jobs,
                workspace, audit, mock(OperatingBriefService.class), mock(BillingService.class));
        var jobService = new JobService(jobs, mock(TbJobEventMapper.class), mock(TbJobArtifactMapper.class),
                workspace, commandService, mock(JobQueueDispatchService.class),
                mock(com.pip.studio.module.publish.service.PublishRecoveryService.class),
                mock(com.pip.studio.module.publish.service.PublishPlanStatusService.class),
                mock(JobHandoffArtifactQueryService.class));
        if (systemWorkspace && "admin".equals(role)) {
            jobService.requireSystemTaskOperator(workspaceId, operatorId);
        } else {
            assertThatThrownBy(() -> jobService.requireSystemTaskOperator(workspaceId, operatorId))
                    .isInstanceOf(BusinessException.class).extracting("codeInt")
                    .isEqualTo(Code.INSP_ADMIN_FORBIDDEN.getCode());
        }
        var context = WorkspaceRequestContext.builder().workspaceId(workspaceId).operatorUserId(operatorId)
                .memberRole("owner").requestSource("admin.inspiration.news.channel.collect").build();
        var commandForm = new CommandCreateForm();
        commandForm.setWorkspaceId(workspaceId);
        commandForm.setCommandType("inspiration.refresh");
        commandForm.setRequestJson("{}");
        var jobForm = new JobCreateForm();
        jobForm.setJobType("hotspot_global_refresh");
        jobForm.setInputJson("{}");
        if (!allowed) {
            assertThatThrownBy(() -> commandService.createCommand(context, commandForm))
                    .isInstanceOf(BusinessException.class).extracting("codeInt")
                    .isEqualTo(Code.ACCESS_DENIED.getCode());
            assertThatThrownBy(() -> jobService.createJob(context, jobForm))
                    .isInstanceOf(BusinessException.class).extracting("codeInt")
                    .isEqualTo(Code.ACCESS_DENIED.getCode());
            verify(commands, never()).insert(any(TbCommandRequest.class));
            verify(jobs, never()).insert(any(TbJob.class));
        } else {
            doAnswer(invocation -> {
                ((TbCommandRequest) invocation.getArgument(0)).setId(701L);
                return 1;
            }).when(commands).insert(any(TbCommandRequest.class));
            doAnswer(invocation -> {
                ((TbJob) invocation.getArgument(0)).setId(801L);
                return 1;
            }).when(jobs).insert(any(TbJob.class));
            var command = commandService.createCommand(context, commandForm);
            when(commands.selectOne(any())).thenReturn(command);
            jobForm.setCommandId(command.getId());
            var job = jobService.createJob(context, jobForm);
            assertThat(command.getWorkspaceId()).isEqualTo(workspaceId);
            assertThat(command.getOperatorUserId()).isEqualTo(operatorId);
            assertThat(job.getWorkspaceId()).isEqualTo(workspaceId);
            assertThat(job.getUserId()).isEqualTo(operatorId);
            assertThat(job.getCommandId()).isEqualTo(command.getId());
        }
        verify(members, never()).insert(any(TbWorkspaceMember.class));
        assertThat(workspace.isActiveMember(workspaceId, operatorId)).isEqualTo(member);
    }

    @org.junit.jupiter.api.Test
    void activationLocksOnlyUncanceledRunningAdminJobWithLiveLeaseAndMatchingActor() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbJob.class);
        var workspace = mock(WorkspaceService.class);
        when(workspace.isSystemWorkspaceOperator(BasicConstant.SYSTEM_WORKSPACE_ID, 9L)).thenReturn(true);
        var jobs = mock(TbJobMapper.class);
        var service = new JobService(jobs, mock(TbJobEventMapper.class), mock(TbJobArtifactMapper.class),
                workspace, mock(CommandService.class), mock(JobQueueDispatchService.class),
                mock(com.pip.studio.module.publish.service.PublishRecoveryService.class),
                mock(com.pip.studio.module.publish.service.PublishPlanStatusService.class),
                mock(JobHandoffArtifactQueryService.class));
        assertThatThrownBy(() -> service.lockRunningAdminJob(801L, "lease-token",
                BasicConstant.SYSTEM_WORKSPACE_ID, 9L)).hasMessageContaining("已取消或租约失效");
        var query = org.mockito.ArgumentCaptor.forClass(com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper.class);
        verify(jobs).selectOne(query.capture());
        assertThat(query.getValue().getSqlSegment()).contains("f_id", "f_workspace_id", "f_user_id",
                "f_status", "f_execution_token", "f_cancel_requested", "f_lease_expires_at",
                "clock_timestamp()", "FOR UPDATE");
        assertThat(query.getValue().getParamNameValuePairs()).containsValues(
                801L, BasicConstant.SYSTEM_WORKSPACE_ID, 9L, "running", "lease-token", false);
    }
}
