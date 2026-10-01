package com.pip.studio.module.content.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.PipStudioApplication;
import com.pip.studio.common.enums.ContentImageEditOperationEnum;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.JobCompletionStatusEnum;
import com.pip.studio.common.enums.QuotaBudgetStatusEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationEntryEnum;
import com.pip.studio.common.enums.CreationMethodEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.module.ai.model.dto.ManagedImageStepInputDTO;
import com.pip.studio.module.ai.service.ManagedImageStepQuoteService;
import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.billing.model.dto.QuotaBudgetSnapshotDTO;
import com.pip.studio.module.billing.service.CreationQuotaService;
import com.pip.studio.module.content.mapper.TbContentImageEditInputMapper;
import com.pip.studio.module.content.entity.TbContentBody;
import com.pip.studio.module.content.mapper.TbContentBodyMapper;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditFrozenInputDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditCandidateDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditInputSnapshotDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditIntentDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditSelectionDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditTargetDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.form.ContentRevisionCreateForm;
import com.pip.studio.module.content.model.form.ContentRevisionSaveForm;
import com.pip.studio.module.content.model.form.CreativeBriefSaveForm;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.execution.entity.TbJobArtifact;
import com.pip.studio.module.execution.mapper.TbCommandRequestMapper;
import com.pip.studio.module.execution.mapper.TbJobArtifactMapper;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.JobCenterService;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobQueueDispatchService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.publish.service.fixture.OwnerFlowEnvironment;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.user.mapper.TbUserMapper;
import com.pip.studio.module.user.model.form.UserRegisterForm;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/** 仅显式运行的隔离数据库资产：真实输入Owner、Command和事务，模型及钱包不出站。 */
@Tag("ownerflow")
@ActiveProfiles({"test", "ownerflow"})
@ContextConfiguration(initializers = OwnerFlowEnvironment.class)
@Import(ImageEditAdoptionFaultConfiguration.class)
@SpringBootTest(classes = PipStudioApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ContentImageEditInputOwnerIT {
    @Autowired private UserService users;
    @Autowired private TbUserMapper userRows;
    @Autowired private WorkspaceService workspaces;
    @Autowired private CreativeBriefService briefs;
    @Autowired private ContentRevisionService revisions;
    @Autowired private ContentDocumentService documents;
    @Autowired private ContentImageSelectionPatchService imagePatches;
    @Autowired private ContentImageEditInputService inputs;
    @Autowired private TbContentImageEditInputMapper inputRows;
    @Autowired private TbContentBodyMapper bodyRows;
    @Autowired private ImageEditAdoptionFaultConfiguration.AdoptionFaults adoptionFaults;
    @Autowired private TbCommandRequestMapper commandRows;
    @Autowired private JobService jobs;
    @Autowired private CommandService commands;
    @Autowired private JobCenterService center;
    @Autowired private ImmutableImageService images;
    @Autowired private TbJobArtifactMapper artifactRows;
    @Autowired private ManagedImageStepQuoteService quotes;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private ObjectMapper mapper;
    @MockitoBean private CreationQuotaService quota;
    @MockitoBean private JobQueueDispatchService queueDispatch;

    @Test
    @Timeout(60)
    void competingIdenticalRequestsBindOneRealInputAndCommand() throws Exception {
        var context = owner();
        var fixture = prepared(context, BigDecimal.TEN);
        when(quota.quotePolicy(eq(context), eq(BigDecimal.TEN), any(String.class)))
                .thenAnswer(call -> new CreationBudgetPolicyDTO(1, 1L, BigDecimal.TEN, call.getArgument(2)));
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> freezeAfterBarrier(context, fixture, ready, start));
            var second = pool.submit(() -> freezeAfterBarrier(context, fixture, ready, start));
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            var a = first.get(30, TimeUnit.SECONDS);
            var b = second.get(30, TimeUnit.SECONDS);
            assertThat(a.inputId()).isEqualTo(b.inputId());
            assertThat(a.commandId()).isEqualTo(b.commandId());
            assertThat(a.inputHash()).isEqualTo(b.inputHash());
            assertThat(inputs.findByRequest(context, fixture.intent().requestId()).commandId()).isEqualTo(a.commandId());
            assertThat(inputRows.findRetainedRequest(context.getWorkspaceId(), context.getOperatorUserId(),
                    fixture.intent().requestId()).getCommandId()).isEqualTo(a.commandId());
            assertThat(commandRows.selectById(a.commandId())).isNotNull();
            assertThat(commandCount(context, fixture.intent().requestId())).isEqualTo(1);
            var different = new ContentImageEditIntentDTO(context.getWorkspaceId(), fixture.intent().selection(),
                    "修改了意图的配图", 1024, 1024, false, fixture.intent().requestId());
            assertThatThrownBy(() -> new TransactionTemplate(transactions)
                    .execute(status -> inputs.freezeAndBind(context, different, fixture.frozen())))
                    .isInstanceOf(RuntimeException.class);
            assertThat(commandCount(context, fixture.intent().requestId())).isEqualTo(1);
        }
    }

    @Test
    @Timeout(60)
    void failureBetweenInputInsertAndCommandBindingRollsBackTheOriginalRequest() {
        var context = owner();
        var fixture = prepared(context, new BigDecimal("100000000000000000000"));
        when(quota.quotePolicy(eq(context), any(BigDecimal.class), any(String.class)))
                .thenAnswer(call -> new CreationBudgetPolicyDTO(1, 1L, call.getArgument(1), call.getArgument(2)));

        assertThatThrownBy(() -> new TransactionTemplate(transactions)
                .execute(status -> inputs.freezeAndBind(context, fixture.intent(), fixture.frozen())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("参数不合法");
        assertThat(inputRows.findRetainedRequest(context.getWorkspaceId(), context.getOperatorUserId(),
                fixture.intent().requestId())).isNull();
        assertThat(inputs.findByRequest(context, fixture.intent().requestId())).isNull();
        assertThat(commandCount(context, fixture.intent().requestId())).isZero();
    }

    @Test
    @Timeout(60)
    void rollbackAfterBindingRemovesBothCommittedCandidates() {
        var context = owner();
        var fixture = prepared(context, BigDecimal.TEN);
        when(quota.quotePolicy(eq(context), eq(BigDecimal.TEN), any(String.class)))
                .thenAnswer(call -> new CreationBudgetPolicyDTO(1, 1L, BigDecimal.TEN, call.getArgument(2)));
        var bound = new AtomicReference<ContentImageEditInputSnapshotDTO>();

        assertThatThrownBy(() -> new TransactionTemplate(transactions).execute(status -> {
            bound.set(inputs.freezeAndBind(context, fixture.intent(), fixture.frozen()));
            assertThat(bound.get().commandId()).isPositive();
            throw new IllegalStateException("force rollback after binding");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(bound.get()).isNotNull();
        assertThat(inputRows.findRetainedRequest(context.getWorkspaceId(), context.getOperatorUserId(),
                fixture.intent().requestId())).isNull();
        assertThat(commandCount(context, fixture.intent().requestId())).isZero();
    }

    @Test
    @Timeout(60)
    void imageEditArtifactIsAtomicUniqueAndRequiresTheCurrentLease() {
        var context = owner();
        var fixture = prepared(context, BigDecimal.TEN);
        when(quota.quotePolicy(eq(context), eq(BigDecimal.TEN), any(String.class)))
                .thenAnswer(call -> new CreationBudgetPolicyDTO(1, 1L, BigDecimal.TEN, call.getArgument(2)));
        var input = new TransactionTemplate(transactions).execute(status ->
                inputs.freezeAndBind(context, fixture.intent(), fixture.frozen()));
        assertThat(input).isNotNull();
        var form = new JobCreateForm();
        form.setWorkspaceId(context.getWorkspaceId());
        form.setCommandId(input.commandId());
        form.setJobKey("image-edit-artifact-it:" + uuid());
        form.setJobType(BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue());
        form.setInputJson("{}");
        var job = jobs.createJobRef(context, form);
        var claimed = center.claimQueuedJobById(job.jobId(), List.of(form.getJobType()),
                "image-edit-artifact-it", "隔离租约断言", 300, true);
        assertThat(claimed).isNotNull();
        var lease = new JobExecutionLeaseDTO(claimed.getId(), claimed.getWorkspaceId(), claimed.getCommandId(),
                claimed.getUserId(), claimed.getAccountId(), claimed.getType(), claimed.getWorkerId(),
                claimed.getExecutionToken(), claimed.getTraceId());
        String type = BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue();
        String hash = "d".repeat(64);

        var lostLease = new JobExecutionLeaseDTO(lease.jobId(), lease.workspaceId(), lease.commandId(),
                lease.operatorUserId(), lease.accountId(), lease.jobType(), lease.workerId(), uuid(), lease.traceId());
        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status ->
                jobs.storeImageEditArtifact(lostLease, 101L, 102L, hash))).isInstanceOf(RuntimeException.class);
        assertThat(artifactRows.selectHandoffArtifacts(context.getWorkspaceId(), job.jobId(), type)).isEmpty();

        assertThatThrownBy(() -> new TransactionTemplate(transactions).execute(status -> {
            jobs.storeImageEditArtifact(lease, 101L, 102L, hash);
            throw new IllegalStateException("force artifact rollback");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(artifactRows.selectHandoffArtifacts(context.getWorkspaceId(), job.jobId(), type)).isEmpty();

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            jobs.storeImageEditArtifact(lease, 101L, 102L, hash);
            jobs.storeImageEditArtifact(lease, 101L, 102L, hash);
        });
        var artifacts = artifactRows.selectHandoffArtifacts(context.getWorkspaceId(), job.jobId(), type);
        assertThat(artifacts).hasSize(1);
        assertThat(artifacts.getFirst().getPayloadJson()).contains("101", "102", hash);
        assertThat(artifacts.getFirst().getStatus()).isEqualTo("active");
        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status ->
                jobs.storeImageEditArtifact(lease, 101L, 103L, hash))).isInstanceOf(RuntimeException.class);

        new TransactionTemplate(transactions).executeWithoutResult(status ->
                jobs.finishLeasedJob(lease, JobCompletionStatusEnum.COMPLETED, mapper.createObjectNode(), "隔离收尾"));
        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status ->
                jobs.storeImageEditArtifact(lease, 101L, 102L, hash))).isInstanceOf(RuntimeException.class);
        assertThat(artifactRows.selectHandoffArtifacts(context.getWorkspaceId(), job.jobId(), type))
                .extracting(TbJobArtifact::getId).containsExactly(artifacts.getFirst().getId());
    }

    @Test
    @Timeout(60)
    void imageEditAdoptionRollsBackWithItsBodyAndNeverOverwritesLaterManualWork() throws Exception {
        var context = owner();
        var fixture = prepared(context, BigDecimal.TEN);
        when(quota.quotePolicy(eq(context), eq(BigDecimal.TEN), any(String.class)))
                .thenAnswer(call -> new CreationBudgetPolicyDTO(1, 1L, BigDecimal.TEN, call.getArgument(2)));
        var input = new TransactionTemplate(transactions).execute(status ->
                inputs.freezeAndBind(context, fixture.intent(), fixture.frozen()));
        assertThat(input).isNotNull();
        var command = commands.requireCommandRef(context.getWorkspaceId(), input.commandId());
        var policy = mapper.readValue(command.policySnapshotJson(), CreationBudgetPolicyDTO.class);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            commands.approveCreation(context, input.commandId(), policy.scopeHash());
            // 此资产只证明Revision事务。隔离钱包用替身，不能据此声称真实费用账本通过。
            commands.attachCreationBudget(context, input.commandId(), new QuotaBudgetSnapshotDTO(
                    81L, context.getWorkspaceId(), input.commandId(), BigDecimal.TEN,
                    BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ZERO, QuotaBudgetStatusEnum.RESERVED));
        });
        var job = jobs.createConfirmedJobRef(context, new com.pip.studio.module.execution.model.dto.ConfirmedJobIntentDTO(
                input.commandId(), BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue(), 300, 1, "单图采用事务资产"));
        var claimed = center.claimQueuedJobById(job.jobId(), List.of(BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue()),
                "image-edit-adoption-it", "隔离采用断言", 300, true);
        assertThat(claimed).isNotNull();
        var lease = new JobExecutionLeaseDTO(claimed.getId(), claimed.getWorkspaceId(), claimed.getCommandId(),
                claimed.getUserId(), claimed.getAccountId(), claimed.getType(), claimed.getWorkerId(),
                claimed.getExecutionToken(), claimed.getTraceId());
        var image = new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_RGB);
        var output = new ByteArrayOutputStream();
        assertThat(ImageIO.write(image, "png", output)).isTrue();
        var asset = images.ingestGenerated(lease, "image_edit:0", output.toByteArray());
        ContentImageEditCandidateDTO candidate = new TransactionTemplate(transactions).execute(status -> {
            var created = revisions.appendImageEditCandidate(context, lease, input, asset);
            jobs.storeImageEditArtifact(lease, created.candidateId(), created.generatedAssetId(), created.documentHash());
            commands.completeConfirmedAction(context, input.commandId(), mapper.createObjectNode());
            jobs.finishLeasedJob(lease, JobCompletionStatusEnum.COMPLETED, mapper.createObjectNode(), "候选待审阅");
            return created;
        });
        assertThat(candidate).isNotNull();
        var before = revisions.workspace(context, input.input().contentItemId());
        var originalBodyCount = bodyRows.selectCount(Wrappers.<TbContentBody>lambdaQuery()
                .eq(TbContentBody::getWorkspaceId, context.getWorkspaceId())
                .eq(TbContentBody::getContentItemId, before.contentItemId()));
        for (var point : ImageEditAdoptionFaultConfiguration.Point.values()) {
            var ticket = adoptionFaults.arm(point, context.getWorkspaceId(), before.contentItemId(), candidate.candidateId());
            try {
                assertThatThrownBy(() -> revisions.adoptImageEditCandidate(context, candidate.candidateId(),
                        candidate.documentHash(), before.version(), input))
                        .isInstanceOf(IllegalStateException.class).hasMessageContaining(point.name());
                assertThat(ticket.completion().get()).isEqualTo(TransactionSynchronization.STATUS_ROLLED_BACK);
                var rolledBack = revisions.workspace(context, before.contentItemId());
                assertThat(rolledBack.version()).isEqualTo(before.version());
                assertThat(rolledBack.working().contentBodyId()).isEqualTo(before.working().contentBodyId());
                assertThat(bodyRows.selectCount(Wrappers.<TbContentBody>lambdaQuery()
                        .eq(TbContentBody::getWorkspaceId, context.getWorkspaceId())
                        .eq(TbContentBody::getContentItemId, before.contentItemId())))
                        .isEqualTo(originalBodyCount);
                assertThat(revisions.imageEditCandidate(context, candidate.candidateId(), input).adoptedBodyId()).isNull();
            } finally {
                adoptionFaults.clear(ticket);
            }
        }

        var adopted = revisions.adoptImageEditCandidate(context, candidate.candidateId(),
                candidate.documentHash(), before.version(), input);
        var receipt = revisions.imageEditCandidate(context, candidate.candidateId(), input);
        assertThat(receipt.adoptedBodyId()).isEqualTo(adopted.working().contentBodyId());
        var original = adopted.working().document();
        var edited = new ContentDocumentDTO(original.schemaVersion(), original.contentType(),
                original.presentationSubtype(), "人工修改后的标题", original.summary(), original.markdown(),
                original.media(), original.richText());
        var manual = revisions.save(context, new ContentRevisionSaveForm(context.getWorkspaceId(),
                adopted.contentItemId(), adopted.version(), adopted.working().contentBodyId(),
                adopted.working().bodyVersion(), edited));
        assertThat(manual.version()).isGreaterThan(adopted.version());
        var replayed = revisions.adoptImageEditCandidate(context, candidate.candidateId(),
                candidate.documentHash(), before.version(), input);
        assertThat(replayed.version()).isEqualTo(manual.version());
        assertThat(replayed.working().contentBodyId()).isEqualTo(manual.working().contentBodyId());
        assertThat(replayed.working().document().title()).isEqualTo("人工修改后的标题");
        assertThat(revisions.imageEditCandidate(context, candidate.candidateId(), input).adoptedBodyId())
                .isEqualTo(receipt.adoptedBodyId());
        assertThat(revisions.imageEditCandidate(context, candidate.candidateId(), input).document())
                .isEqualTo(receipt.document());
        assertThat(artifactRows.selectHandoffArtifacts(context.getWorkspaceId(), job.jobId(),
                BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue())).hasSize(1);
    }

    @ParameterizedTest
    @EnumSource(ContentImageEditOperationEnum.class)
    @Timeout(90)
    void eachImageTargetCreatesOneExactCandidateAndAdoptsOnlyAfterReview(ContentImageEditOperationEnum operation)
            throws Exception {
        var context = owner();
        var fixture = readyRevision(context, operation);
        var base = fixture.base();
        var input = fixture.input();
        var candidate = fixture.candidate();
        var beforeCount = bodyCount(context, base.contentItemId());

        assertThat(revisions.workspace(context, base.contentItemId()).working()).isEqualTo(base.working());
        assertThat(candidate.adoptedBodyId()).isNull();
        assertThat(bodyCount(context, base.contentItemId())).isEqualTo(beforeCount);
        var generated = images.reference(context, candidate.generatedAssetId());
        var media = new ContentDocumentDTO.MediaRef(generated.assetId(), input.input().target().role(),
                new ContentDocumentDTO.ImageEvidence(generated.schemaVersion(), generated.contentType(),
                        generated.sizeBytes(), generated.width(), generated.height(), generated.checksum()));
        assertThat(candidate.document()).isEqualTo(imagePatches.replace(base.working().document(),
                input.input().target(), media));

        var wrong = invalidTarget(input.input().target());
        assertThatThrownBy(() -> imagePatches.validateTarget(base.working().document(), wrong))
                .isInstanceOf(RuntimeException.class);
        var rejectedRequest = uuid();
        var invalidIntent = new ContentImageEditIntentDTO(context.getWorkspaceId(),
                new ContentImageEditSelectionDTO(base.contentItemId(), base.working().contentBodyId(),
                        base.version(), base.working().bodyVersion(), base.working().bodyHash(), wrong),
                "错误定位不应报价", 1024, 1024, false, rejectedRequest);
        assertThatThrownBy(() -> inputs.compile(context, invalidIntent)).isInstanceOf(RuntimeException.class);
        assertThat(inputs.findByRequest(context, rejectedRequest)).isNull();
        assertThat(commandCount(context, rejectedRequest)).isZero();
        assertThat(bodyCount(context, base.contentItemId())).isEqualTo(beforeCount);
        assertThat(commandCount(context, fixture.requestId())).isEqualTo(1);

        var adopted = revisions.adoptImageEditCandidate(context, candidate.candidateId(),
                candidate.documentHash(), base.version(), input);
        assertThat(adopted.working().document()).isEqualTo(candidate.document());
        assertThat(adopted.working().contentBodyId()).isNotEqualTo(base.working().contentBodyId());
        assertThat(bodyCount(context, base.contentItemId())).isEqualTo(beforeCount + 1);
        assertThat(revisions.imageEditCandidate(context, candidate.candidateId(), input).adoptedBodyId())
                .isEqualTo(adopted.working().contentBodyId());
        assertThat(bodyRows.selectById(base.working().contentBodyId()).getBodyHash())
                .isEqualTo(base.working().bodyHash());
        assertThat(revisions.adoptImageEditCandidate(context, candidate.candidateId(),
                candidate.documentHash(), base.version(), input).working().contentBodyId())
                .isEqualTo(adopted.working().contentBodyId());
        assertThat(bodyCount(context, base.contentItemId())).isEqualTo(beforeCount + 1);
    }

    @Test
    @Timeout(90)
    void itemVersionConflictPreservesTheCandidateAndLaterManualWork() throws Exception {
        var context = owner();
        var fixture = readyRevision(context, ContentImageEditOperationEnum.REPLACE_INLINE);
        var base = fixture.base();
        var oldDocument = base.working().document();
        var changed = new ContentDocumentDTO(oldDocument.schemaVersion(), oldDocument.contentType(),
                oldDocument.presentationSubtype(), "人工更新标题", oldDocument.summary(), oldDocument.markdown(),
                oldDocument.media(), oldDocument.richText());
        var manual = revisions.save(context, new ContentRevisionSaveForm(context.getWorkspaceId(),
                base.contentItemId(), base.version(), base.working().contentBodyId(),
                base.working().bodyVersion(), changed));
        var count = bodyCount(context, base.contentItemId());

        assertThatThrownBy(() -> revisions.adoptImageEditCandidate(context, fixture.candidate().candidateId(),
                fixture.candidate().documentHash(), base.version(), fixture.input()))
                .isInstanceOf(RuntimeException.class);
        assertThat(revisions.workspace(context, base.contentItemId()).working()).isEqualTo(manual.working());
        assertThat(bodyCount(context, base.contentItemId())).isEqualTo(count);
        assertThat(revisions.imageEditCandidate(context, fixture.candidate().candidateId(), fixture.input())
                .adoptedBodyId()).isNull();
    }

    @Test
    @Timeout(90)
    void bodyVersionConflictAloneRejectsAdoptionWithoutAdvancingTheItem() throws Exception {
        var context = owner();
        var fixture = readyRevision(context, ContentImageEditOperationEnum.REPLACE_GALLERY);
        var base = fixture.base();
        var beforeCount = bodyCount(context, base.contentItemId());
        // Normal save advances both versions; this isolated fixture exercises the body CAS independently.
        assertThat(bodyRows.update(null, Wrappers.<TbContentBody>lambdaUpdate()
                .eq(TbContentBody::getId, base.working().contentBodyId())
                .eq(TbContentBody::getWorkspaceId, context.getWorkspaceId())
                .eq(TbContentBody::getVersion, base.working().bodyVersion())
                .set(TbContentBody::getVersion, base.working().bodyVersion() + 1))).isEqualTo(1);

        assertThatThrownBy(() -> revisions.adoptImageEditCandidate(context, fixture.candidate().candidateId(),
                fixture.candidate().documentHash(), base.version(), fixture.input()))
                .isInstanceOf(RuntimeException.class);
        var unchanged = revisions.workspace(context, base.contentItemId());
        assertThat(unchanged.version()).isEqualTo(base.version());
        assertThat(unchanged.working().contentBodyId()).isEqualTo(base.working().contentBodyId());
        assertThat(bodyCount(context, base.contentItemId())).isEqualTo(beforeCount);
        assertThat(revisions.imageEditCandidate(context, fixture.candidate().candidateId(), fixture.input())
                .adoptedBodyId()).isNull();
    }

    private RevisionCase readyRevision(WorkspaceRequestContext context, ContentImageEditOperationEnum operation)
            throws Exception {
        byte[] originalBytes = png(0x124567);
        var original = images.upload(context, uuid(),
                new MockMultipartFile("file", "original.png", "image/png", originalBytes));
        var evidence = new ContentDocumentDTO.ImageEvidence(original.schemaVersion(), original.contentType(),
                original.sizeBytes(), original.width(), original.height(), original.checksum());
        boolean gallery = operation == ContentImageEditOperationEnum.APPEND_GALLERY
                || operation == ContentImageEditOperationEnum.REPLACE_GALLERY;
        var source = new ContentDocumentDTO.MediaRef(original.assetId(),
                gallery ? ContentMediaRoleEnum.GALLERY : ContentMediaRoleEnum.INLINE, evidence);
        ContentDocumentDTO document;
        if (gallery) {
            document = new ContentDocumentDTO(4, CreationContentTypeEnum.IMAGE, "imageGallery",
                    "精确位置", "", "", List.of(source, source));
        } else {
            var tree = mapper.createObjectNode().put("type", "doc");
            var first = mapper.createObjectNode().put("type", "image");
            first.putObject("attrs").put("assetId", original.assetId().toString()).put("alt", "first");
            var paragraph = mapper.createObjectNode().put("type", "paragraph");
            paragraph.set("content", mapper.createArrayNode().add(mapper.createObjectNode()
                    .put("type", "text").put("text", "正文")));
            var last = first.deepCopy();
            tree.set("content", mapper.createArrayNode().add(first).add(paragraph).add(last));
            document = new ContentDocumentDTO(3, CreationContentTypeEnum.ARTICLE, "richArticle",
                    "精确位置", "", "", List.of(source, source,
                    new ContentDocumentDTO.MediaRef(original.assetId(), ContentMediaRoleEnum.COVER, evidence)), tree);
        }
        var target = switch (operation) {
            case APPEND_GALLERY -> new ContentImageEditTargetDTO(operation, ContentMediaRoleEnum.GALLERY,
                    null, null, null, null);
            case REPLACE_GALLERY -> new ContentImageEditTargetDTO(operation, ContentMediaRoleEnum.GALLERY,
                    1, null, null, original.assetId());
            case SET_COVER -> new ContentImageEditTargetDTO(operation, ContentMediaRoleEnum.COVER,
                    null, null, null, original.assetId());
            case INSERT_INLINE -> new ContentImageEditTargetDTO(operation, ContentMediaRoleEnum.INLINE,
                    null, null, 1, null);
            case REPLACE_INLINE -> new ContentImageEditTargetDTO(operation, ContentMediaRoleEnum.INLINE,
                    null, List.of(0), null, original.assetId());
            case CROP -> throw new IllegalArgumentException("裁切使用独立的确定性裁切测试");
        };
        imagePatches.validateTarget(document, target);
        var brief = briefs.save(context, new CreativeBriefSaveForm(context.getWorkspaceId(), null, null,
                uuid(), null, null, new CreativeBriefInputDTO(CreationEntryEnum.CREATION,
                CreationModeEnum.GENERAL, CreationMethodEnum.INDEPENDENT,
                gallery ? CreationContentTypeEnum.IMAGE : CreationContentTypeEnum.ARTICLE,
                gallery ? "imageGallery" : "richArticle", null, null, "精确位置", null, List.of(), null)));
        var base = revisions.create(context, new ContentRevisionCreateForm(context.getWorkspaceId(),
                brief.briefId(), brief.version(), uuid(), document));
        var requestId = uuid();
        var selection = new ContentImageEditSelectionDTO(base.contentItemId(), base.working().contentBodyId(),
                base.version(), base.working().bodyVersion(), base.working().bodyHash(), target);
        var intent = new ContentImageEditIntentDTO(context.getWorkspaceId(), selection,
                "精确位置生图", 1024, 1024, false, requestId);
        var step = new ManagedImageStepInputDTO(1, 1L, "a".repeat(64), intent.prompt(), "1024x1024");
        var frozen = new ContentImageEditFrozenInputDTO(1, context.getWorkspaceId(), base.contentItemId(),
                base.working().contentBodyId(), base.version(), base.working().bodyVersion(),
                base.working().bodyHash(), base.working().document(), target, intent.prompt(), 1024, 1024,
                false, step, quotes.frozenInputHash(step), BigDecimal.TEN);
        when(quota.quotePolicy(eq(context), eq(BigDecimal.TEN), any(String.class)))
                .thenAnswer(call -> new CreationBudgetPolicyDTO(1, 1L, BigDecimal.TEN, call.getArgument(2)));
        var input = new TransactionTemplate(transactions).execute(status -> inputs.freezeAndBind(context, intent, frozen));
        assertThat(input).isNotNull();
        var command = commands.requireCommandRef(context.getWorkspaceId(), input.commandId());
        var policy = mapper.readValue(command.policySnapshotJson(), CreationBudgetPolicyDTO.class);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            commands.approveCreation(context, input.commandId(), policy.scopeHash());
            // Only Revision persistence is under test; this synthetic budget is not a billing assertion.
            commands.attachCreationBudget(context, input.commandId(), new QuotaBudgetSnapshotDTO(
                    81L, context.getWorkspaceId(), input.commandId(), BigDecimal.TEN,
                    BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ZERO, QuotaBudgetStatusEnum.RESERVED));
        });
        var job = jobs.createConfirmedJobRef(context, new com.pip.studio.module.execution.model.dto.ConfirmedJobIntentDTO(
                input.commandId(), BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue(), 300, 1, "精确图片位置"));
        var claimed = center.claimQueuedJobById(job.jobId(), List.of(BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue()),
                "image-edit-revision-it", "图片位置事务", 300, true);
        assertThat(claimed).isNotNull();
        var lease = new JobExecutionLeaseDTO(claimed.getId(), claimed.getWorkspaceId(), claimed.getCommandId(),
                claimed.getUserId(), claimed.getAccountId(), claimed.getType(), claimed.getWorkerId(),
                claimed.getExecutionToken(), claimed.getTraceId());
        var generated = images.ingestGenerated(lease, "image_edit:0", png(0x883322));
        var candidate = new TransactionTemplate(transactions).execute(status -> {
            var created = revisions.appendImageEditCandidate(context, lease, input, generated);
            jobs.storeImageEditArtifact(lease, created.candidateId(), created.generatedAssetId(), created.documentHash());
            commands.completeConfirmedAction(context, input.commandId(), mapper.createObjectNode());
            jobs.finishLeasedJob(lease, JobCompletionStatusEnum.COMPLETED, mapper.createObjectNode(), "候选待审阅");
            return created;
        });
        assertThat(candidate).isNotNull();
        return new RevisionCase(base, input, candidate, requestId);
    }

    private ContentImageEditTargetDTO invalidTarget(ContentImageEditTargetDTO valid) {
        return switch (valid.operation()) {
            case APPEND_GALLERY -> new ContentImageEditTargetDTO(valid.operation(), valid.role(),
                    0, null, null, null);
            case REPLACE_GALLERY -> new ContentImageEditTargetDTO(valid.operation(), valid.role(),
                    2, null, null, valid.sourceAssetId());
            case SET_COVER -> new ContentImageEditTargetDTO(valid.operation(), valid.role(),
                    null, null, null, valid.sourceAssetId() + 1);
            case INSERT_INLINE -> new ContentImageEditTargetDTO(valid.operation(), valid.role(),
                    null, null, 3, null);
            case REPLACE_INLINE -> new ContentImageEditTargetDTO(valid.operation(), valid.role(),
                    null, List.of(1), null, valid.sourceAssetId());
            case CROP -> throw new IllegalArgumentException("裁切使用独立的确定性裁切测试");
        };
    }

    private long bodyCount(WorkspaceRequestContext context, Long contentItemId) {
        return bodyRows.selectCount(Wrappers.<TbContentBody>lambdaQuery()
                .eq(TbContentBody::getWorkspaceId, context.getWorkspaceId())
                .eq(TbContentBody::getContentItemId, contentItemId));
    }

    private byte[] png(int color) throws Exception {
        var image = new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, color);
        var output = new ByteArrayOutputStream();
        assertThat(ImageIO.write(image, "png", output)).isTrue();
        return output.toByteArray();
    }

    private record RevisionCase(com.pip.studio.module.content.model.dto.ContentRevisionWorkspaceDTO base,
            ContentImageEditInputSnapshotDTO input, ContentImageEditCandidateDTO candidate, String requestId) { }

    private ContentImageEditInputSnapshotDTO freezeAfterBarrier(WorkspaceRequestContext context, Fixture fixture,
            CountDownLatch ready, CountDownLatch start) throws InterruptedException {
        ready.countDown();
        if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("concurrent start timeout");
        return new TransactionTemplate(transactions).execute(status ->
                inputs.freezeAndBind(context, fixture.intent(), fixture.frozen()));
    }

    private Fixture prepared(WorkspaceRequestContext context, BigDecimal amount) {
        var brief = briefs.save(context, new CreativeBriefSaveForm(context.getWorkspaceId(), null, null,
                uuid(), null, null, new CreativeBriefInputDTO(CreationEntryEnum.CREATION,
                CreationModeEnum.GENERAL, CreationMethodEnum.INDEPENDENT, CreationContentTypeEnum.ARTICLE,
                "richArticle", null, null, "单图编辑事务资产", null, List.of(), null)));
        var richText = mapper.createObjectNode().put("type", "doc");
        var paragraph = mapper.createObjectNode().put("type", "paragraph");
        paragraph.set("content", mapper.createArrayNode().add(mapper.createObjectNode().put("type", "text")
                .put("text", "真实事务测试正文")));
        richText.set("content", mapper.createArrayNode().add(paragraph));
        var document = new ContentDocumentDTO(3, CreationContentTypeEnum.ARTICLE, "richArticle",
                "单图编辑事务资产", "", "", List.of(), richText);
        var item = revisions.create(context, new ContentRevisionCreateForm(context.getWorkspaceId(),
                brief.briefId(), brief.version(), uuid(), document));
        var base = item.working();
        var target = new ContentImageEditTargetDTO(ContentImageEditOperationEnum.INSERT_INLINE,
                ContentMediaRoleEnum.INLINE, null, null, 0, null);
        var selection = new ContentImageEditSelectionDTO(item.contentItemId(), base.contentBodyId(),
                item.version(), base.bodyVersion(), base.bodyHash(), target);
        var request = new ContentImageEditIntentDTO(context.getWorkspaceId(), selection,
                "绘制一张配图", 1024, 1024, false, uuid());
        var step = new ManagedImageStepInputDTO(1, 1L, "a".repeat(64), request.prompt(), "1024x1024");
        var frozen = new ContentImageEditFrozenInputDTO(1, context.getWorkspaceId(), item.contentItemId(),
                base.contentBodyId(), item.version(), base.bodyVersion(), base.bodyHash(), base.document(),
                target, request.prompt(), 1024, 1024, false, step, quotes.frozenInputHash(step), amount);
        assertThat(documents.hash(documents.encode(base.document()))).isEqualTo(base.bodyHash());
        return new Fixture(request, frozen);
    }

    private WorkspaceRequestContext owner() {
        String name = "image_edit_" + uuid().replace("-", "");
        var form = new UserRegisterForm();
        form.setName(name);
        form.setPassword(cn.hutool.crypto.digest.DigestUtil.md5Hex(uuid()));
        users.register(form);
        var user = userRows.selectOne(Wrappers.<TbUser>lambdaQuery().eq(TbUser::getName, name));
        assertThat(user).isNotNull();
        Long workspaceId = workspaces.findDefaultWorkspaceShell(user.getId()).id();
        return WorkspaceRequestContext.builder().workspaceId(workspaceId).operatorUserId(user.getId())
                .requestSource("test").build();
    }

    private long commandCount(WorkspaceRequestContext context, String requestId) {
        return commandRows.selectCount(Wrappers.<TbCommandRequest>lambdaQuery()
                .eq(TbCommandRequest::getWorkspaceId, context.getWorkspaceId())
                .eq(TbCommandRequest::getOperatorUserId, context.getOperatorUserId())
                .eq(TbCommandRequest::getIdempotencyKey, requestId));
    }

    private static String uuid() { return UUID.randomUUID().toString(); }

    private record Fixture(ContentImageEditIntentDTO intent, ContentImageEditFrozenInputDTO frozen) { }
}
