package com.pip.studio.module.execution.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationModelSourceEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.billing.model.dto.QuotaReservationRefDTO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.WorkspaceCreationPolicyDTO;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.entity.TbCommandConfirmation;
import com.pip.studio.module.execution.mapper.TbCommandConfirmationMapper;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.execution.mapper.TbCommandRequestMapper;
import com.pip.studio.module.operation.service.OperatingBriefService;
import com.pip.studio.module.operation.model.dto.OperatingBriefSnapshotRefDTO;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.entity.TbWorkspaceMember;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CommandApplicationServiceTest {

    @Mock
    private TbCommandRequestMapper commandRequestMapper;

    @Mock
    private TbCommandConfirmationMapper commandConfirmationMapper;

    @Mock
    private TbJobMapper jobMapper;

    @Mock
    private WorkspaceService workspaceApplicationService;

    @Mock
    private AuditLogService auditLogApplicationService;

    @Mock
    private OperatingBriefService operatingBriefApplicationService;

    @Mock
    private BillingService billingApplicationService;

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        initTableInfo(TbCommandRequest.class);
        initTableInfo(TbJob.class);
    }

    @Test
    void workspaceCreationCanAwaitConfirmationWithoutReservingPlatformQuota() {
        var context = context();
        var policy = new WorkspaceCreationPolicyDTO(1, CreationModelSourceEnum.WORKSPACE, "a".repeat(64));
        var stored = new AtomicReference<TbCommandRequest>();
        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(commandRequestMapper.selectOne(any())).thenAnswer(invocation -> stored.get());
        when(commandRequestMapper.insert(any(TbCommandRequest.class))).thenAnswer(invocation -> {
            TbCommandRequest command = invocation.getArgument(0);
            command.setId(701L);
            stored.set(command);
            return 1;
        });

        var service = service();
        var command = service.createConfirmedWorkspaceCreationRef(context, 20L, "workspace-123", "{\"briefVersionId\":42}", policy);

        assertThat(command.status()).isEqualTo(CommandService.STATUS_AWAITING_CONFIRMATION);
        assertThat(command.activePlatformAccountId()).isEqualTo(20L);
        assertThat(command.quotaReservationId()).isNull();
        assertThat(service.workspaceCreationPolicy(command)).isEqualTo(policy);
        verifyNoInteractions(billingApplicationService);
        stored.get().setQuotaReservationId(123L);
        assertThatThrownBy(() -> service.createConfirmedWorkspaceCreationRef(context, 20L, "workspace-123",
                "{\"briefVersionId\":42}", policy)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
    }

    @Test
    void revokedPermissionCannotReuseAnExistingCommandOrCreateAnotherOne() {
        WorkspaceRequestContext context = context();
        CommandCreateForm request = new CommandCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setCommandType("publish.create_draft");
        request.setIdempotencyKey("same-request");
        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(workspaceApplicationService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.PUBLISH_WRITE))
                .thenThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN));

        assertThatThrownBy(() -> service().createCommand(context, request))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
        verify(commandRequestMapper, never()).selectOne(any());
        verify(commandRequestMapper, never()).insert(any(TbCommandRequest.class));
    }

    @Test
    void createCommandStoresGeneratedOperatingBriefSnapshotId() {
        WorkspaceRequestContext context = context();
        OperatingBriefSnapshotRefDTO snapshot = snapshot(context);
        QuotaReservationRefDTO quotaReservation = quotaReservation(context);
        CommandCreateForm request = new CommandCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setCommandType("content.generate_article");
        request.setCommandSource("web");
        request.setIdempotencyKey("article:20:generate");
        request.setRiskLevel("normal");
        request.setRequiresConfirmation(false);
        request.setRequestJson("{\"accountId\":20}");
        request.setPolicySnapshotJson("{}");
        request.setMetaJson("{}");

        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(commandRequestMapper.selectOne(any())).thenReturn(null);
        when(operatingBriefApplicationService.createSnapshotRefForContext(any(WorkspaceRequestContext.class), eq("command:content.generate_article"))).thenReturn(snapshot);
        when(billingApplicationService.reserveForCommand(any(WorkspaceRequestContext.class), any(CommandRefDTO.class))).thenReturn(quotaReservation);
        when(commandRequestMapper.insert(any(TbCommandRequest.class))).thenAnswer(invocation -> {
            TbCommandRequest command = invocation.getArgument(0);
            command.setId(701L);
            return 1;
        });

        TbCommandRequest command = service().createCommand(context, request);

        ArgumentCaptor<WorkspaceRequestContext> contextCaptor = ArgumentCaptor.forClass(WorkspaceRequestContext.class);
        verify(operatingBriefApplicationService).createSnapshotRefForContext(contextCaptor.capture(), eq("command:content.generate_article"));
        assertThat(contextCaptor.getValue().getWorkspaceId()).isEqualTo(context.getWorkspaceId());
        assertThat(contextCaptor.getValue().getActivePlatformAccountId()).isEqualTo(context.getActivePlatformAccountId());

        ArgumentCaptor<TbCommandRequest> commandCaptor = ArgumentCaptor.forClass(TbCommandRequest.class);
        verify(commandRequestMapper).insert(commandCaptor.capture());
        TbCommandRequest inserted = commandCaptor.getValue();
        assertThat(command).isSameAs(inserted);
        assertThat(inserted.getId()).isEqualTo(701L);
        assertThat(inserted.getWorkspaceId()).isEqualTo(context.getWorkspaceId());
        assertThat(inserted.getOperatorUserId()).isEqualTo(context.getOperatorUserId());
        assertThat(inserted.getActivePlatformAccountId()).isEqualTo(context.getActivePlatformAccountId());
        assertThat(inserted.getCommandType()).isEqualTo("content.generate_article");
        assertThat(inserted.getStatus()).isEqualTo(CommandService.STATUS_APPROVED);
        assertThat(inserted.getOperatingBriefSnapshotId()).isEqualTo(snapshot.operatingBriefSnapshotId());
        assertThat(inserted.getQuotaReservationId()).isEqualTo(quotaReservation.quotaReservationId());
        assertThat(inserted.getTraceId()).isEqualTo(context.getTraceId());
        assertThat(inserted.getRequestJson()).isEqualTo("{\"accountId\":20}");
        verify(commandRequestMapper).updateById(inserted);
    }

    @Test
    void highRiskPublishDraftCommandRequiresConfirmationByPolicy() {
        WorkspaceRequestContext context = context();
        OperatingBriefSnapshotRefDTO snapshot = snapshot(context);
        QuotaReservationRefDTO quotaReservation = quotaReservation(context);
        CommandCreateForm request = new CommandCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setCommandType("publish.create_wechat_draft");
        request.setCommandSource("assistant");
        request.setIdempotencyKey("publish:20:draft");
        request.setRiskLevel("normal");
        request.setRequiresConfirmation(false);
        request.setRequestJson("{\"publishPackageId\":20}");
        request.setPolicySnapshotJson("{}");
        request.setMetaJson("{}");

        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(commandRequestMapper.selectOne(any())).thenReturn(null);
        when(operatingBriefApplicationService.createSnapshotRefForContext(any(WorkspaceRequestContext.class), eq("command:publish.create_wechat_draft"))).thenReturn(snapshot);
        when(billingApplicationService.reserveForCommand(any(WorkspaceRequestContext.class), any(CommandRefDTO.class))).thenReturn(quotaReservation);
        when(commandRequestMapper.insert(any(TbCommandRequest.class))).thenAnswer(invocation -> {
            TbCommandRequest command = invocation.getArgument(0);
            command.setId(702L);
            return 1;
        });

        TbCommandRequest command = service().createCommand(context, request);

        ArgumentCaptor<TbCommandRequest> commandCaptor = ArgumentCaptor.forClass(TbCommandRequest.class);
        verify(commandRequestMapper).insert(commandCaptor.capture());
        TbCommandRequest inserted = commandCaptor.getValue();
        assertThat(command).isSameAs(inserted);
        assertThat(inserted.getStatus()).isEqualTo(CommandService.STATUS_AWAITING_CONFIRMATION);
        assertThat(inserted.getRiskLevel()).isEqualTo("high");
        assertThat(inserted.getRequiresConfirmation()).isTrue();
        assertThat(inserted.getQuotaReservationId()).isEqualTo(quotaReservation.quotaReservationId());

        ArgumentCaptor<TbCommandConfirmation> confirmationCaptor = ArgumentCaptor.forClass(TbCommandConfirmation.class);
        verify(commandConfirmationMapper).insert(confirmationCaptor.capture());
        TbCommandConfirmation confirmation = confirmationCaptor.getValue();
        assertThat(confirmation.getWorkspaceId()).isEqualTo(context.getWorkspaceId());
        assertThat(confirmation.getCommandId()).isEqualTo(command.getId());
        assertThat(confirmation.getConfirmationType()).isEqualTo("manual");
        assertThat(confirmation.getStatus()).isEqualTo(CommandService.CONFIRMATION_PENDING);
    }

    @Test
    void highRiskDeleteCommandRequiresConfirmationByPolicy() {
        WorkspaceRequestContext context = context();
        OperatingBriefSnapshotRefDTO snapshot = snapshot(context);
        QuotaReservationRefDTO quotaReservation = quotaReservation(context);
        CommandCreateForm request = new CommandCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setCommandType("content.delete_draft");
        request.setCommandSource("web");
        request.setIdempotencyKey("draft:20:delete");
        request.setRiskLevel("normal");
        request.setRequiresConfirmation(false);
        request.setRequestJson("{\"articleId\":20}");
        request.setPolicySnapshotJson("{}");
        request.setMetaJson("{}");

        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(commandRequestMapper.selectOne(any())).thenReturn(null);
        when(operatingBriefApplicationService.createSnapshotRefForContext(any(WorkspaceRequestContext.class), eq("command:content.delete_draft"))).thenReturn(snapshot);
        when(billingApplicationService.reserveForCommand(any(WorkspaceRequestContext.class), any(CommandRefDTO.class))).thenReturn(quotaReservation);
        when(commandRequestMapper.insert(any(TbCommandRequest.class))).thenAnswer(invocation -> {
            TbCommandRequest command = invocation.getArgument(0);
            command.setId(707L);
            return 1;
        });

        TbCommandRequest command = service().createCommand(context, request);

        ArgumentCaptor<TbCommandRequest> commandCaptor = ArgumentCaptor.forClass(TbCommandRequest.class);
        verify(commandRequestMapper).insert(commandCaptor.capture());
        TbCommandRequest inserted = commandCaptor.getValue();
        assertThat(command).isSameAs(inserted);
        assertThat(inserted.getStatus()).isEqualTo(CommandService.STATUS_AWAITING_CONFIRMATION);
        assertThat(inserted.getRiskLevel()).isEqualTo("high");
        assertThat(inserted.getRequiresConfirmation()).isTrue();

        ArgumentCaptor<TbCommandConfirmation> confirmationCaptor = ArgumentCaptor.forClass(TbCommandConfirmation.class);
        verify(commandConfirmationMapper).insert(confirmationCaptor.capture());
        assertThat(confirmationCaptor.getValue().getCommandId()).isEqualTo(command.getId());
        assertThat(confirmationCaptor.getValue().getStatus()).isEqualTo(CommandService.CONFIRMATION_PENDING);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "schedule,approved,false",
            "web,awaitingConfirmation,true"
    })
    void scheduledPolicyUsesTrustedContextRatherThanRequestBody(String trustedSource, String expectedStatus, boolean confirmation) {
        WorkspaceRequestContext context = context().toBuilder().requestSource(trustedSource).build();
        OperatingBriefSnapshotRefDTO snapshot = snapshot(context);
        QuotaReservationRefDTO quotaReservation = quotaReservation(context);
        CommandCreateForm request = new CommandCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setCommandType("content.generate_article");
        request.setCommandSource("schedule");
        request.setIdempotencyKey("schedule:20:2026-06-09 09:00");
        request.setRiskLevel("high");
        request.setRequiresConfirmation(false);
        request.setRequestJson("{\"scheduleId\":20,\"autoPublish\":true}");
        request.setPolicySnapshotJson("{}");
        request.setMetaJson("{\"preAuthorizedBySchedule\":true}");

        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(commandRequestMapper.selectOne(any())).thenReturn(null);
        when(operatingBriefApplicationService.createSnapshotRefForContext(any(WorkspaceRequestContext.class), eq("command:content.generate_article"))).thenReturn(snapshot);
        when(billingApplicationService.reserveForCommand(any(WorkspaceRequestContext.class), any(CommandRefDTO.class))).thenReturn(quotaReservation);
        when(commandRequestMapper.insert(any(TbCommandRequest.class))).thenAnswer(invocation -> {
            TbCommandRequest command = invocation.getArgument(0);
            command.setId(706L);
            return 1;
        });

        TbCommandRequest command = service().createCommand(context, request);

        ArgumentCaptor<TbCommandRequest> commandCaptor = ArgumentCaptor.forClass(TbCommandRequest.class);
        verify(commandRequestMapper).insert(commandCaptor.capture());
        TbCommandRequest inserted = commandCaptor.getValue();
        assertThat(command).isSameAs(inserted);
        assertThat(inserted.getCommandSource()).isEqualTo(trustedSource);
        assertThat(inserted.getStatus()).isEqualTo(expectedStatus);
        assertThat(inserted.getRiskLevel()).isEqualTo("high");
        assertThat(inserted.getRequiresConfirmation()).isEqualTo(confirmation);
        verify(commandConfirmationMapper, org.mockito.Mockito.times(confirmation ? 1 : 0))
                .insert(any(TbCommandConfirmation.class));
    }

    @Test
    void createCommandReturnsExistingIdempotentCommandAndBackfillsQuotaReservation() {
        WorkspaceRequestContext context = context();
        TbCommandRequest existing = new TbCommandRequest();
        existing.setId(705L);
        existing.setWorkspaceId(context.getWorkspaceId());
        existing.setOperatorUserId(context.getOperatorUserId());
        existing.setActivePlatformAccountId(context.getActivePlatformAccountId());
        existing.setCommandType("content.generate_article");
        existing.setCommandSource("web");
        existing.setIdempotencyKey("article:20:generate");
        existing.setStatus(CommandService.STATUS_APPROVED);
        existing.setRiskLevel("normal");
        existing.setQuotaReservationId(0L);
        existing.setTraceId(context.getTraceId());
        QuotaReservationRefDTO quotaReservation = quotaReservation(context, 905L, existing.getId());

        CommandCreateForm request = new CommandCreateForm();
        request.setWorkspaceId(context.getWorkspaceId());
        request.setCommandType("content.generate_article");
        request.setCommandSource("web");
        request.setIdempotencyKey(existing.getIdempotencyKey());
        request.setRiskLevel("normal");
        request.setRequiresConfirmation(false);
        request.setRequestJson("{\"accountId\":20}");
        request.setPolicySnapshotJson("{}");
        request.setMetaJson("{}");

        when(workspaceApplicationService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())).thenReturn(true);
        when(commandRequestMapper.selectOne(any())).thenReturn(existing);
        when(billingApplicationService.reserveForCommand(any(WorkspaceRequestContext.class), any(CommandRefDTO.class))).thenReturn(quotaReservation);

        TbCommandRequest command = service().createCommand(context, request);

        assertThat(command).isSameAs(existing);
        assertThat(existing.getQuotaReservationId()).isEqualTo(quotaReservation.quotaReservationId());
        verify(billingApplicationService).reserveForCommand(any(WorkspaceRequestContext.class), any(CommandRefDTO.class));
        verify(commandRequestMapper).updateById(existing);
        verify(commandRequestMapper, never()).insert(any(TbCommandRequest.class));
        verify(operatingBriefApplicationService, never()).createSnapshotRefForContext(any(), any());
        verify(commandConfirmationMapper, never()).insert(any(TbCommandConfirmation.class));
    }

    @Test
    void requireApprovedCommandRejectsAwaitingConfirmationCommand() {
        TbCommandRequest pending = new TbCommandRequest();
        pending.setId(703L);
        pending.setWorkspaceId(100L);
        pending.setStatus(CommandService.STATUS_AWAITING_CONFIRMATION);

        when(commandRequestMapper.selectOne(any())).thenReturn(pending);

        assertThatThrownBy(() -> service().requireApprovedCommand(100L, pending.getId()))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
    }

    private CommandService service() {
        return new CommandService(
                commandRequestMapper,
                commandConfirmationMapper,
                jobMapper,
                workspaceApplicationService,
                auditLogApplicationService,
                operatingBriefApplicationService,
                billingApplicationService
        );
    }

    @Test
    void parameterFailureUsesExactOwnerTargetAndStatusVersionCasWithFixedError() {
        var context = context();
        when(workspaceApplicationService.isActiveMember(100L, 9L)).thenReturn(true);
        var row = new TbCommandRequest();
        row.setId(701L);
        row.setWorkspaceId(100L);
        row.setOperatorUserId(9L);
        row.setActivePlatformAccountId(200L);
        row.setCommandType("account.parameters.save");
        row.setStatus(CommandService.STATUS_APPROVED);
        row.setRequiresConfirmation(true);
        row.setConfirmedTime(java.time.LocalDateTime.now());
        row.setVersion(4L);
        when(commandRequestMapper.lockAccountParametersCommand(100L, 701L)).thenReturn(row);
        when(commandRequestMapper.update(isNull(), any())).thenAnswer(call -> {
            var update = (com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<?>) call.getArgument(1);
            assertThat(update.getSqlSegment()).contains("f_workspace_id", "f_operator_user_id",
                    "f_active_platform_account_id", "f_command_type", "f_status", "f_version");
            assertThat(update.getParamNameValuePairs().values()).contains(
                    100L, 9L, 200L, "account.parameters.save", "approved", 4L, "failed", 5L,
                    Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT.name());
            return 1;
        });
        service().failConfirmedAccountParameters(context, 701L, 200L, Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        verify(workspaceApplicationService).requirePermission(100L, 9L, WorkspacePermissionEnum.ACCOUNT_MANAGE);
        verify(auditLogApplicationService).recordWorkspaceAction(eq(context), eq("command"), eq(701L),
                eq("account.parameters.command.fail"), eq("approved"), eq("failed"), any());
        verifyNoInteractions(jobMapper, billingApplicationService);
    }

    @Test
    void parameterFailureCannotOverwriteCommittedSuccessOrAnotherOperatorTarget() {
        var context = context();
        when(workspaceApplicationService.isActiveMember(100L, 9L)).thenReturn(true);
        var row = new TbCommandRequest();
        row.setId(701L);
        row.setWorkspaceId(100L);
        row.setOperatorUserId(9L);
        row.setActivePlatformAccountId(200L);
        row.setCommandType("account.parameters.save");
        row.setStatus(CommandService.STATUS_SUCCEEDED);
        row.setRequiresConfirmation(true);
        row.setConfirmedTime(java.time.LocalDateTime.now());
        row.setVersion(4L);
        when(commandRequestMapper.lockAccountParametersCommand(100L, 701L)).thenReturn(row);
        service().failConfirmedAccountParameters(context, 701L, 200L, Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT);
        row.setStatus(CommandService.STATUS_APPROVED);
        row.setOperatorUserId(10L);
        assertThatThrownBy(() -> service().failConfirmedAccountParameters(context, 701L, 200L,
                Code.ACCOUNT_CREDENTIAL_VERSION_CONFLICT)).isInstanceOf(BusinessException.class);
        verify(commandRequestMapper, never()).update(isNull(), any());
        verifyNoInteractions(auditLogApplicationService);
    }

    @Test
    void parameterFailureRejectsInfrastructureReasonsAndCasFailureRollsBackAudit() {
        var context = context();
        when(workspaceApplicationService.isActiveMember(100L, 9L)).thenReturn(true);
        assertThatThrownBy(() -> service().failConfirmedAccountParameters(context, 701L, 200L, Code.STATUS_ERROR))
                .isInstanceOf(BusinessException.class);
        verify(commandRequestMapper, never()).lockAccountParametersCommand(any(), any());
        var row = new TbCommandRequest();
        row.setId(701L);
        row.setWorkspaceId(100L);
        row.setOperatorUserId(9L);
        row.setActivePlatformAccountId(200L);
        row.setCommandType("account.parameters.save");
        row.setStatus(CommandService.STATUS_APPROVED);
        row.setRequiresConfirmation(true);
        row.setConfirmedTime(java.time.LocalDateTime.now());
        row.setVersion(4L);
        when(commandRequestMapper.lockAccountParametersCommand(100L, 701L)).thenReturn(row);
        assertThatThrownBy(() -> service().failConfirmedAccountParameters(context, 701L, 200L,
                Code.ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
        verifyNoInteractions(auditLogApplicationService);
    }

    private static void initTableInfo(Class<?> entityType) {
        if (TableInfoHelper.getTableInfo(entityType) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), entityType);
        }
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(100L)
                .operatorUserId(9L)
                .memberRole(WorkspaceService.ROLE_OWNER)
                .requestSource("web")
                .activePlatformAccountId(200L)
                .traceId("trace-1")
                .build();
    }

    private TbWorkspaceMember member(WorkspaceRequestContext context) {
        TbWorkspaceMember member = new TbWorkspaceMember();
        member.setWorkspaceId(context.getWorkspaceId());
        member.setUserId(context.getOperatorUserId());
        member.setRole(WorkspaceService.ROLE_OWNER);
        member.setStatus(WorkspaceService.STATUS_ACTIVE);
        return member;
    }

    private OperatingBriefSnapshotRefDTO snapshot(WorkspaceRequestContext context) {
        return new OperatingBriefSnapshotRefDTO(
                300L,
                context.getWorkspaceId(),
                context.getActivePlatformAccountId(),
                "platformAccount",
                context.getActivePlatformAccountId(),
                "增长研究所",
                "{\"accountName\":\"增长研究所\"}",
                "hash",
                "command:test",
                "active",
                context.getTraceId(),
                null,
                null
        );
    }

    private QuotaReservationRefDTO quotaReservation(WorkspaceRequestContext context) {
        return quotaReservation(context, 901L, 701L);
    }

    private QuotaReservationRefDTO quotaReservation(WorkspaceRequestContext context, Long reservationId, Long commandId) {
        return new QuotaReservationRefDTO(
                reservationId,
                context.getWorkspaceId(),
                commandId,
                501L,
                "commandEstimate",
                null,
                null,
                false,
                "",
                "reserved",
                null,
                null,
                context.getTraceId(),
                "{}",
                null,
                null
        );
    }
}
