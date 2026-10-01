package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.PipStudioApplication;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.ContentImageEditOperationEnum;
import com.pip.studio.common.enums.ContentJobTypeEnum;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationEntryEnum;
import com.pip.studio.common.enums.CreationMethodEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.common.enums.JobCompletionStatusEnum;
import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.common.enums.QuotaStepStatusEnum;
import com.pip.studio.common.enums.QuotaBudgetStatusEnum;
import com.pip.studio.module.ai.model.dto.ManagedImageStepInputDTO;
import com.pip.studio.module.ai.service.ManagedImageModelInvocationService;
import com.pip.studio.module.ai.service.ManagedImageStepQuoteService;
import com.pip.studio.module.billing.entity.TbQuotaWallet;
import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.billing.mapper.TbQuotaWalletMapper;
import com.pip.studio.module.billing.model.dto.QuotaImagePolicyRefDTO;
import com.pip.studio.module.billing.model.dto.QuotaImageReceiptDTO;
import com.pip.studio.module.billing.model.dto.QuotaStepPrepareDTO;
import com.pip.studio.module.billing.model.dto.QuotaStepSettlementDTO;
import com.pip.studio.module.billing.model.dto.QuotaStepSnapshotDTO;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.content.mapper.TbContentImageEditCandidateMapper;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditFrozenInputDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditInputSnapshotDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditIntentDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditSelectionDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditTargetDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.form.ContentRevisionCreateForm;
import com.pip.studio.module.content.model.form.CreativeBriefSaveForm;
import com.pip.studio.module.execution.mapper.TbJobArtifactMapper;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.model.dto.ConfirmedJobIntentDTO;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobCenterService;
import com.pip.studio.module.execution.service.JobQueueDispatchService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.external.ai.model.dto.ManagedImageCallEvidenceDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.publish.service.fixture.OwnerFlowEnvironment;
import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.user.mapper.TbUserMapper;
import com.pip.studio.module.user.model.form.UserRegisterForm;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionTemplate;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** 显式运行的隔离恢复资产：真实预算/步骤/素材/候选/Job，图片供应商不出站。 */
@Tag("ownerflow")
@ActiveProfiles({"test", "ownerflow"})
@ContextConfiguration(initializers = OwnerFlowEnvironment.class)
@Import(ImageEditCompletionFaultConfiguration.class)
@SpringBootTest(classes = PipStudioApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ContentImageEditRecoveryOwnerIT {
    private static final BigDecimal PRICE = new BigDecimal("10.0000");
    private static final int LEASE_SECONDS = 20;
    /** Job执行中的持久化状态，不属于仅含终态的JobCompletionStatusEnum。 */
    private static final String RUNNING = "running";

    @Autowired private UserService users;
    @Autowired private TbUserMapper userRows;
    @Autowired private WorkspaceService workspaces;
    @Autowired private TbQuotaWalletMapper wallets;
    @Autowired private CreativeBriefService briefs;
    @Autowired private ContentRevisionService revisions;
    @Autowired private ContentImageEditInputService inputs;
    @Autowired private ContentImageEditService edits;
    @Autowired private TbContentImageEditCandidateMapper candidates;
    @Autowired private ManagedImageStepQuoteService quotes;
    @Autowired private CreationQuotaService quota;
    @Autowired private CommandService commands;
    @Autowired private JobService jobs;
    @Autowired private JobCenterService center;
    @Autowired private TbJobArtifactMapper artifacts;
    @Autowired private ImmutableImageService images;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private ObjectMapper mapper;
    @Autowired private ImageEditCompletionFaultConfiguration.CompletionFaults faults;
    @MockitoBean private ManagedImageModelInvocationService model;
    @MockitoBean private JobQueueDispatchService queue;

    @Test
    @Timeout(120)
    void settledImageSurvivesLocalRollbackAndOriginalJobRecoversWithoutAnotherDispatch() throws Exception {
        var prepared = prepareExecution();
        var context = prepared.context();
        var input = prepared.input();
        var job = prepared.job();
        var lease = prepared.lease();
        var budget = prepared.budget();
        var asset = settleImage(prepared);
        assertThat(quota.imageStep(lease, budget, ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY).step().status())
                .isEqualTo(QuotaStepStatusEnum.SETTLED);

        var fault = faults.arm(context.getWorkspaceId(), job.jobId());
        try {
            edits.execute(lease);
            assertThat(fault.completion().get()).isEqualTo(TransactionSynchronization.STATUS_ROLLED_BACK);
        } finally {
            faults.clear(fault);
        }
        assertThat(candidates.findInput(context.getWorkspaceId(), input.inputId())).isNull();
        assertThat(artifacts.selectHandoffArtifacts(context.getWorkspaceId(), job.jobId(),
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue())).isEmpty();
        assertThat(jobs.findJobRef(job.jobId()).status()).isEqualTo(RUNNING);
        assertThat(commands.requireCommandRef(context.getWorkspaceId(), input.commandId()).status())
                .isEqualTo(CommandService.STATUS_APPROVED);
        assertThat(quota.imageStep(lease, budget, ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY).step().status())
                .isEqualTo(QuotaStepStatusEnum.SETTLED);

        awaitLeaseExpiry(prepared);
        assertThat(edits.recoverJob(context.getWorkspaceId(), job.jobId())).isTrue();
        var candidate = candidates.findInput(context.getWorkspaceId(), input.inputId());
        assertThat(candidate).isNotNull();
        assertThat(candidate.getGeneratedAssetId()).isEqualTo(asset.assetId());
        assertThat(artifacts.selectHandoffArtifacts(context.getWorkspaceId(), job.jobId(),
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue())).hasSize(1);
        assertThat(jobs.findJobRef(job.jobId()).status()).isEqualTo(JobCompletionStatusEnum.COMPLETED.getValue());
        assertThat(commands.requireCommandRef(context.getWorkspaceId(), input.commandId()).status())
                .isEqualTo(CommandService.STATUS_SUCCEEDED);
        assertThat(edits.recoverJob(context.getWorkspaceId(), job.jobId())).isFalse();
        assertThat(candidates.findInput(context.getWorkspaceId(), input.inputId()).getId()).isEqualTo(candidate.getId());
        assertThat(artifacts.selectHandoffArtifacts(context.getWorkspaceId(), job.jobId(),
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue())).hasSize(1);
        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status ->
                jobs.storeImageEditArtifact(lease, candidate.getId(), asset.assetId(), candidate.getDocumentHash())))
                .isInstanceOf(RuntimeException.class);
        verify(model, never()).invoke(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @Timeout(60)
    void unknownWithoutAnArchivedImageNeverDispatchesAgainOrCreatesACandidate() throws Exception {
        var prepared = prepareExecution();
        var dispatch = quota.beginStep(prepared.lease(), prepared.step().stepId());
        quota.markUnknown(dispatch);
        assertThat(quota.imageStep(prepared.lease(), prepared.budget(), ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY).step().status())
                .isEqualTo(QuotaStepStatusEnum.UNKNOWN);

        edits.execute(prepared.lease());
        assertThat(candidates.findInput(prepared.context().getWorkspaceId(), prepared.input().inputId())).isNull();
        assertThat(artifacts.selectHandoffArtifacts(prepared.context().getWorkspaceId(), prepared.job().jobId(),
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue())).isEmpty();
        assertThat(quota.imageSteps(prepared.context(), prepared.budget(), prepared.job().jobId(),
                List.of(ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY)).getFirst().step().status())
                .isEqualTo(QuotaStepStatusEnum.UNKNOWN);
        verify(model, never()).invoke(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @Timeout(60)
    void cancelBeforeClaimReleasesOnlyTheUnspentReservation() throws Exception {
        var confirmed = prepareConfirmedJob();
        var canceled = edits.cancelJob(confirmed.context(), confirmed.job().jobId());
        assertThat(canceled.status()).isEqualTo(JobCompletionStatusEnum.CANCELED.getValue());
        assertThat(quota.detail(confirmed.context(), confirmed.budget()).status())
                .isEqualTo(QuotaBudgetStatusEnum.CLOSED);
        assertThat(quota.detail(confirmed.context(), confirmed.budget()).consumedUnits())
                .isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(candidates.findInput(confirmed.context().getWorkspaceId(), confirmed.input().inputId())).isNull();
        assertThat(center.claimQueuedJobById(confirmed.job().jobId(),
                List.of(BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue()),
                "canceled-image-it", "取消后不可领取", LEASE_SECONDS, true)).isNull();
        verify(model, never()).invoke(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @Timeout(60)
    void cancelAfterImageSettlementPreservesTheChargeAndDoesNotAdopt() throws Exception {
        var prepared = prepareExecution();
        var asset = settleImage(prepared);
        var canceled = edits.cancelJob(prepared.context(), prepared.job().jobId());
        assertThat(canceled.status()).isEqualTo(RUNNING);
        assertThat(canceled.cancelRequested()).isTrue();
        edits.execute(prepared.lease());
        assertThat(jobs.findJobRef(prepared.job().jobId()).status())
                .isEqualTo(JobCompletionStatusEnum.CANCELED.getValue());
        assertThat(candidates.findInput(prepared.context().getWorkspaceId(), prepared.input().inputId())).isNull();
        assertThat(artifacts.selectHandoffArtifacts(prepared.context().getWorkspaceId(), prepared.job().jobId(),
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue())).isEmpty();
        assertThat(images.reference(prepared.context(), asset.assetId()).checksum()).isEqualTo(asset.checksum());
        var budget = quota.detail(prepared.context(), prepared.budget());
        assertThat(budget.consumedUnits()).isEqualByComparingTo(PRICE);
        assertThat(quota.imageSteps(prepared.context(), prepared.budget(), prepared.job().jobId(),
                List.of(ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY)).getFirst().step().status())
                .isEqualTo(QuotaStepStatusEnum.SETTLED);
        verify(model, never()).invoke(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @Timeout(120)
    void staleWorkerAndNewLocalLeaseCannotBothFinishTheSettledImage() throws Exception {
        var prepared = prepareExecution();
        var asset = settleImage(prepared);
        awaitLeaseExpiry(prepared);
        var newLease = jobs.claimImageEditLocalRecovery(prepared.context().getWorkspaceId(),
                prepared.job().jobId(), prepared.input().commandId());
        assertThat(newLease).isNotNull();
        assertThat(newLease.executionToken()).isNotEqualTo(prepared.lease().executionToken());
        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status ->
                revisions.appendImageEditCandidate(prepared.context(), prepared.lease(), prepared.input(), asset)))
                .isInstanceOf(RuntimeException.class);

        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var stale = workers.submit(() -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("stale worker timed out");
                assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status ->
                        jobs.storeImageEditArtifact(prepared.lease(), 101L, asset.assetId(), "d".repeat(64))))
                        .isInstanceOf(RuntimeException.class);
                return true;
            });
            var current = workers.submit(() -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("current worker timed out");
                edits.execute(newLease);
                return true;
            });
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(stale.get(30, TimeUnit.SECONDS)).isTrue();
            assertThat(current.get(30, TimeUnit.SECONDS)).isTrue();
        }
        var candidate = candidates.findInput(prepared.context().getWorkspaceId(), prepared.input().inputId());
        assertThat(candidate).isNotNull();
        assertThat(candidate.getGeneratedAssetId()).isEqualTo(asset.assetId());
        assertThat(artifacts.selectHandoffArtifacts(prepared.context().getWorkspaceId(), prepared.job().jobId(),
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue())).hasSize(1);
        assertThat(jobs.findJobRef(prepared.job().jobId()).status())
                .isEqualTo(JobCompletionStatusEnum.COMPLETED.getValue());
        verify(model, never()).invoke(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    private ImmutableImageRefDTO settleImage(Prepared prepared) throws Exception {
        var dispatch = quota.beginStep(prepared.lease(), prepared.step().stepId());
        var image = new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_RGB);
        var bytes = new ByteArrayOutputStream();
        assertThat(ImageIO.write(image, "png", bytes)).isTrue();
        var asset = images.ingestGenerated(prepared.lease(), ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY, bytes.toByteArray());
        var policy = prepared.policy();
        var receipt = new QuotaImageReceiptDTO(policy.policyId(), policy.configurationHash(),
                prepared.input().input().imageInputHash(),
                new ManagedImageCallEvidenceDTO(ModelCallObservationStatusEnum.RETURNED,
                        DigestUtil.sha256Hex(bytes.toByteArray()), asset.checksum(), bytes.size(), true),
                asset.assetId(), asset.checksum(), null);
        var receiptHash = quota.recordImageReceipt(dispatch, receipt);
        quota.settle(dispatch, new QuotaStepSettlementDTO(PRICE, BigDecimal.ONE, "image", receiptHash));
        assertThat(quota.imageStep(prepared.lease(), prepared.budget(), ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY)
                .step().status()).isEqualTo(QuotaStepStatusEnum.SETTLED);
        return asset;
    }

    private void awaitLeaseExpiry(Prepared prepared) throws InterruptedException {
        long waitMillis = Math.max(0, Duration.between(Instant.now(),
                Instant.parse(prepared.claimed().getLeaseExpireTime()).plusMillis(200)).toMillis());
        Thread.sleep(waitMillis);
    }

    private Prepared prepareExecution() throws Exception {
        var confirmed = prepareConfirmedJob();
        var context = confirmed.context();
        var input = confirmed.input();
        var job = confirmed.job();
        var scope = confirmed.scope();
        var budget = confirmed.budget();
        var claimed = center.claimQueuedJobById(job.jobId(), List.of(BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue()),
                "image-edit-recovery-it", "隔离图片恢复", LEASE_SECONDS, true);
        assertThat(claimed).isNotNull();
        var lease = new JobExecutionLeaseDTO(claimed.getId(), claimed.getWorkspaceId(), claimed.getCommandId(),
                claimed.getUserId(), claimed.getAccountId(), claimed.getType(), claimed.getWorkerId(),
                claimed.getExecutionToken(), claimed.getTraceId());
        var frozen = input.input();
        var policy = new QuotaImagePolicyRefDTO(frozen.imageInput().policyId(), frozen.imageInput().configurationHash());
        var step = quota.prepareStep(lease, new QuotaStepPrepareDTO(budget, scope,
                ContentJobTypeEnum.IMAGE_EDIT_STEP_KEY, frozen.imageInputHash(), PRICE,
                "isolated", "local-image-fixture", null, policy));
        return new Prepared(context, input, job, claimed, lease, budget, policy, step);
    }

    private Confirmed prepareConfirmedJob() throws Exception {
        var context = ownerWithInitialWallet();
        var input = prepareInput(context);
        var command = commands.requireCommandRef(context.getWorkspaceId(), input.commandId());
        var scope = mapper.readValue(command.policySnapshotJson(), CreationBudgetPolicyDTO.class).scopeHash();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            commands.approveCreation(context, input.commandId(), scope);
            commands.attachCreationBudget(context, input.commandId(), quota.reserve(context, input.commandId()));
        });
        var job = jobs.createConfirmedJobRef(context, new ConfirmedJobIntentDTO(input.commandId(),
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue(), LEASE_SECONDS, 1, "隔离图片恢复"));
        var budget = commands.requireCommandRef(context.getWorkspaceId(), input.commandId()).quotaReservationId();
        return new Confirmed(context, input, job, budget, scope);
    }

    private record Confirmed(WorkspaceRequestContext context, ContentImageEditInputSnapshotDTO input,
            com.pip.studio.module.execution.model.dto.JobRefDTO job, Long budget, String scope) { }

    private record Prepared(WorkspaceRequestContext context, ContentImageEditInputSnapshotDTO input,
            com.pip.studio.module.execution.model.dto.JobRefDTO job, TbJob claimed, JobExecutionLeaseDTO lease,
            Long budget, QuotaImagePolicyRefDTO policy, QuotaStepSnapshotDTO step) { }

    private com.pip.studio.module.content.model.dto.ContentImageEditInputSnapshotDTO prepareInput(
            WorkspaceRequestContext context) {
        var brief = briefs.save(context, new CreativeBriefSaveForm(context.getWorkspaceId(), null, null,
                UUID.randomUUID().toString(), null, null, new CreativeBriefInputDTO(CreationEntryEnum.CREATION,
                CreationModeEnum.GENERAL, CreationMethodEnum.INDEPENDENT, CreationContentTypeEnum.ARTICLE,
                "richArticle", null, null, "恢复事务资产", null, List.of(), null)));
        var text = mapper.createObjectNode().put("type", "doc");
        var paragraph = mapper.createObjectNode().put("type", "paragraph");
        paragraph.set("content", mapper.createArrayNode().add(mapper.createObjectNode().put("type", "text")
                .put("text", "恢复事务正文")));
        text.set("content", mapper.createArrayNode().add(paragraph));
        var document = new ContentDocumentDTO(3, CreationContentTypeEnum.ARTICLE, "richArticle",
                "恢复事务资产", "", "", List.of(), text);
        var work = revisions.create(context, new ContentRevisionCreateForm(context.getWorkspaceId(),
                brief.briefId(), brief.version(), UUID.randomUUID().toString(), document));
        var base = work.working();
        var target = new ContentImageEditTargetDTO(ContentImageEditOperationEnum.INSERT_INLINE,
                ContentMediaRoleEnum.INLINE, null, null, 0, null);
        var selection = new ContentImageEditSelectionDTO(work.contentItemId(), base.contentBodyId(),
                work.version(), base.bodyVersion(), base.bodyHash(), target);
        var intent = new ContentImageEditIntentDTO(context.getWorkspaceId(), selection,
                "绘制一张配图", 1024, 1024, false, UUID.randomUUID().toString());
        var step = new ManagedImageStepInputDTO(1, 1L, "a".repeat(64), intent.prompt(), "1024x1024");
        var frozen = new ContentImageEditFrozenInputDTO(1, context.getWorkspaceId(), work.contentItemId(),
                base.contentBodyId(), work.version(), base.bodyVersion(), base.bodyHash(), base.document(),
                target, intent.prompt(), 1024, 1024, false, step, quotes.frozenInputHash(step), PRICE);
        return new TransactionTemplate(transactions).execute(status -> inputs.freezeAndBind(context, intent, frozen));
    }

    private WorkspaceRequestContext ownerWithInitialWallet() {
        var form = new UserRegisterForm();
        String name = "image_recovery_" + UUID.randomUUID().toString().replace("-", "");
        form.setName(name);
        form.setPassword(DigestUtil.md5Hex(UUID.randomUUID().toString()));
        users.register(form);
        var user = userRows.selectOne(Wrappers.<TbUser>lambdaQuery().eq(TbUser::getName, name));
        assertThat(user).isNotNull();
        Long workspaceId = workspaces.findDefaultWorkspaceShell(user.getId()).id();
        // 当前产品没有公开的创作额度授予入口；仅在隔离库为新Workspace建立初始钱包。
        // 之后预算、步骤、dispatch、回执、结算均由真实billing Owner写入。
        var wallet = new TbQuotaWallet();
        wallet.setWorkspaceId(workspaceId);
        wallet.setWalletType("creationQuota");
        wallet.setCurrency("quotaUnit");
        wallet.setBalanceUnits(new BigDecimal("100.0000"));
        wallet.setReservedUnits(BigDecimal.ZERO.setScale(4));
        wallet.setConsumedUnits(BigDecimal.ZERO.setScale(4));
        wallet.setStatus("active");
        wallet.setMetaJson("{}");
        wallet.setVersion(0L);
        wallet.setDeleted(0);
        wallet.setCreateUserId(user.getId());
        wallet.setUpdateUserId(user.getId());
        assertThat(wallets.insert(wallet)).isEqualTo(1);
        return WorkspaceRequestContext.builder().workspaceId(workspaceId).operatorUserId(user.getId())
                .requestSource("test").build();
    }
}
