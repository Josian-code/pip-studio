package com.pip.studio.module.publish.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.pip.studio.common.enums.PublishCommandTypeEnum;
import com.pip.studio.common.enums.PublishJobTypeEnum;
import com.pip.studio.common.enums.PublishTargetClaimStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleTestGrantDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO;
import com.pip.studio.module.account.service.PlatformRuleService;
import com.pip.studio.module.account.service.PlatformRuleTestGrantService;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.publish.entity.*;
import com.pip.studio.module.publish.mapper.*;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 按真实确认命令和 Job 结构回查。外部受理与本地交接须有各自的证据。 */
class PublishDeliveryEvidenceQueryServiceTest {
    private final PlatformRuleService rules = mock(PlatformRuleService.class);
    private final PlatformRuleTestGrantService grants = mock(PlatformRuleTestGrantService.class);
    private final CommandService commands = mock(CommandService.class);
    private final JobService jobs = mock(JobService.class);
    private final TbPublishAttemptMapper attempts = mock(TbPublishAttemptMapper.class);
    private final TbPublishReceiptMapper receipts = mock(TbPublishReceiptMapper.class);
    private final TbPublishPackageVersionMapper versions = mock(TbPublishPackageVersionMapper.class);
    private final TbPublishPlanTargetMapper targets = mock(TbPublishPlanTargetMapper.class);
    private final TbPublishPlanMapper plans = mock(TbPublishPlanMapper.class);
    private final TbPublishTargetClaimMapper claims = mock(TbPublishTargetClaimMapper.class);
    private final PublishDeliveryEvidenceQueryService service = new PublishDeliveryEvidenceQueryService(
            mock(AdminPermissionService.class), mock(WorkspaceService.class), rules, grants,
            commands, jobs, attempts, receipts, versions, targets, plans, claims);
    private final CurrentUserIdentity actor = new CurrentUserIdentity(2L, null, null);
    private final LocalDateTime checked = LocalDateTime.of(2026, 12, 20, 5, 0);
    private final String ruleHash = "d".repeat(64);
    private final TbPublishAttempt attempt = new TbPublishAttempt();
    private final TbPublishReceipt receipt = new TbPublishReceipt();
    private final TbPublishPackageVersion version = new TbPublishPackageVersion();

