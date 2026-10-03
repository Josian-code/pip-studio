package com.pip.studio.module.publish.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.PublishCommandTypeEnum;
import com.pip.studio.common.enums.PublishJobTypeEnum;
import com.pip.studio.common.enums.PublishPlanStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.service.PlatformAccountIdentityService;
import com.pip.studio.module.account.service.PlatformRuleSelectionService;
import com.pip.studio.module.account.service.PlatformRuleService;
import com.pip.studio.module.account.service.PlatformRuleTestGrantService;
import com.pip.studio.module.account.service.SocialPlatformCatalogService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.dto.PublishTargetJobSummaryDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.publish.entity.TbPublishPackageVersion;
import com.pip.studio.module.publish.entity.TbPublishPlan;
import com.pip.studio.module.publish.entity.TbPublishPlanTarget;
import com.pip.studio.module.publish.mapper.TbPublishPackageMapper;
import com.pip.studio.module.publish.mapper.TbPublishPackageVersionMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanMapper;
import com.pip.studio.module.publish.mapper.TbPublishPlanTargetMapper;
import com.pip.studio.module.publish.mapper.TbPublishTargetClaimMapper;
import com.pip.studio.module.publish.model.form.PublishPlanConfirmForm;
import com.pip.studio.module.publish.model.dto.PublishPlanDTO;
import com.pip.studio.module.publish.model.dto.PublishTargetResultRowDTO;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutorRegistry;
import com.pip.studio.module.account.service.PlatformSceneResourceQueryService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** 调用真实确认Owner的定向资产；不替代原Owner IT的数据库/并发/供应商证明。 */
class PublishPlanConfirmationReplayTest {
    private static final String KEY = "11111111-2222-3333-4444-555555555555";
    private final ObjectMapper mapper = new ObjectMapper();
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(1L).operatorUserId(2L).build();
    private final WorkspaceService workspaces = mock(WorkspaceService.class);
    private final PublishProtocolExecutionService protocol = mock(PublishProtocolExecutionService.class);
    private final TbPublishPlanMapper plans = mock(TbPublishPlanMapper.class);
    private final TbPublishPlanTargetMapper targets = mock(TbPublishPlanTargetMapper.class);
    private final TbPublishPackageVersionMapper versions = mock(TbPublishPackageVersionMapper.class);
    private final TbPublishPackageMapper packages = mock(TbPublishPackageMapper.class);
    private final TbPublishTargetClaimMapper claims = mock(TbPublishTargetClaimMapper.class);
    private final LegacyPublishDistributionGuardService legacyGuard = mock(LegacyPublishDistributionGuardService.class);
    private final CommandService commands = mock(CommandService.class);
    private final JobService jobs = mock(JobService.class);
    private final PlatformAccountIdentityService identities = mock(PlatformAccountIdentityService.class);
    private final SocialPlatformCatalogService catalog = mock(SocialPlatformCatalogService.class);
    private final PlatformRuleService rules = mock(PlatformRuleService.class);
    private final PlatformRuleSelectionService selection = mock(PlatformRuleSelectionService.class);
    private final PlatformRuleTestGrantService grants = mock(PlatformRuleTestGrantService.class);
    private final PublishAdapterRegistry adapters = mock(PublishAdapterRegistry.class);
    private final PublishDeliveryExecutorRegistry executors = mock(PublishDeliveryExecutorRegistry.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private ValidatorFactory validation;
    private PublishPlanConfirmationService service;
    private TbPublishPlan plan;
    private PublishPlanConfirmForm form;
    private ObjectNode original;
    private final List<TbPublishPlanTarget> targetRows = new ArrayList<>();
    private final List<TbPublishPackageVersion> versionRows = new ArrayList<>();
    private final List<ObjectNode> jobInputs = new ArrayList<>();

    @BeforeEach
    void setup() throws Exception {
        validation = Validation.buildDefaultValidatorFactory();
        service = new PublishPlanConfirmationService(workspaces, protocol, plans, targets, versions, packages, claims,
                legacyGuard, commands, jobs, identities, catalog, rules, selection, grants, adapters, executors,
                mock(PublishAdapterRuntimeStatusService.class), mock(PlatformSceneResourceQueryService.class), audit,
                mock(IdentifierGenerator.class), validation.getValidator(), mapper);
        plan = new TbPublishPlan();
        plan.setId(10L);
        plan.setWorkspaceId(1L);
        plan.setCreateUserId(2L);
        plan.setDeleted(0);
        plan.setVersion(8L);
        plan.setStatus("running");
        plan.setContentBodyId(70L);
        plan.setBodyHash("b".repeat(64));
        plan.setDistributionIdentity(9223372036854775807L);
        plan.setTargetCount(2);
        when(plans.lockById(1L, 10L)).thenReturn(plan);
        var confirmedTargets = new ArrayList<PublishPlanConfirmForm.Target>();
        for (int i = 0; i < 2; i++) {
            var target = new TbPublishPlanTarget();
            target.setId(20L + i);
            target.setWorkspaceId(1L);
            target.setPlanId(10L);
            target.setVersion(9L);
            target.setPlatformAccountId(30L + i);
            target.setPublishPackageId(40L + i);
            target.setClaimId(50L + i);
            target.setTestGrantId(60L + i);
            target.setPlatformKey("echo_" + i);
            target.setSceneKey("echo_" + i + ".image");
            target.setDeliveryAction("saveDraft");
            targetRows.add(target);
            when(targets.lockById(1L, 10L, target.getId())).thenReturn(target);
            var version = new TbPublishPackageVersion();
            version.setId(100L + i);
            version.setWorkspaceId(1L);
            version.setDeleted(0);
            version.setPublishPackageId(target.getPublishPackageId());
            version.setPlanTargetId(target.getId());
            version.setContentBodyId(plan.getContentBodyId());
            version.setPlatformAccountId(target.getPlatformAccountId());
            version.setPlatformKey(target.getPlatformKey());
            version.setSceneKey(target.getSceneKey());
            version.setTestGrantId(target.getTestGrantId());
            version.setAdapterKey("echo_adapter");
            version.setPayloadJson("{\"title\":\"original\"}");
            version.setMediaManifestJson("[]");
            version.setPayloadHash(DigestUtil.sha256Hex(version.getPayloadJson() + "\n" + version.getMediaManifestJson()));
            version.setExecutionContractHash("e".repeat(64));
            versionRows.add(version);
            when(versions.lockByTarget(1L, target.getId(), version.getId())).thenReturn(version);
            confirmedTargets.add(new PublishPlanConfirmForm.Target(target.getId(), 2L, version.getId(),
                    version.getPayloadHash(), target.getTestGrantId(), version.getExecutionContractHash()));
            var input = mapper.createObjectNode().put("planId", 10L).put("planTargetId", target.getId())
                    .put("packageVersionId", version.getId()).put("claimId", target.getClaimId()).put("claimVersion", 1L)
                    .put("payloadHash", version.getPayloadHash()).put("platformKey", target.getPlatformKey())
                    .put("adapterKey", version.getAdapterKey()).put("actionType", target.getDeliveryAction())
                    .put("testGrantId", target.getTestGrantId()).put("executionContractHash", version.getExecutionContractHash());
            jobInputs.add(input);
            when(jobs.findConfirmedPublishJobRef(eq(context), eq(80L), eq(jobKey(i))))
                    .thenAnswer(call -> job(iForKey(call.getArgument(2)), "failed"));
        }
        form = new PublishPlanConfirmForm(1L, 10L, 1L, KEY, confirmedTargets);
        original = mapper.createObjectNode().put("planId", 10L).put("bodyHash", plan.getBodyHash())
                .put("distributionIdentity", plan.getDistributionIdentity()).put("confirmationScopeHash", scope(form));
        var array = original.putArray("targets");
        for (int i = 0; i < targetRows.size(); i++) {
            var target = targetRows.get(i);
            var version = versionRows.get(i);
            array.addObject().put("targetId", target.getId()).put("packageVersionId", version.getId())
                    .put("platformKey", target.getPlatformKey()).put("payloadHash", version.getPayloadHash())
                    .put("testGrantId", version.getTestGrantId()).put("executionContractHash", version.getExecutionContractHash());
        }
        when(commands.findConfirmedActionRequest(context, PublishCommandTypeEnum.PLAN_EXECUTE.getValue(), KEY))
                .thenAnswer(call -> command(original.toString(), 1L, 2L));
    }

    @AfterEach
    void close() {
        validation.close();
        verifyNoInteractions(packages, claims, legacyGuard, identities, catalog, rules, selection, grants, adapters, executors, audit);
        verify(plans, never()).updateById(any(TbPublishPlan.class));
        verify(commands, never()).createConfirmedPublishCommandRef(any(), any());
        verify(jobs, never()).createConfirmedPublishJobRef(any(), any());
        verify(targets, never()).attachClaim(any(), any(), any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"running", "partial", "completed", "needsAttention"})
    void originalConfirmationReturnsOriginalJobsWithoutCurrentEligibilityOrWrites(String status) {
        plan.setStatus(status);
        var result = service.confirm(context, form);
        assertThat(result.commandId()).isEqualTo("80");
        assertThat(result.jobs()).extracting(value -> value.jobId()).containsExactly("90", "91");
        assertThat(result.planStatus()).isEqualTo(status);
        verify(protocol, times(2)).read(any());
        verify(protocol, never()).requireCurrent(any(), any(), any(), any(), anyInt(), any());
    }

    @Test
    void targetOrderDoesNotChangeOriginalScopeAndCurrentCasIsNotUsedForReplay() {
        var reordered = new PublishPlanConfirmForm(1L, 10L, 1L, KEY,
                List.of(form.targets().get(1), form.targets().get(0)));
        assertThat(service.confirm(context, reordered).jobs()).hasSize(2);
        assertThat(plan.getVersion()).isEqualTo(8L);
        assertThat(targetRows.getFirst().getVersion()).isEqualTo(9L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"planCas", "targetCas", "package", "payload", "grant", "execution", "target", "missing", "duplicate"})
    void originalKeyRejectsEveryChangedConfirmationInput(String field) {
        var value = form.targets().getFirst();
        var changed = new PublishPlanConfirmForm.Target("target".equals(field) ? 999L : value.targetId(),
                "targetCas".equals(field) ? 999L : value.expectedTargetVersion(),
                "package".equals(field) ? 999L : value.packageVersionId(),
                "payload".equals(field) ? "a".repeat(64) : value.expectedPayloadHash(),
                "grant".equals(field) ? 999L : value.expectedTestGrantId(),
                "execution".equals(field) ? "a".repeat(64) : value.expectedExecutionContractHash());
        var selected = "missing".equals(field) ? List.of(changed)
                : List.of(changed, "duplicate".equals(field) ? changed : form.targets().get(1));
        var request = new PublishPlanConfirmForm(1L, 10L, "planCas".equals(field) ? 999L : 1L, KEY, selected);
        assertThatThrownBy(() -> service.confirm(context, request)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(jobs, protocol);
    }

    @Test
    void revokedWritePermissionRejectsReplayBeforeLookingUpAnyFact() {
        doThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN)).when(workspaces)
                .requirePermission(1L, 2L, WorkspacePermissionEnum.PUBLISH_WRITE);
        assertThatThrownBy(() -> service.confirm(context, form)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(plans, commands, targets, versions, jobs, protocol);
    }

    @Test
    void wrongWorkspaceAndOperatorNeverReadOriginalJobs() {
        assertThatThrownBy(() -> service.confirm(context.toBuilder().workspaceId(3L).build(), form))
                .isInstanceOf(BusinessException.class);
        var other = context.toBuilder().operatorUserId(4L).build();
        assertThatThrownBy(() -> service.confirm(other, form)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(commands, jobs, protocol);
    }

    @ParameterizedTest
    @ValueSource(strings = {"scope", "commandWorkspace", "commandOperator", "missingJob", "jobTarget", "jobClaim", "jobExecution",
            "jobTrailing", "commandTrailing", "payloadBytes", "packageTarget", "packageScene", "targetGrant"})
    void corruptOriginalReferenceNeverRebuildsOrExecutes(String field) {
        switch (field) {
            case "scope" -> original.remove("confirmationScopeHash");
            case "commandWorkspace", "commandOperator" -> when(commands.findConfirmedActionRequest(context,
                    PublishCommandTypeEnum.PLAN_EXECUTE.getValue(), KEY)).thenReturn(command(original.toString(),
                    "commandWorkspace".equals(field) ? 3L : 1L, "commandOperator".equals(field) ? 4L : 2L));
            case "missingJob" -> when(jobs.findConfirmedPublishJobRef(context, 80L, jobKey(0))).thenReturn(null);
            case "jobTarget" -> jobInputs.getFirst().put("planTargetId", 999L);
            case "jobClaim" -> jobInputs.getFirst().put("claimId", 999L);
            case "jobExecution" -> jobInputs.getFirst().put("executionContractHash", "a".repeat(64));
            case "jobTrailing" -> when(jobs.findConfirmedPublishJobRef(context, 80L, jobKey(0)))
                    .thenReturn(new JobRefDTO(90L, 1L, 80L, 2L, 30L, jobInputs.getFirst() + " null"));
            case "commandTrailing" -> when(commands.findConfirmedActionRequest(context, PublishCommandTypeEnum.PLAN_EXECUTE.getValue(), KEY))
                    .thenReturn(command(original + " {}", 1L, 2L));
            case "payloadBytes" -> versionRows.getFirst().setPayloadJson("{}");
            case "packageTarget" -> versionRows.getFirst().setPlanTargetId(999L);
            case "packageScene" -> versionRows.getFirst().setSceneKey("another.scene");
            case "targetGrant" -> targetRows.getFirst().setTestGrantId(999L);
            default -> throw new AssertionError(field);
        }
        String before = original.toString();
        assertThatThrownBy(() -> service.confirm(context, form)).isInstanceOf(BusinessException.class);
        assertThat(original.toString()).isEqualTo(before);
    }

    @Test
    void historicalCommandWithoutScopeKeepsOriginalResultReadableButCannotReplayPost() {
        original.remove("confirmationScopeHash");
        String historicalJson = original.toString();
        String historicalHash = DigestUtil.sha256Hex(historicalJson);
        assertThatThrownBy(() -> service.confirm(context, form)).isInstanceOf(BusinessException.class);
        var planReader = mock(PublishPlanService.class);
        var targetFacts = targetRows.stream().map(value -> new PublishPlanDTO.Target(value.getId(), value.getVersion(),
                value.getPlatformKey(), value.getPlatformKey(), value.getPlatformAccountId(), "测试账号", 1,
                value.getSceneKey(), 1L, "serverApi", "saveDraft",
                value.getTestGrantId(), value.getPublishPackageId(), null)).toList();
        when(planReader.detail(context, 10L)).thenReturn(new PublishPlanDTO(10L, 1L, "original", 8L, 71L, 70L,
                plan.getBodyHash(), plan.getDistributionIdentity(), PublishPlanStatusEnum.NEEDS_ATTENTION, targetFacts));
        var rows = new ArrayList<PublishTargetResultRowDTO>();
        var summaries = new ArrayList<PublishTargetJobSummaryDTO>();
        for (int i = 0; i < targetRows.size(); i++) {
            var target = targetRows.get(i);
            var row = new PublishTargetResultRowDTO();
            row.setTargetId(target.getId());
            row.setAccountId(target.getPlatformAccountId());
            row.setPlatformKey(target.getPlatformKey());
            row.setSceneKey(target.getSceneKey());
            row.setDeliveryAction(target.getDeliveryAction());
            row.setPackageVersionId(versionRows.get(i).getId());
            row.setClaimStatus("released");
            row.setAttemptId(200L + i);
            rows.add(row);
            summaries.add(new PublishTargetJobSummaryDTO(90L + i, target.getPlatformAccountId(), 80L, jobKey(i), "failed"));
        }
        when(targets.selectResultRows(1L, 10L, 3)).thenReturn(rows);
        when(jobs.publishTargetResults(context, List.of(jobKey(0), jobKey(1)))).thenReturn(summaries);
        var reader = new PublishPlanResultService(workspaces, planReader, targets, jobs);
        var result = reader.result(context, 10L);
        assertThat(result.targets()).extracting(value -> value.jobId()).containsExactly("90", "91");
        assertThat(result.targets()).extracting(value -> value.attemptId()).containsExactly("200", "201");
        assertThat(DigestUtil.sha256Hex(original.toString())).isEqualTo(historicalHash);
        verify(workspaces).requirePermission(1L, 2L, WorkspacePermissionEnum.PUBLISH_READ);
        verifyNoInteractions(protocol);
    }

    private String scope(PublishPlanConfirmForm request) throws Exception {
        var scope = mapper.createObjectNode().put("workspaceId", request.workspaceId()).put("planId", request.planId())
                .put("expectedPlanVersion", request.expectedPlanVersion());
        scope.set("targets", mapper.valueToTree(request.targets().stream()
                .sorted(Comparator.comparing(PublishPlanConfirmForm.Target::targetId)).toList()));
        return DigestUtil.sha256Hex(mapper.writeValueAsString(scope));
    }

    private CommandRefDTO command(String json, Long workspaceId, Long operatorId) {
        return new CommandRefDTO(80L, workspaceId, operatorId, 30L, PublishCommandTypeEnum.PLAN_EXECUTE.getValue(),
                "web", KEY, "running", true, "high", null, json, null, "{}", null, "{}", null, null, null, null, null, "{}");
    }

    private String jobKey(int index) {
        return PublishJobTypeEnum.targetJobKey(10L, targetRows.get(index).getId(), versionRows.get(index).getId());
    }

    private int iForKey(String key) { return jobKey(0).equals(key) ? 0 : 1; }

    private JobRefDTO job(int index, String status) {
        return new JobRefDTO(90L + index, 1L, 80L, null, jobKey(index), "", 2L, targetRows.get(index).getPlatformAccountId(),
                null, PublishJobTypeEnum.PLAN_TARGET_DELIVER.getValue(), status, jobInputs.get(index).toString(), "{}", "", 1, 1,
                60, false, null, null, null, null, null, null);
    }
}
