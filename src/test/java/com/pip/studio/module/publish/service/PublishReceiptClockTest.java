package com.pip.studio.module.publish.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.PublishCommandTypeEnum;
import com.pip.studio.common.enums.PublishManualEvidenceSourceEnum;
import com.pip.studio.common.enums.PublishManualOutcomeEnum;
import com.pip.studio.common.enums.PublishPlanStatusEnum;
import com.pip.studio.common.enums.PublishProviderStatusEnum;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.external.publish.model.dto.PublishProviderStatusEventDTO;
import com.pip.studio.module.publish.entity.TbPublishAttempt;
import com.pip.studio.module.publish.entity.TbPublishPackageVersion;
import com.pip.studio.module.publish.entity.TbPublishPlan;
import com.pip.studio.module.publish.entity.TbPublishPlanTarget;
import com.pip.studio.module.publish.entity.TbPublishReceipt;
import com.pip.studio.module.publish.entity.TbPublishTargetClaim;
import com.pip.studio.module.publish.mapper.TbPublishAttemptMapper;
import com.pip.studio.module.publish.mapper.TbPublishPackageVersionMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanTargetMapper;
import com.pip.studio.module.publish.mapper.TbPublishReceiptMapper;
import com.pip.studio.module.publish.mapper.TbPublishTargetClaimMapper;
import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryResultDTO;
import com.pip.studio.module.publish.model.dto.PublishManualReconciliationSnapshotDTO;
import com.pip.studio.module.publish.model.dto.PublishPlanExecutionSummaryDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 通过真实回执 Owner 写入核对跨时区时间口径，Mapper 只模拟持久化边界。 */
@ExtendWith(MockitoExtension.class)
class PublishReceiptClockTest {
    /** 相同真实时刻的北京时间为 10:00，存储必须为 UTC 02:00。 */
    private static final Instant RECEIVED_AT = Instant.parse("2026-01-01T02:00:00Z");
    private final Clock receiptClock = Clock.fixed(RECEIVED_AT, ZoneId.of("Asia/Shanghai"));
    private final ObjectMapper json = new ObjectMapper();
    private final Map<Long, TbPublishReceipt> storedReceipts = new HashMap<>();
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(100L).operatorUserId(9L).build();
    @Mock private TbPublishPlanMapper plans;
    @Mock private TbPublishPlanTargetMapper targets;
    @Mock private TbPublishPackageVersionMapper versions;
    @Mock private TbPublishTargetClaimMapper claims;
    @Mock private TbPublishAttemptMapper attempts;
    @Mock private TbPublishReceiptMapper receipts;
    @Mock private PublishProtocolExecutionService protocolExecution;
    @Mock private AuditLogService audit;
    @Mock private WorkspaceService workspaces;
    @Mock private CommandService commands;
    @Mock private PublishPlanStatusService planStatuses;
    private TbPublishAttempt attempt;
    private TbPublishPackageVersion version;
    private TbPublishPlanTarget target;
    private TbPublishTargetClaim claim;