    private void fixture(String platform, String action, String adapter, String status) {
        var scene = platform + ".image." + action;
        var digest = DigestUtil.sha256Hex("{}\n{}");
        attempt.setId(3L);
        attempt.setWorkspaceId(1L);
        attempt.setDeleted(0);
        attempt.setCreateUserId(2L);
        attempt.setStatus(status);
        attempt.setActionType(action);
        attempt.setAdapterKey(adapter);
        attempt.setAdapterVersion(1);
        attempt.setPackageVersionId(4L);
        attempt.setPublishPackageId(5L);
        attempt.setPlatformAccountId(6L);
        attempt.setTestGrantId(7L);
        attempt.setClaimId(8L);
        attempt.setClaimVersion(1L);
        attempt.setCommandId(9L);
        attempt.setJobId(10L);
        attempt.setStartedTime(checked.minusSeconds(3));
        attempt.setFinishedTime(checked.plusSeconds(1));
        when(attempts.selectById(3L)).thenReturn(attempt);
        version.setId(4L);
        version.setDeleted(0);
        version.setWorkspaceId(1L);
        version.setPlanTargetId(11L);
        version.setPlatformAccountId(6L);
        version.setPublishPackageId(5L);
        version.setPlatformKey(platform);
        version.setSceneKey(scene);
        version.setSceneVersion(0L);
        version.setRuleBundleId(12L);
        version.setRuleVersionNo(1);
        version.setRuleHash(ruleHash);
        version.setAdapterKey(adapter);
        version.setTestGrantId(7L);
        version.setPayloadJson("{}");
        version.setMediaManifestJson("{}");
        version.setPayloadHash(digest);
        when(versions.selectById(4L)).thenReturn(version);
        var target = new TbPublishPlanTarget();
        target.setId(11L);
        target.setDeleted(0);
        target.setWorkspaceId(1L);
        target.setPlanId(13L);
        target.setClaimId(8L);
        target.setPlatformAccountId(6L);
        target.setPublishPackageId(5L);
        target.setTestGrantId(7L);
        target.setSceneKey(scene);
        target.setSceneVersion(0L);
        target.setPlatformKey(platform);
        target.setDeliveryAction(action);
        when(targets.selectById(11L)).thenReturn(target);
        var plan = new TbPublishPlan();
        plan.setId(13L);
        plan.setWorkspaceId(1L);
        plan.setCreateUserId(2L);
        plan.setDistributionIdentity(22L);
        plan.setDeleted(0);
        when(plans.selectById(13L)).thenReturn(plan);
        var claim = new TbPublishTargetClaim();
        claim.setId(8L);
        claim.setDeleted(0);
        claim.setWorkspaceId(1L);
        claim.setOwnerPlanTargetId(11L);
        claim.setClaimVersion(1L);
        claim.setPlatformAccountId(6L);
        claim.setDistributionIdentity(22L);
        claim.setPlatformKey(platform);
        claim.setEvidenceReceiptId(14L);
        claim.setStatus("succeeded".equals(status) ? PublishTargetClaimStatusEnum.EFFECT_RECORDED.getValue() : "unknown");
        when(claims.findById(1L, 8L)).thenReturn(claim);
        receipt.setId(14L);
        receipt.setDeleted(0);
        receipt.setCreateUserId(2L);
        receipt.setWorkspaceId(1L);
        receipt.setPublishAttemptId(3L);
        receipt.setPlatformKey(platform);
        receipt.setPlatformAccountId(6L);
        receipt.setPublishPackageId(5L);
        receipt.setStatus(status);
        receipt.setReceivedTime(checked.plusSeconds(2));
        when(receipts.selectById(14L)).thenReturn(receipt);
        var spec = new PlatformRuleSpecDTO(1, adapter, 1, 1, "test", List.of(), null, List.of(),
                List.of(), "professional-clean", 1);
        when(rules.rule(12L)).thenReturn(new PlatformSceneRuleRefDTO(12L, scene, 1, 0L, "draft", ruleHash, spec));
        var command = mock(CommandRefDTO.class);
        when(command.workspaceId()).thenReturn(1L);
        when(command.commandId()).thenReturn(9L);
        when(command.operatorUserId()).thenReturn(2L);
        when(command.commandType()).thenReturn(PublishCommandTypeEnum.PLAN_EXECUTE.getValue());
        when(command.requiresConfirmation()).thenReturn(true);
        when(command.confirmedTime()).thenReturn(checked.minusMinutes(1));
        when(command.requestJson()).thenReturn("""
                {"planId":13,"targets":[{"targetId":11,"packageVersionId":4,"testGrantId":7,
                 "payloadHash":"%s","platformKey":"%s"}]}
                """.formatted(digest, platform));
        when(commands.requireCommandRef(1L, 9L)).thenReturn(command);
        var job = mock(JobRefDTO.class);
        when(job.workspaceId()).thenReturn(1L);
        when(job.userId()).thenReturn(2L);
        when(job.commandId()).thenReturn(9L);
        when(job.jobId()).thenReturn(10L);
        when(job.accountId()).thenReturn(6L);
        when(job.type()).thenReturn(PublishJobTypeEnum.PLAN_TARGET_DELIVER.getValue());
        when(job.inputJson()).thenReturn("""
                {"planId":13,"planTargetId":11,"packageVersionId":4,"claimId":8,"claimVersion":1,"testGrantId":7,
                 "payloadHash":"%s","platformKey":"%s","adapterKey":"%s","actionType":"%s"}
                """.formatted(digest, platform, adapter, action));
        when(jobs.findJobRef(10L)).thenReturn(job);
    }

