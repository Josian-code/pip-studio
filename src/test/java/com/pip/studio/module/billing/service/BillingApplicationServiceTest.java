package com.pip.studio.module.billing.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.billing.entity.TbQuotaReservation;
import com.pip.studio.module.billing.mapper.TbQuotaReservationMapper;
import com.pip.studio.module.billing.entity.TbQuotaWallet;
import com.pip.studio.module.billing.mapper.TbQuotaWalletMapper;
import com.pip.studio.module.billing.entity.TbUsageLedger;
import com.pip.studio.module.billing.mapper.TbUsageLedgerMapper;
import com.pip.studio.module.billing.entity.TbUsageRecord;
import com.pip.studio.module.billing.mapper.TbUsageRecordMapper;
import com.pip.studio.module.billing.model.dto.QuotaReservationRefDTO;
import com.pip.studio.module.billing.model.dto.UsageRecordRefDTO;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.service.CommandReferenceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BillingApplicationServiceTest {

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    @Mock
    private TbQuotaWalletMapper quotaWalletMapper;

    @Mock
    private TbQuotaReservationMapper quotaReservationMapper;

    @Mock
    private TbUsageRecordMapper usageRecordMapper;

    @Mock
    private TbUsageLedgerMapper usageLedgerMapper;

    @Mock
    private CommandReferenceService commandReferenceService;

    @Mock
    private WorkspaceService workspaceService;

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        initTableInfo(TbQuotaWallet.class);
        initTableInfo(TbQuotaReservation.class);
        initTableInfo(TbUsageRecord.class);
    }

    @Test
    void legacyStickerPlanUsageCountsOnlyBoundedRows() {
        var context = context();
        when(usageRecordMapper.selectList(any())).thenReturn(List.of(), List.of(new TbUsageRecord()),
                List.of(new TbUsageRecord(), new TbUsageRecord()));

        assertThat(service().legacyStickerPlanUsageCountAtLeast(context, 900L)).isZero();
        assertThat(service().legacyStickerPlanUsageCountAtLeast(context, 900L)).isEqualTo(1);
        assertThat(service().legacyStickerPlanUsageCountAtLeast(context, 900L)).isEqualTo(2);
        verify(workspaceService, org.mockito.Mockito.times(3))
                .requirePermission(100L, 9L, WorkspacePermissionEnum.CONTENT_READ);
    }

    @Test
    void legacyStickerImageUsageIsBoundedAndRequiresContentRead() {
        var context = context();
        when(usageRecordMapper.selectList(any())).thenReturn(
                List.of(new TbUsageRecord(), new TbUsageRecord()));

        assertThat(service().legacyStickerImageUsageCountAtLeast(context, 901L)).isEqualTo(2);
        verify(workspaceService).requirePermission(100L, 9L, WorkspacePermissionEnum.CONTENT_READ);
    }

    @Test
    void legacyStickerImageUsageIsNotQueriedAfterRevocation() {
        when(workspaceService.requirePermission(100L, 9L, WorkspacePermissionEnum.CONTENT_READ))
                .thenThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN));

        assertThatThrownBy(() -> service().legacyStickerImageUsageCountAtLeast(context(), 901L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
        verify(usageRecordMapper, never()).selectList(any());
    }

    @Test
    void legacyStickerPlanUsageIsNotQueriedAfterRevocation() {
        when(workspaceService.requirePermission(100L, 9L, WorkspacePermissionEnum.CONTENT_READ))
                .thenThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN));

        assertThatThrownBy(() -> service().legacyStickerPlanUsageCountAtLeast(context(), 900L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
        verify(usageRecordMapper, never()).selectList(any());
    }

    @Test
    void reserveForCommandCreatesQuotaReservationUsageRecordAndLedger() {
        WorkspaceRequestContext context = context();
        CommandRefDTO command = command(context, "content.generate_article");

        when(quotaReservationMapper.selectOne(any())).thenReturn(null);
        when(quotaWalletMapper.selectOne(any())).thenReturn(null);
        when(quotaWalletMapper.insert(any(TbQuotaWallet.class))).thenAnswer(invocation -> {
            TbQuotaWallet wallet = invocation.getArgument(0);
            wallet.setId(501L);
            return 1;
        });
        when(quotaReservationMapper.insert(any(TbQuotaReservation.class))).thenAnswer(invocation -> {
            TbQuotaReservation reservation = invocation.getArgument(0);
            reservation.setId(601L);
            return 1;
        });
        when(usageRecordMapper.insert(any(TbUsageRecord.class))).thenAnswer(invocation -> {
            TbUsageRecord usageRecord = invocation.getArgument(0);
            usageRecord.setId(701L);
            return 1;
        });

        QuotaReservationRefDTO reservation = service().reserveForCommand(context, command);

        ArgumentCaptor<TbQuotaReservation> reservationCaptor = ArgumentCaptor.forClass(TbQuotaReservation.class);
        verify(quotaReservationMapper).insert(reservationCaptor.capture());
        TbQuotaReservation insertedReservation = reservationCaptor.getValue();
        assertThat(reservation.quotaReservationId()).isEqualTo(insertedReservation.getId());
        assertThat(insertedReservation.getId()).isEqualTo(601L);
        assertThat(insertedReservation.getWorkspaceId()).isEqualTo(context.getWorkspaceId());
        assertThat(insertedReservation.getCommandId()).isEqualTo(command.commandId());
        assertThat(insertedReservation.getWalletId()).isEqualTo(501L);
        assertThat(insertedReservation.getEstimatedUnits()).isEqualByComparingTo(units("120"));
        assertThat(insertedReservation.getReservedUnits()).isEqualByComparingTo(units("120"));
        assertThat(insertedReservation.getExempted()).isFalse();
        assertThat(insertedReservation.getStatus()).isEqualTo("reserved");
        assertThat(insertedReservation.getTraceId()).isEqualTo(command.traceId());

        ArgumentCaptor<TbQuotaWallet> walletUpdateCaptor = ArgumentCaptor.forClass(TbQuotaWallet.class);
        verify(quotaWalletMapper).updateById(walletUpdateCaptor.capture());
        TbQuotaWallet updatedWallet = walletUpdateCaptor.getValue();
        assertThat(updatedWallet.getId()).isEqualTo(501L);
        assertThat(updatedWallet.getReservedUnits()).isEqualByComparingTo(units("120"));

        ArgumentCaptor<TbUsageRecord> usageRecordCaptor = ArgumentCaptor.forClass(TbUsageRecord.class);
        verify(usageRecordMapper).insert(usageRecordCaptor.capture());
        TbUsageRecord usageRecord = usageRecordCaptor.getValue();
        assertThat(usageRecord.getId()).isEqualTo(701L);
        assertThat(usageRecord.getUsageCategory()).isEqualTo("command");
        assertThat(usageRecord.getUsageType()).isEqualTo("quotaEstimate");
        assertThat(usageRecord.getEstimatedCostUnits()).isEqualByComparingTo(units("120"));
        assertThat(usageRecord.getActualCostUnits()).isEqualByComparingTo(units("0"));
        assertThat(usageRecord.getStatus()).isEqualTo("estimated");

        ArgumentCaptor<TbUsageLedger> ledgerCaptor = ArgumentCaptor.forClass(TbUsageLedger.class);
        verify(usageLedgerMapper).insert(ledgerCaptor.capture());
        TbUsageLedger ledger = ledgerCaptor.getValue();
        assertThat(ledger.getCommandId()).isEqualTo(command.commandId());
        assertThat(ledger.getUsageRecordId()).isEqualTo(usageRecord.getId());
        assertThat(ledger.getQuotaReservationId()).isEqualTo(reservation.quotaReservationId());
        assertThat(ledger.getLedgerType()).isEqualTo("reservationHold");
        assertThat(ledger.getAmountUnits()).isEqualByComparingTo(units("120"));
        assertThat(ledger.getBalanceAfterUnits()).isEqualByComparingTo(units("999880"));
        assertThat(ledger.getStatus()).isEqualTo("recorded");
    }

    @Test
    void reserveForAigcReduceAiCommandUsesAigcEstimate() {
        WorkspaceRequestContext context = context();
        CommandRefDTO command = command(context, "content.reduce_ai");

        when(quotaReservationMapper.selectOne(any())).thenReturn(null);
        when(quotaWalletMapper.selectOne(any())).thenReturn(null);
        when(quotaWalletMapper.insert(any(TbQuotaWallet.class))).thenAnswer(invocation -> {
            TbQuotaWallet wallet = invocation.getArgument(0);
            wallet.setId(502L);
            return 1;
        });
        when(quotaReservationMapper.insert(any(TbQuotaReservation.class))).thenAnswer(invocation -> {
            TbQuotaReservation reservation = invocation.getArgument(0);
            reservation.setId(602L);
            return 1;
        });
        when(usageRecordMapper.insert(any(TbUsageRecord.class))).thenAnswer(invocation -> {
            TbUsageRecord usageRecord = invocation.getArgument(0);
            usageRecord.setId(702L);
            return 1;
        });

        service().reserveForCommand(context, command);

        ArgumentCaptor<TbQuotaReservation> reservationCaptor = ArgumentCaptor.forClass(TbQuotaReservation.class);
        verify(quotaReservationMapper).insert(reservationCaptor.capture());
        assertThat(reservationCaptor.getValue().getEstimatedUnits()).isEqualByComparingTo(units("60"));
        assertThat(reservationCaptor.getValue().getReservedUnits()).isEqualByComparingTo(units("60"));

        ArgumentCaptor<TbUsageRecord> usageRecordCaptor = ArgumentCaptor.forClass(TbUsageRecord.class);
        verify(usageRecordMapper).insert(usageRecordCaptor.capture());
        assertThat(usageRecordCaptor.getValue().getEstimatedCostUnits()).isEqualByComparingTo(units("60"));

        ArgumentCaptor<TbUsageLedger> ledgerCaptor = ArgumentCaptor.forClass(TbUsageLedger.class);
        verify(usageLedgerMapper).insert(ledgerCaptor.capture());
        assertThat(ledgerCaptor.getValue().getAmountUnits()).isEqualByComparingTo(units("60"));
    }

    @Test
    void reserveForAgentChatCommandUsesChatEstimate() {
        WorkspaceRequestContext context = context();
        CommandRefDTO command = command(context, "agent.chat");

        when(quotaReservationMapper.selectOne(any())).thenReturn(null);
        when(quotaWalletMapper.selectOne(any())).thenReturn(null);
        when(quotaWalletMapper.insert(any(TbQuotaWallet.class))).thenAnswer(invocation -> {
            TbQuotaWallet wallet = invocation.getArgument(0);
            wallet.setId(503L);
            return 1;
        });
        when(quotaReservationMapper.insert(any(TbQuotaReservation.class))).thenAnswer(invocation -> {
            TbQuotaReservation reservation = invocation.getArgument(0);
            reservation.setId(603L);
            return 1;
        });
        when(usageRecordMapper.insert(any(TbUsageRecord.class))).thenAnswer(invocation -> {
            TbUsageRecord usageRecord = invocation.getArgument(0);
            usageRecord.setId(703L);
            return 1;
        });

        service().reserveForCommand(context, command);

        ArgumentCaptor<TbQuotaReservation> reservationCaptor = ArgumentCaptor.forClass(TbQuotaReservation.class);
        verify(quotaReservationMapper).insert(reservationCaptor.capture());
        assertThat(reservationCaptor.getValue().getEstimatedUnits()).isEqualByComparingTo(units("8"));
        assertThat(reservationCaptor.getValue().getReservedUnits()).isEqualByComparingTo(units("8"));

        ArgumentCaptor<TbUsageRecord> usageRecordCaptor = ArgumentCaptor.forClass(TbUsageRecord.class);
        verify(usageRecordMapper).insert(usageRecordCaptor.capture());
        assertThat(usageRecordCaptor.getValue().getEstimatedCostUnits()).isEqualByComparingTo(units("8"));

        ArgumentCaptor<TbUsageLedger> ledgerCaptor = ArgumentCaptor.forClass(TbUsageLedger.class);
        verify(usageLedgerMapper).insert(ledgerCaptor.capture());
        assertThat(ledgerCaptor.getValue().getAmountUnits()).isEqualByComparingTo(units("8"));
    }

    @Test
    void recordActualUsageWritesUsageRecordAndActualUsageLedger() {
        WorkspaceRequestContext context = context();
        CommandRefDTO command = command(context, "content.generate_sticker_post");
        TbQuotaWallet wallet = existingWallet();
        TbQuotaReservation reservation = existingReservation(command, wallet);
        ObjectNode payload = JSON.objectNode();
        payload.put("contentItemId", 700L);
        payload.put("estimateBasis", "singleStickerImage");

        when(commandReferenceService.findCommandRef(context.getWorkspaceId(), command.commandId())).thenReturn(command);
        when(quotaWalletMapper.selectOne(any())).thenReturn(wallet);
        when(quotaReservationMapper.selectOne(any())).thenReturn(reservation);
        when(quotaWalletMapper.selectById(wallet.getId())).thenReturn(wallet);
        when(usageRecordMapper.insert(any(TbUsageRecord.class))).thenAnswer(invocation -> {
            TbUsageRecord usageRecord = invocation.getArgument(0);
            usageRecord.setId(801L);
            return 1;
        });

        UsageRecordRefDTO usageRecord = service().recordActualUsage(
                context,
                command.commandId(),
                500L,
                "image",
                "stickerImageGeneration",
                "openai",
                "gpt-image",
                "image",
                BigDecimal.ONE,
                units("30"),
                units("30"),
                "sticker.image.generate",
                payload,
                "trace-actual"
        );

        ArgumentCaptor<TbUsageRecord> usageRecordCaptor = ArgumentCaptor.forClass(TbUsageRecord.class);
        verify(usageRecordMapper).insert(usageRecordCaptor.capture());
        TbUsageRecord insertedUsageRecord = usageRecordCaptor.getValue();
        assertThat(usageRecord.usageRecordId()).isEqualTo(insertedUsageRecord.getId());
        assertThat(usageRecord.workspaceId()).isEqualTo(context.getWorkspaceId());
        assertThat(usageRecord.commandId()).isEqualTo(command.commandId());
        assertThat(insertedUsageRecord.getId()).isEqualTo(801L);
        assertThat(insertedUsageRecord.getWorkspaceId()).isEqualTo(context.getWorkspaceId());
        assertThat(insertedUsageRecord.getCommandId()).isEqualTo(command.commandId());
        assertThat(insertedUsageRecord.getJobId()).isEqualTo(500L);
        assertThat(insertedUsageRecord.getUsageCategory()).isEqualTo("image");
        assertThat(insertedUsageRecord.getUsageType()).isEqualTo("stickerImageGeneration");
        assertThat(insertedUsageRecord.getEstimatedCostUnits()).isEqualByComparingTo(units("30"));
        assertThat(insertedUsageRecord.getActualCostUnits()).isEqualByComparingTo(units("30"));
        assertThat(insertedUsageRecord.getPayloadJson()).contains("\"singleStickerImage\"");
        assertThat(insertedUsageRecord.getMetaJson()).contains("\"quotaReservationId\":601");

        ArgumentCaptor<TbQuotaWallet> walletCaptor = ArgumentCaptor.forClass(TbQuotaWallet.class);
        verify(quotaWalletMapper).updateById(walletCaptor.capture());
        TbQuotaWallet updatedWallet = walletCaptor.getValue();
        assertThat(updatedWallet.getReservedUnits()).isEqualByComparingTo(units("50"));
        assertThat(updatedWallet.getConsumedUnits()).isEqualByComparingTo(units("30"));

        ArgumentCaptor<TbQuotaReservation> reservationCaptor = ArgumentCaptor.forClass(TbQuotaReservation.class);
        verify(quotaReservationMapper).updateById(reservationCaptor.capture());
        assertThat(reservationCaptor.getValue().getStatus()).isEqualTo("consumed");

        ArgumentCaptor<TbUsageLedger> ledgerCaptor = ArgumentCaptor.forClass(TbUsageLedger.class);
        verify(usageLedgerMapper).insert(ledgerCaptor.capture());
        TbUsageLedger ledger = ledgerCaptor.getValue();
        assertThat(ledger.getLedgerType()).isEqualTo("actualUsage");
        assertThat(ledger.getUsageRecordId()).isEqualTo(usageRecord.usageRecordId());
        assertThat(ledger.getQuotaReservationId()).isEqualTo(reservation.getId());
        assertThat(ledger.getAmountUnits()).isEqualByComparingTo(units("30"));
        assertThat(ledger.getBalanceAfterUnits()).isEqualByComparingTo(units("999920"));
        assertThat(ledger.getReason()).isEqualTo("stickerImageGeneration");
    }

    private BillingService service() {
        return new BillingService(
                quotaWalletMapper,
                quotaReservationMapper,
                usageRecordMapper,
                usageLedgerMapper,
                commandReferenceService,
                workspaceService
        );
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
                .requestSource("web")
                .activePlatformAccountId(200L)
                .traceId("trace-1")
                .build();
    }

    private CommandRefDTO command(WorkspaceRequestContext context, String commandType) {
        return new CommandRefDTO(
                900L,
                context.getWorkspaceId(),
                context.getOperatorUserId(),
                context.getActivePlatformAccountId(),
                commandType,
                "web",
                "",
                "approved",
                false,
                "normal",
                null,
                "{}",
                0L,
                "{}",
                0L,
                "{}",
                "",
                "",
                context.getTraceId(),
                null,
                null,
                "{}"
        );
    }

    private TbQuotaWallet existingWallet() {
        TbQuotaWallet wallet = new TbQuotaWallet();
        wallet.setId(501L);
        wallet.setWorkspaceId(100L);
        wallet.setWalletType("freeMvp");
        wallet.setCurrency("quotaUnit");
        wallet.setBalanceUnits(units("1000000"));
        wallet.setReservedUnits(units("80"));
        wallet.setConsumedUnits(units("0"));
        wallet.setStatus("active");
        return wallet;
    }

    private TbQuotaReservation existingReservation(CommandRefDTO command, TbQuotaWallet wallet) {
        TbQuotaReservation reservation = new TbQuotaReservation();
        reservation.setId(601L);
        reservation.setWorkspaceId(command.workspaceId());
        reservation.setCommandId(command.commandId());
        reservation.setWalletId(wallet.getId());
        reservation.setEstimatedUnits(units("80"));
        reservation.setReservedUnits(units("80"));
        reservation.setExempted(false);
        reservation.setStatus("reserved");
        reservation.setTraceId(command.traceId());
        return reservation;
    }

    private static BigDecimal units(String value) {
        return new BigDecimal(value).setScale(6);
    }
}