    @BeforeAll
    static void initTableInfo() {
        for (var type : List.of(TbPublishAttempt.class, TbPublishReceipt.class)) {
            if (TableInfoHelper.getTableInfo(type) == null)
                TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), type);
        }
    }

    @BeforeEach
    void facts() {
        attempt = new TbPublishAttempt();
        attempt.setId(501L);
        attempt.setWorkspaceId(100L);
        attempt.setPublishPackageId(700L);
        attempt.setPackageVersionId(601L);
        attempt.setPlatformAccountId(200L);
        attempt.setClaimId(901L);
        attempt.setClaimVersion(3L);
        attempt.setAdapterKey("test_review_adapter");
        attempt.setActionType("submit");
        attempt.setExternalRefId("clock-test-ref");
        attempt.setCreateUserId(9L);
        attempt.setUpdateUserId(9L);
        attempt.setDeleted(0);
        version = new TbPublishPackageVersion();
        version.setId(601L);
        version.setWorkspaceId(100L);
        version.setPlanTargetId(401L);
        version.setPublishPackageId(700L);
        version.setPlatformAccountId(200L);
        version.setPlatformKey("test_review");
        version.setAdapterKey("test_review_adapter");
        version.setDeleted(0);
        target = new TbPublishPlanTarget();
        target.setId(401L);
        target.setWorkspaceId(100L);
        target.setPlanId(301L);
        target.setPublishPackageId(700L);
        target.setPlatformAccountId(200L);
        target.setPlatformKey("test_review");
        target.setDeliveryAction("submit");
        target.setClaimId(901L);
        target.setIdentityVersion(1);
        target.setDeleted(0);
        claim = new TbPublishTargetClaim();
        claim.setId(901L);
        claim.setWorkspaceId(100L);
        claim.setOwnerPlanTargetId(401L);
        claim.setPlatformAccountId(200L);
        claim.setPlatformKey("test_review");
        claim.setIdentityVersion(1);
        claim.setClaimVersion(3L);
        claim.setDeleted(0);
        when(attempts.lockById(100L, 501L)).thenReturn(attempt);
        when(versions.selectById(601L)).thenReturn(version);
        when(targets.selectById(401L)).thenReturn(target);
        when(claims.lockById(100L, 901L)).thenReturn(claim);
        when(receipts.selectById(any())).thenAnswer(call -> storedReceipts.get(call.getArgument(0)));
        when(receipts.insert(any(TbPublishReceipt.class))).thenAnswer(call -> {
            TbPublishReceipt row = call.getArgument(0);
            row.setDeleted(0);
            storedReceipts.put(row.getId(), row);
            return 1;
        });
    }

    @Test
    void acceptedAndProviderOwnersWriteComparableUtcReceiptsEvenWithDifferentNonUtcClocks() {
        attempt.setStatus("running");
        claim.setStatus("reserved");
        when(attempts.update(isNull(), any())).thenAnswer(call -> {
            // 模拟 CAS 完成后的持久状态，供下一次平台回执事务重新读取。
            attempt.setStatus("succeeded");
            return 1;
        });
        when(claims.markEffectRecorded(eq(100L), eq(901L), eq(3L), anyLong())).thenAnswer(call -> {
            claim.setStatus("effectRecorded");
            claim.setEvidenceReceiptId(call.getArgument(3));
            return 1;
        });
        var request = new PublishDeliveryRequestDTO(100L, 9L, 301L, 401L, 601L, 200L, 1,
                "test_review", "test_review.article", 1L, 21L, "a".repeat(64), "article", null,
                "test_review_adapter", "submit", null, "{}", "{}", "clock-test");
        var owner = new PublishAttemptOwnerService(plans, targets, versions, claims, attempts, receipts,
                json, protocolExecution, receiptClock);
        assertThat(owner.finish(new PublishAttemptOwnerService.AttemptContext(attempt, request),
                new PublishDeliveryResultDTO(true, false, "submit", "已受理", "clock-test-ref", "{}"))).isTrue();
        var accepted = storedReceipts.get(claim.getEvidenceReceiptId());
        assertThat(accepted.getReceiptType()).isEqualTo("accepted");
        assertThat(accepted.getReceivedTime()).isEqualTo(LocalDateTime.of(2026, 1, 1, 2, 0));
        when(receipts.selectList(any())).thenReturn(List.of());
        var providerClock = Clock.fixed(RECEIVED_AT.plusSeconds(60), ZoneId.of("America/Los_Angeles"));
        var provider = new PublishProviderStatusService(attempts, versions, targets, claims, receipts, audit, providerClock);
        var result = provider.recordVerified(new PublishProviderStatusEventDTO(100L, 501L, 200L,
                "test_review", "test_review_adapter", "clock-test-ref", "clock-event", 1L,
                PublishProviderStatusEnum.PUBLIC, LocalDateTime.of(2026, 1, 1, 2, 1), "callback"));
        var published = storedReceipts.get(result.receiptId());
        assertThat(published.getReceivedTime()).isEqualTo(LocalDateTime.of(2026, 1, 1, 2, 1));
        assertThat(published.getReceivedTime()).isAfter(accepted.getReceivedTime());
        assertThat(result.current()).isTrue();
        assertThat(result.status()).isEqualTo("public");
    }

    @Test
    void confirmedManualOwnerWritesUtcReceiptWithoutChangingUnknownAttemptOrClaimMeaning() throws Exception {
        attempt.setStatus("unknown");
        attempt.setCommandId(1100L);
        attempt.setJobId(1200L);
        claim.setStatus("unknown");
        claim.setEvidenceReceiptId(800L);
        var observation = new TbPublishReceipt();
        observation.setId(800L);
        observation.setWorkspaceId(100L);
        observation.setPublishAttemptId(501L);
        observation.setPublishPackageId(700L);
        observation.setPlatformAccountId(200L);
        observation.setPlatformKey("test_review");
        observation.setStatus("unknown");
        observation.setDeleted(0);
        storedReceipts.put(800L, observation);
        var plan = new TbPublishPlan();
        plan.setId(301L);
        plan.setWorkspaceId(100L);
        plan.setCreateUserId(9L);
        plan.setDeleted(0);
        when(attempts.selectById(501L)).thenReturn(attempt);
        when(plans.lockById(100L, 301L)).thenReturn(plan);
        when(targets.lockById(100L, 301L, 401L)).thenReturn(target);
        when(versions.lockByTarget(100L, 401L, 601L)).thenReturn(version);
        var snapshot = new PublishManualReconciliationSnapshotDTO(301L, 401L, 501L, 901L, 3L, 200L,
                "test_review", PublishManualOutcomeEnum.EFFECT_CONFIRMED,
                PublishManualEvidenceSourceEnum.PLATFORM_CONSOLE, "synthetic-manual-check", "已人工核对");
        var now = LocalDateTime.now();
        var command = new CommandRefDTO(1101L, 100L, 9L, 200L, PublishCommandTypeEnum.MANUAL_RECONCILE.getValue(), "ui",
                "manual-clock-test", CommandService.STATUS_APPROVED, true, "high", now,
                json.writeValueAsString(snapshot), null, "{}", null, null, null, null, null, now, now, "{}");
        when(commands.requireCommandRef(100L, 1101L)).thenReturn(command);
        when(claims.reconcileUnknown(eq(100L), eq(901L), eq(3L), eq("effectRecorded"), anyLong(), eq(9L)))
                .thenReturn(1);
        when(planStatuses.refreshAfterReconciliation(100L, 301L, 9L, 9L))
                .thenReturn(new PublishPlanExecutionSummaryDTO(100L, 301L, 1L,
                        PublishPlanStatusEnum.COMPLETED, 1, 1, 0, 0, 0, 0));
        var owner = new PublishManualReconciliationService(workspaces, commands, attempts, versions,
                targets, plans, claims, receipts, planStatuses, audit, json, receiptClock);
        var result = owner.execute(context, 1101L);
        var manual = storedReceipts.get(Long.valueOf(result.receiptId()));
        assertThat(manual.getReceiptType()).isEqualTo("manualReconciliation");
        assertThat(manual.getReceivedTime()).isEqualTo(LocalDateTime.of(2026, 1, 1, 2, 0));
        assertThat(manual.getStatus()).isEqualTo("effectConfirmed");
        assertThat(result.providerVerified()).isFalse();
        assertThat(attempt.getStatus()).isEqualTo("unknown");
        verify(attempts, never()).update(any(), any());
    }
}