    @Test
    void handoffRequiresReadyArtifactAndExplicitUnverifiedReport() {
        fixture("douyin", "handoff", "gallery_handoff_adapter", "succeeded");
        receipt.setReceiptType("handedOff");
        receipt.setMetaJson("""
                {"source":"userReported","providerVerified":false,"readyReceiptId":"15","handoffCheckedAtUtc":"%s"}
                """.formatted(checked));
        var ready = new TbPublishReceipt();
        ready.setId(15L);
        ready.setDeleted(0);
        ready.setWorkspaceId(1L);
        ready.setPlatformKey("douyin");
        ready.setPlatformAccountId(6L);
        ready.setPublishPackageId(5L);
        ready.setPublishAttemptId(3L);
        ready.setStatus("succeeded");
        ready.setReceiptType("handoffReady");
        ready.setReceiptJson("""
                {"providerVerified":false,"artifactId":"18","artifactHash":"%s"}
                """.formatted("a".repeat(64)));
        when(receipts.selectById(15L)).thenReturn(ready);
        var result = service.inspectHandoff(actor, 1L, 3L, 12L, ruleHash);
        assertNull(result.testGrantEffectCheckedAtUtc());
        assertEquals(checked, result.grantCheckedAtUtc());
        assertEquals("handedOff", result.receiptType());
        ready.setPublishAttemptId(88L);
        assertThrows(BusinessException.class, () -> service.inspectHandoff(actor, 1L, 3L, 12L, ruleHash));
        ready.setPublishAttemptId(3L);
        receipt.setMetaJson(receipt.getMetaJson().replace("false", "true"));
        assertThrows(BusinessException.class, () -> service.inspectHandoff(actor, 1L, 3L, 12L, ruleHash));
    }

    @Test
    void acceptedChannelMessageRequiresProviderIdAndGrantCheck() {
        fixture("telegram", "submit", "telegram_gallery_adapter", "succeeded");
        receipt.setReceiptType("accepted");
        attempt.setTestGrantEffectCheckedAtUtc(checked);
        assertThrows(BusinessException.class, () -> service.inspectSubmission(actor, 1L, 3L, 12L, ruleHash));
        attempt.setExternalRefId("901");
        receipt.setExternalRefId("901");
        var result = service.inspectSubmission(actor, 1L, 3L, 12L, ruleHash);
        assertEquals(checked, result.grantCheckedAtUtc());
        assertNull(result.handoffCheckedAtUtc());
        assertEquals("accepted", result.receiptType());
        attempt.setTestGrantEffectCheckedAtUtc(null);
        assertThrows(BusinessException.class, () -> service.inspectSubmission(actor, 1L, 3L, 12L, ruleHash));
    }

    @Test
    void unknownPostChecksGrantCasSeparatelyFromBusinessVersion() {
        fixture("telegram", "submit", "telegram_gallery_adapter", "unknown");
        receipt.setReceiptType("deliveryObservation");
        when(receipts.selectList(any())).thenReturn(List.of(receipt));
        attempt.setTestGrantEffectCheckedAtUtc(checked);
        var grant = mock(PlatformRuleTestGrantDTO.class);
        when(grant.platformAccountId()).thenReturn(6L);
        when(grant.operatorUserId()).thenReturn(2L);
        when(grant.platformKey()).thenReturn("telegram");
        when(grant.sceneKey()).thenReturn("telegram.image.submit");
        when(grant.sceneVersion()).thenReturn(0L);
        when(grant.ruleBundleId()).thenReturn(12L);
        when(grant.ruleVersion()).thenReturn(0L);
        when(grant.ruleHash()).thenReturn(ruleHash);
        when(grant.adapterKey()).thenReturn("telegram_gallery_adapter");
        when(grant.deliveryAction()).thenReturn("submit");
        when(grant.validUntil()).thenReturn(checked.plusMinutes(1));
        when(grants.historicalReference(actor, 1L, 7L)).thenReturn(grant);
        var result = service.inspectNonSuccess(actor, 1L, 3L, 12L, ruleHash);
        assertEquals("unknown", result.attemptStatus());
        assertEquals(14L, result.observationReceiptId());
        when(grant.ruleVersion()).thenReturn(1L);
        assertThrows(BusinessException.class, () -> service.inspectNonSuccess(actor, 1L, 3L, 12L, ruleHash));
        when(grant.ruleVersion()).thenReturn(0L);
        version.setRuleVersionNo(2);
        assertThrows(BusinessException.class, () -> service.inspectNonSuccess(actor, 1L, 3L, 12L, ruleHash));
    }
}
