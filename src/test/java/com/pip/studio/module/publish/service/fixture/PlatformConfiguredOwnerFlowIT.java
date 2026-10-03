package com.pip.studio.module.publish.service.fixture;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.PipStudioApplication;
import com.pip.studio.common.enums.AccountConnectionOperationEnum;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AdminPermissionEnum;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationEntryEnum;
import com.pip.studio.common.enums.CreationMethodEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.common.enums.PlatformEvidenceTypeEnum;
import com.pip.studio.common.enums.PublishProviderStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountIdentityDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleReviewAssessmentDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRuleRefDTO;
import com.pip.studio.module.account.model.form.AccountConnectionPrepareForm;
import com.pip.studio.module.account.model.form.AccountCredentialExecuteForm;
import com.pip.studio.module.account.model.form.AccountCredentialPrepareForm;
import com.pip.studio.module.account.model.form.PlatformAccountRecordSaveForm;
import com.pip.studio.module.account.model.form.PlatformConfigImportForm;
import com.pip.studio.module.account.model.form.PlatformControlledAttemptOutcomeForm;
import com.pip.studio.module.account.model.form.PlatformControlledDraftReceiptForm;
import com.pip.studio.module.account.model.form.PlatformEvidenceSaveForm;
import com.pip.studio.module.account.model.form.PlatformIntegrationAssessmentForm;
import com.pip.studio.module.account.model.form.PlatformIntegrationSubmissionForm;
import com.pip.studio.module.account.model.form.PlatformRuleActivateForm;
import com.pip.studio.module.account.model.form.PlatformRuleCanaryApproveForm;
import com.pip.studio.module.account.model.form.PlatformRuleOfflineCheckForm;
import com.pip.studio.module.account.model.form.PlatformRuleOfflineRunForm;
import com.pip.studio.module.account.model.form.PlatformRuleReviewForm;
import com.pip.studio.module.account.model.form.PlatformRuleReviewSubmissionForm;
import com.pip.studio.module.account.model.form.PlatformRuleVerificationForm;
import com.pip.studio.module.account.model.form.PlatformRuleTestGrantIssueForm;
import com.pip.studio.module.account.model.form.PlatformRuleTestGrantRevokeForm;
import com.pip.studio.module.account.model.form.PlatformTestCatalogControlForm;
import com.pip.studio.module.account.model.form.PlatformTestSceneOpenForm;
import com.pip.studio.module.account.service.AccountConnectionService;
import com.pip.studio.module.account.service.AccountCredentialService;
import com.pip.studio.module.account.service.PlatformAccountIdentityService;
import com.pip.studio.module.account.service.PlatformControlledAttemptOutcomeService;
import com.pip.studio.module.account.service.PlatformControlledDraftReceiptService;
import com.pip.studio.module.account.service.PlatformEvidenceArtifactService;
import com.pip.studio.module.account.service.PlatformEvidenceService;
import com.pip.studio.module.account.service.PlatformIntegrationAssessmentService;
import com.pip.studio.module.account.service.PlatformIntegrationSubmissionService;
import com.pip.studio.module.account.service.PlatformConfigPackageCodec;
import com.pip.studio.module.account.service.PlatformConfigPackageService;
import com.pip.studio.module.account.service.PlatformRuleService;
import com.pip.studio.module.account.service.PlatformRuleActivationService;
import com.pip.studio.module.account.service.PlatformRuleCanaryService;
import com.pip.studio.module.account.service.PlatformRuleOfflineRunService;
import com.pip.studio.module.account.service.PlatformRuleReviewService;
import com.pip.studio.module.account.service.PlatformRuleReviewSubmissionService;
import com.pip.studio.module.account.service.PlatformRuleVerificationService;
import com.pip.studio.module.account.service.PlatformRuleTestGrantService;
import com.pip.studio.module.account.service.PlatformTestControlService;
import com.pip.studio.module.account.service.SocialPlatformCatalogService;
import com.pip.studio.module.admin.entity.TbAdminPermissionGrant;
import com.pip.studio.module.admin.mapper.TbAdminPermissionGrantMapper;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentRevisionDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.form.ContentRevisionCreateForm;
import com.pip.studio.module.content.model.form.ContentRevisionFreezeForm;
import com.pip.studio.module.content.model.form.ContentRevisionSaveForm;
import com.pip.studio.module.content.model.form.CreativeBriefSaveForm;
import com.pip.studio.module.content.service.ContentRevisionService;
import com.pip.studio.module.content.service.CreativeBriefService;
import com.pip.studio.module.execution.model.form.CommandConfirmForm;
import com.pip.studio.module.execution.model.vo.JobVO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.execution.service.JobHandoffArtifactQueryService;
import com.pip.studio.module.execution.model.form.JobArtifactAddForm;
import com.pip.studio.module.external.publish.testecho.fixture.TestEchoSupplier;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointProperties;
import com.pip.studio.module.external.publish.testreview.fixture.TestReviewSupplier;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.publish.model.form.PublishPackageVersionPrepareForm;
import com.pip.studio.module.publish.model.form.PublishPackageVersionReprepareForm;
import com.pip.studio.module.publish.model.form.PublishPlanConfirmForm;
import com.pip.studio.module.publish.model.form.PublishPlanPrepareForm;
import com.pip.studio.module.publish.model.form.PublishHandoffAcknowledgeForm;
import com.pip.studio.module.publish.service.PublishHandoffService;
import com.pip.studio.module.publish.service.PlatformCapabilityQueryService;
import com.pip.studio.module.publish.service.PublishPackagePreparationService;
import com.pip.studio.module.publish.service.PublishPlanConfirmationService;
import com.pip.studio.module.publish.service.PublishPlanResultService;
import com.pip.studio.module.publish.service.PublishPlanService;
import com.pip.studio.module.publish.service.PublishProviderQueryService;
import com.pip.studio.module.publish.model.vo.PublishPlanResultVO;
import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.user.mapper.TbUserMapper;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.model.form.UserRegisterForm;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionSynchronization;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 显式选择的隔离集成资产：真实 Owner、事务、Redis Worker、MinIO 与本地供应商，无收费或真实平台。
 * IT命名避免默认单元测试顺带连库；缺显式隔离配置时在上下文创建前失败，不跳过或回落dev。
 * 同协议资产覆盖受限投递、真实失败/失响应与独立治理；异构链仍需同包补齐，不能据此关闭W4。
 */
@Tag("ownerflow")
@ActiveProfiles({"test", "ownerflow"})
@ContextConfiguration(initializers = OwnerFlowEnvironment.class)
@SpringBootTest(classes = PipStudioApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@Import(HandoffPersistenceFaultConfiguration.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class PlatformConfiguredOwnerFlowIT {
    /** 原队列每次观察最多60秒，每秒一次，不重新发起操作。 */
    private static final Duration JOB_WAIT = Duration.ofSeconds(60);
    private static final Set<String> JOB_TERMINAL = Set.of("completed", "failed", "canceled", "unknown");
    @Autowired private UserService users;
    @Autowired private TbUserMapper userRows;
    @Autowired private TbAdminPermissionGrantMapper permissionRows;
    @Autowired private WorkspaceService workspaces;
    @Autowired private PlatformConfigPackageCodec codec;
    @Autowired private PlatformConfigPackageService configPackages;
    @Autowired private SocialPlatformCatalogService catalog;
    @Autowired private PlatformTestControlService testControl;
    @Autowired private PlatformRuleService rules;
    @Autowired private PlatformControlledDraftReceiptService draftEvidence;
    @Autowired private PlatformControlledAttemptOutcomeService outcomeEvidence;
    @Autowired private PlatformRuleOfflineRunService offlineRuns;
    @Autowired private PlatformEvidenceService evidence;
    @Autowired private PlatformEvidenceArtifactService artifacts;
    @Autowired private PlatformIntegrationSubmissionService submissions;
    @Autowired private PlatformIntegrationAssessmentService assessments;
    @Autowired private PlatformRuleReviewService reviews;
    @Autowired private PlatformRuleReviewSubmissionService reviewSubmissions;
    @Autowired private PlatformRuleVerificationService verifications;
    @Autowired private PlatformRuleCanaryService canaries;
    @Autowired private PlatformRuleActivationService activations;
    @Autowired private PlatformAccountIdentityService identities;
    @Autowired private AccountCredentialService credentials;
    @Autowired private AccountConnectionService connections;
    @Autowired private PlatformRuleTestGrantService testGrants;
    @Autowired private CommandService commands;
    @Autowired private JobService jobs;
    @Autowired private CreativeBriefService briefs;
    @Autowired private ContentRevisionService revisions;
    @Autowired private ImmutableImageService images;
    @Autowired private PublishPlanService plans;
    @Autowired private PublishPackagePreparationService packages;
    @Autowired private PublishPlanConfirmationService confirmations;
    @Autowired private PublishPlanResultService results;
    @Autowired private PublishHandoffService handoffs;
    @Autowired private JobHandoffArtifactQueryService handoffArtifacts;
    @Autowired private PlatformCapabilityQueryService capabilities;
    @Autowired @org.springframework.beans.factory.annotation.Qualifier("ownerFlowSupplier")
    private TestEchoSupplier supplier;
    @Autowired @org.springframework.beans.factory.annotation.Qualifier("ownerFlowAlternateSupplier")
    private TestEchoSupplier alternateSupplier;
    @Autowired private TestReviewSupplier reviewSupplier;
    @Autowired private PublishProviderQueryService providerQueries;
    @Autowired private TestReviewCallbackService reviewCallbacks;
    @Autowired private PlatformProtocolEndpointProperties endpoints;
    @Autowired private ObjectMapper mapper;
    @Autowired private HandoffPersistenceFaultConfiguration.PersistenceFaults persistenceFaults;
    @Autowired private com.pip.studio.module.publish.mapper.TbPublishAttemptMapper attemptRows;
    @Autowired private com.pip.studio.module.publish.mapper.TbPublishReceiptMapper receiptRows;
    @Autowired private com.pip.studio.module.execution.mapper.TbJobMapper jobRows;
    @Autowired private com.pip.studio.module.execution.mapper.TbJobArtifactMapper jobArtifactRows;
    @Autowired private com.pip.studio.module.material.mapper.TbMediaAssetMapper mediaRows;
    @Autowired private com.pip.studio.config.minio.MinioUtils minio;
    @Autowired private com.pip.studio.module.publish.mapper.TbPublishPackageVersionMapper packageVersionRows;
    @Autowired private com.pip.studio.module.account.mapper.TbPlatformRuleTestGrantMapper grantRows;
    @Autowired @org.springframework.beans.factory.annotation.Qualifier("testEchoExecutor")
    private com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutor echoExecutor;

    @Test
    @Timeout(180)
    void runtimeGeneratedTwoPlatformsUseRealOwnerQueueAndSameFrozenWorkWithoutCoreChanges() throws Exception {
        var owner = register("owner");
        var author = register("author");
        var operator = register("operator");
        var outsider = register("outsider");
        grantFoundationDuty(author, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_CONFIG_EDIT);
        grantFoundationDuty(owner, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW,
                AdminPermissionEnum.SOCIAL_PLATFORM_RULE_ACTIVATE);
        grantFoundationDuty(operator, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW);
        Long workspaceId = workspaces.findDefaultWorkspaceShell(owner.userId()).id();
        var ownerContext = context(workspaceId, owner);
        workspaces.addMember(ownerContext, operator.userId(), "operator");
        var publishing = context(workspaceId, operator);
        assertThatThrownBy(() -> workspaces.requirePermission(workspaceId, operator.userId(), WorkspacePermissionEnum.ACCOUNT_MANAGE))
                .isInstanceOf(BusinessException.class);
        var frozen = freezeWork(ownerContext);
        int beforeEffects = supplier.committedEffects();
        for (boolean beta : List.of(false, true)) {
            long deadline = System.nanoTime() + JOB_WAIT.toNanos();
            String platformKey = "test_echo_" + UUID.randomUUID().toString().replace("-", "");
            String json = beta ? TestEchoConfigPackages.beta(codec, platformKey, OwnerFlowEnvironment.ENDPOINT_PROFILE)
                    : TestEchoConfigPackages.alpha(codec, platformKey, OwnerFlowEnvironment.ENDPOINT_PROFILE);
            var preview = configPackages.preview(author, json);
            assertThat(preview.importAllowed()).isTrue();
            assertThat(preview.requiresDependencyAcceptance()).isFalse();
            var imported = configPackages.importDrafts(author, new PlatformConfigImportForm(preview.packageJson(), uuid(),
                    preview.previewHash(), false, "隔离协议配置导入"));
            var draft = imported.rules().getFirst();
            var platform = catalog.platform(platformKey);
            assertThat(platform.status()).isEqualTo("disabled");
            assertThat(platform.allowAddAccount()).isFalse();
            testControl.controlPlatform(owner, new PlatformTestCatalogControlForm(platformKey, platform.version(), true,
                    "仅开放本次隔离测试目录"));
            var rule = rules.rule(draft.ruleBundleId());
            assertThat(rule.status()).isEqualTo("draft");
            var account = identities.saveRecord(ownerContext, new PlatformAccountRecordSaveForm(workspaceId, null, null,
                    platformKey, "隔离协议账号", "external_" + uuid().replace("-", ""), "editor"));
            var connected = connect(ownerContext, account, rule, deadline);
            int requestCount = supplier.records().size();
            assertThatThrownBy(() -> identities.snapshot(context(workspaceId, outsider), connected.id()))
                    .isInstanceOf(BusinessException.class);
            assertThat(supplier.records()).hasSize(requestCount);
            var scene = catalog.scene(rule.sceneKey());
            var grant = testGrants.issue(operator, new PlatformRuleTestGrantIssueForm(uuid(), workspaceId, connected.id(),
                    scene.sceneKey(), rule.ruleBundleId(), scene.version(), rule.version(), rule.ruleHash(),
                    LocalDateTime.now(ZoneOffset.UTC).plusMinutes(10), "真实受限隔离投递"));
            var plan = plans.prepare(publishing, new PublishPlanPrepareForm(workspaceId, uuid(), frozen.contentBodyId(),
                    frozen.bodyHash(), List.of(new PublishPlanPrepareForm.Target(connected.id(), connected.identityVersion(),
                    scene.sceneKey(), scene.version(), grant.id()))));
            var target = plan.targets().getFirst();
            var prepared = packages.prepare(publishing, new PublishPackageVersionPrepareForm(workspaceId, target.targetId(),
                    target.version(), "{\"fields\":{\"author\":\"editor\"}}", null, null, null, null));
            var reviewed = packages.review(publishing, target.targetId(), Long.valueOf(prepared.packageVersionId()));
            assertThat(reviewed.status()).isEqualTo("ready");
            assertThat(reviewed.executionContractHash()).isNotBlank();
            assertThat(reviewed.images()).hasSize(1);
            var ready = plans.detail(publishing, plan.planId());
            var confirmedTarget = ready.targets().getFirst();
            var confirmForm = new PublishPlanConfirmForm(workspaceId, ready.planId(), ready.version(), uuid(),
                    List.of(new PublishPlanConfirmForm.Target(confirmedTarget.targetId(), confirmedTarget.version(),
                            Long.valueOf(reviewed.packageVersionId()), reviewed.payloadHash(), grant.id(),
                            reviewed.executionContractHash())));
            var confirmed = confirmations.confirm(publishing, confirmForm);
            var job = confirmed.jobs().getFirst();
            var terminal = waitForOriginalJob(publishing, Long.valueOf(job.jobId()), Long.valueOf(confirmed.commandId()), connected.id(), deadline);
            assertThat(terminal.getStatus()).isEqualTo("completed");
            var result = results.result(publishing, plan.planId()).targets().getFirst();
            assertThat(result.resultStatus()).isEqualTo("draftSaved");
            assertThat(result.attemptId()).isNotBlank();
            assertThat(result.externalRefId()).startsWith("echo-draft:");
            assertThat(result.deliveryAction()).isEqualTo("saveDraft");
            int effectsAfter = supplier.committedEffects();
            assertThat(confirmations.confirm(publishing, confirmForm).jobs().getFirst().jobId()).isEqualTo(job.jobId());
            assertThat(supplier.committedEffects()).isEqualTo(effectsAfter);
            assertThat(revisions.detail(ownerContext, frozen.contentBodyId()).bodyHash()).isEqualTo(frozen.bodyHash());
            var recorded = supplier.records().stream().filter(record -> platformKey.equals(record.platformKey())).toList();
            assertThat(recorded).hasSize(3).allMatch(record -> record.workspaceId() == workspaceId && record.accountId() == connected.id()
                    && record.authenticated());
            // 连接验证前后身份版本可变化；上传和投稿必须使用冻结包中的验证后身份。
            assertThat(recorded.stream().filter(record -> !record.path().endsWith("/connection")).toList())
                    .allMatch(record -> record.identityVersion() == connected.identityVersion()
                            && record.authVersion() == connected.authVersion() && record.idempotencyKey() != null);
        }
        assertThat(supplier.committedEffects() - beforeEffects).isEqualTo(4);
    }

    @Test
    @Timeout(180)
    void supplierOutcomesFeedIndependentGovernanceBeforeOrdinarySceneCanPrepare() throws Exception {
        governedEchoFixture(false);
    }

    /** 升级资产复用原独立治理、原Owner与HTTP链；兼容1～2仅用于专用升级规则。 */
    GovernedEchoFixture governedEchoFixture(boolean upgradeCompatible) throws Exception {
        return governedEchoFixture(upgradeCompatible, null);
    }

    /** 新绑定复用原人员/空间/账号/母稿；规则仍逐项走独立治理，不直接改生效指针。 */
    private GovernedEchoFixture governedEchoFixture(boolean upgradeCompatible, GovernedEchoFixture previous) throws Exception {
        var actors = previous == null ? new GovernanceActors(register("governance_owner"), register("governance_author"),
                register("governance_operator"), register("governance_reviewer"), register("governance_verifier"),
                register("governance_approver")) : previous.actors();
        var owner = actors.owner();
        var author = actors.author();
        var operator = actors.operator();
        var reviewer = actors.reviewer();
        var verifier = actors.verifier();
        var approver = actors.approver();
        var supplier = previous == null ? this.supplier : alternateSupplier;
        String profile = previous == null ? OwnerFlowEnvironment.ENDPOINT_PROFILE : OwnerFlowEnvironment.ALTERNATE_ENDPOINT_PROFILE;
        if (previous == null) {
            grantFoundationDuty(author, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_CONFIG_EDIT,
                    AdminPermissionEnum.SOCIAL_PLATFORM_EVIDENCE_EDIT, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW);
            grantFoundationDuty(operator, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW);
            grantFoundationDuty(reviewer, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW);
            grantFoundationDuty(verifier, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW,
                    AdminPermissionEnum.SOCIAL_PLATFORM_RULE_ACTIVATE);
            grantFoundationDuty(approver, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW,
                    AdminPermissionEnum.SOCIAL_PLATFORM_RULE_ACTIVATE);
        }
        Long workspaceId = workspaces.findDefaultWorkspaceShell(owner.userId()).id();
        var ownerContext = context(workspaceId, owner);
        for (var member : previous == null ? List.of(author, operator, reviewer, verifier, approver) : List.<CurrentUserIdentity>of()) {
            workspaces.addMember(ownerContext, member.userId(), "operator");
        }
        var publishing = context(workspaceId, operator);
        long deadline = System.nanoTime() + JOB_WAIT.toNanos();
        String platformKey = previous == null ? "test_echo_" + uuid().replace("-", "") : previous.account().platformKey();
        String packageJson = upgradeCompatible
                ? TestEchoConfigPackages.upgradeCompatibleBeta(codec, platformKey, profile)
                : TestEchoConfigPackages.beta(codec, platformKey, profile);
        var preview = configPackages.preview(author, packageJson);
        var imported = configPackages.importDrafts(author, new PlatformConfigImportForm(preview.packageJson(), uuid(),
                preview.previewHash(), false, "隔离双向治理资产"));
        var platform = catalog.platform(platformKey);
        if (previous == null) testControl.controlPlatform(approver, new PlatformTestCatalogControlForm(platformKey, platform.version(), true,
                "隔离测试目录"));
        var rule = rules.rule(imported.rules().getFirst().ruleBundleId());
        var account = previous == null ? identities.saveRecord(ownerContext, new PlatformAccountRecordSaveForm(workspaceId, null, null,
                platformKey, "治理资产账号", "external_" + uuid().replace("-", ""), "editor")) : identities.snapshot(ownerContext, previous.account().id());
        var connected = connect(ownerContext, account, rule, deadline);
        var scene = catalog.scene(rule.sceneKey());
        var grant = testGrants.issue(operator, new PlatformRuleTestGrantIssueForm(uuid(), workspaceId, connected.id(),
                scene.sceneKey(), rule.ruleBundleId(), scene.version(), rule.version(), rule.ruleHash(),
                LocalDateTime.now(ZoneOffset.UTC).plusMinutes(10), "隔离成功/异常观察"));
        var successWork = freezeWork(ownerContext);
        var rejectedWork = freezeWork(ownerContext, "[test:fail]");
        var unknownWork = freezeWork(ownerContext, "[test:unknown]");
        int effectsBefore = supplier.committedEffects();
        var success = deliver(publishing, connected, rule, grant.id(), successWork, "draftSaved", deadline).result();
        var rejected = deliver(publishing, connected, rule, grant.id(), rejectedWork, "failed", deadline).result();
        var unknownDelivery = deliver(publishing, connected, rule, grant.id(), unknownWork, "unknown", deadline);
        var unknown = unknownDelivery.result();
        assertThat(unknown.claimVersion()).isNotBlank();
        assertThat(unknown.externalRefId()).isNullOrEmpty();
        assertThat(supplier.records().stream().filter(record -> platformKey.equals(record.platformKey())
                && record.path().endsWith("/drafts")).toList()).hasSize(3);
        assertThat(supplier.committedEffects() - effectsBefore).isEqualTo(5);
        assertThat(revisions.detail(ownerContext, unknownWork.contentBodyId()).bodyHash()).isEqualTo(unknownWork.bodyHash());

        var fields = mapper.createObjectNode().put("title", "隔离字段").put("content", "合成字段样例").put("author", "editor");
        var validMedia = mapper.createObjectNode();
        validMedia.putArray("cover").addObject().put("contentType", "image/png").put("sizeBytes", 1024)
                .put("width", 640).put("height", 480);
        var offline = offlineRuns.record(author, new PlatformRuleOfflineRunForm(uuid(),
                new PlatformRuleOfflineCheckForm(rule.sceneKey(), rule.ruleBundleId(), scene.version(), rule.version(), rule.ruleHash(),
                        List.of(new PlatformRuleOfflineCheckForm.Sample("合法字段与图片", fields, true, validMedia, true),
                                new PlatformRuleOfflineCheckForm.Sample("缺字段和必填封面", mapper.createObjectNode(), false,
                                        mapper.createObjectNode(), false)))));
        assertThat(offline.result().passed()).isTrue();
        var official = evidence.append(author, new PlatformEvidenceSaveForm(rule.sceneKey(), rule.ruleBundleId(),
                PlatformEvidenceTypeEnum.OFFICIAL_DOCUMENT, "https://ownerflow.example.test/echo/v1/spec", Instant.now(),
                "本地隔离供应商协议规范；非真实第三方官方资料，不授权生产平台", "", scene.version(), rule.version(), rule.ruleHash(),
                "仅校验隔离协议的治理边界"));
        var successRun = draftEvidence.record(author, new PlatformControlledDraftReceiptForm(uuid(), workspaceId,
                Long.valueOf(success.attemptId()), grant.id(), rule.sceneKey(), rule.ruleBundleId(), scene.version(), rule.version(),
                rule.ruleHash(), "实际隔离HTTP草稿观察"));
        var failedRun = outcomeEvidence.record(author, new PlatformControlledAttemptOutcomeForm(uuid(), workspaceId,
                Long.valueOf(rejected.attemptId()), rule.sceneKey(), rule.ruleBundleId(), scene.version(), rule.version(), rule.ruleHash()));
        var unknownRun = outcomeEvidence.record(author, new PlatformControlledAttemptOutcomeForm(uuid(), workspaceId,
                Long.valueOf(unknown.attemptId()), rule.sceneKey(), rule.ruleBundleId(), scene.version(), rule.version(), rule.ruleHash()));
        assertThat(failedRun.outcome().attemptStatus()).isEqualTo("failed");
        assertThat(unknownRun.outcome().attemptStatus()).isEqualTo("unknown");

        // 原件来自本次实际调用记录及Owner定位，不伪称真实平台截图或生产联调材料。
        var original = artifacts.upload(author, workspaceId, uuid(), observationArtifact(platformKey, success, rejected, unknown, supplier));
        String applicationHash = cn.hutool.crypto.digest.DigestUtil.sha256Hex(connected.externalAccountId());
        var successSubmission = submissions.submit(author, new PlatformIntegrationSubmissionForm(uuid(), workspaceId,
                rule.sceneKey(), rule.ruleBundleId(), scene.version(), rule.version(), rule.ruleHash(), successRun.id(),
                "accountInspection", "draftVisible", original.sha256(), String.valueOf(original.id()), applicationHash,
                "serverWorker", LocalDateTime.now(ZoneOffset.UTC), "仅本地供应商/真实Owner观察，非生产平台验收"));
        var unknownSubmission = submissions.submit(author, new PlatformIntegrationSubmissionForm(uuid(), workspaceId,
                rule.sceneKey(), rule.ruleBundleId(), scene.version(), rule.version(), rule.ruleHash(), unknownRun.id(),
                "accountInspection", "unresolved", original.sha256(), String.valueOf(original.id()), applicationHash,
                "serverWorker", LocalDateTime.now(ZoneOffset.UTC), "供应商副作用已记录但响应丢失，本地仍为unknown"));
        assertThat(submissions.byRequest(author, workspaceId, successSubmission.requestId()).id()).isEqualTo(successSubmission.id());
        var opinionIds = new LinkedHashMap<String, Long>();
        for (String scope : List.of("accountIdentity", "applicationAuthorization", "fieldsAndMedia", "failureOrUnknown", "workerDeployment")) {
            Long submissionId = "failureOrUnknown".equals(scope) ? unknownSubmission.id() : successSubmission.id();
            var form = new PlatformIntegrationAssessmentForm(uuid(), workspaceId, submissionId, scene.version(), rule.version(),
                    rule.ruleHash(), scope, "corroborated", "独立核对本地协议原件与真实Owner事实，不代表生产可用");
            int before = supplier.records().size();
            assertThatThrownBy(() -> assessments.assess(author, form)).isInstanceOf(BusinessException.class);
            assertThat(supplier.records()).hasSize(before);
            var opinion = assessments.assess(reviewer, form);
            assertThat(assessments.byRequest(reviewer, workspaceId, opinion.requestId()).id()).isEqualTo(opinion.id());
            opinionIds.put(scope, opinion.id());
        }
        var reviewForm = new PlatformRuleReviewForm(uuid(), workspaceId, rule.sceneKey(), rule.ruleBundleId(), scene.version(),
                rule.version(), rule.ruleHash(), "recommendApproval", offline.id(), successRun.id(), List.of(official.id()),
                new PlatformRuleReviewAssessmentDTO("仅隔离账号与应用", "PNG封面与格式2规则", "实际拒绝与失响应",
                        "真实Redis Worker/租约", ""), "仅推荐隔离场景，不开放真实平台");
        assertThatThrownBy(() -> reviews.record(author, reviewForm)).isInstanceOf(BusinessException.class);
        var review = reviews.record(reviewer, reviewForm);
        var transition = reviewSubmissions.submit(author, new PlatformRuleReviewSubmissionForm(uuid(), workspaceId,
                rule.sceneKey(), rule.ruleBundleId(), scene.version(), rule.version(), rule.ruleHash(), review.id(), "独立意见齐全后送审"));
        var inReview = rules.rule(rule.ruleBundleId());
        assertThat(inReview.status()).isEqualTo("inReview");
        var verificationForm = new PlatformRuleVerificationForm(uuid(), workspaceId, rule.sceneKey(), rule.ruleBundleId(),
                scene.version(), inReview.version(), rule.ruleHash(), transition.id(), official.id(), opinionIds, null,
                LocalDateTime.now(ZoneOffset.UTC).plusMinutes(5), "独立核对五类隔离材料", "仅隔离测试资格");
        assertThatThrownBy(() -> verifications.verify(reviewer, verificationForm)).isInstanceOf(BusinessException.class);
        var verification = verifications.verify(verifier, verificationForm);
        var validated = rules.rule(rule.ruleBundleId());
        var canaryForm = new PlatformRuleCanaryApproveForm(workspaceId, rule.sceneKey(), rule.ruleBundleId(), verification.id(),
                connected.id(), scene.version(), validated.version(), rule.ruleHash(), uuid(), "仅原验证账号灰度");
        assertThatThrownBy(() -> canaries.approve(verifier, canaryForm)).isInstanceOf(BusinessException.class);
        canaries.approve(approver, canaryForm);
        var canaryRule = rules.rule(rule.ruleBundleId());
        var canaryScene = catalog.scene(rule.sceneKey());
        var activated = activations.activate(approver, new PlatformRuleActivateForm(rule.sceneKey(), rule.ruleBundleId(),
                verification.id(), canaryScene.version(), canaryRule.version(), rule.ruleHash(), uuid(), "隔离规则生效", null));
        if (previous == null) assertThat(activated.scene().disabled()).isTrue();
        var opened = activated.scene().disabled() ? testControl.openScene(approver,
                new PlatformTestSceneOpenForm(rule.sceneKey(), activated.scene().version(),
                        rule.ruleBundleId(), rule.ruleHash(), "独立治理后开放测试场景")) : activated.scene();
        assertThat(opened.disabled()).isFalse();
        int beforeOrdinary = supplier.records().size();
        var ordinaryWork = previous == null ? freezeWork(ownerContext, "治理后普通准备") : previous.frozen();
        var ordinary = plans.prepare(publishing, new PublishPlanPrepareForm(workspaceId, uuid(), ordinaryWork.contentBodyId(),
                ordinaryWork.bodyHash(), List.of(new PublishPlanPrepareForm.Target(connected.id(), connected.identityVersion(),
                opened.sceneKey(), opened.version(), null))));
        assertThat(ordinary.targets()).hasSize(1);
        assertThat(supplier.records()).hasSize(beforeOrdinary);
        var ordinaryTarget = ordinary.targets().getFirst();
        var ordinaryPrepare = new PublishPackageVersionPrepareForm(workspaceId, ordinaryTarget.targetId(), ordinaryTarget.version(),
                "{\"fields\":{\"author\":\"editor\"}}", null, null, null, null);
        var originalPackage = packages.prepare(publishing, ordinaryPrepare);
        Long originalVersionId = Long.valueOf(originalPackage.packageVersionId());
        var originalPreview = packages.previewArticle(publishing, ordinaryTarget.targetId(), originalVersionId);
        var originalReview = packages.review(publishing, ordinaryTarget.targetId(), originalVersionId);
        var originalReady = plans.detail(publishing, ordinary.planId());
        var originalReadyTarget = originalReady.targets().getFirst();
        var originalConfirmation = new PublishPlanConfirmForm(workspaceId, ordinary.planId(), originalReady.version(), uuid(),
                List.of(new PublishPlanConfirmForm.Target(originalReadyTarget.targetId(), originalReadyTarget.version(),
                        originalVersionId, originalReview.payloadHash(), null, originalReview.executionContractHash())));
        long originalVersionCount = packageVersionCount(workspaceId, ordinaryTarget.targetId());
        assertThatThrownBy(() -> packages.prepare(publishing, ordinaryPrepare)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> packages.reprepare(publishing, new PublishPackageVersionReprepareForm(workspaceId,
                originalReadyTarget.targetId(), originalReadyTarget.version(), originalVersionId, ordinaryPrepare.payloadJson())))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.PUBLISH_PLAN_INVALID.getCode());
        assertThat(packageVersionCount(workspaceId, ordinaryTarget.targetId())).isEqualTo(originalVersionCount);
        assertThat(packages.currentVersion(publishing, ordinaryTarget.targetId()).packageVersionId()).isEqualTo(originalPackage.packageVersionId());
        assertThat(plans.detail(publishing, ordinary.planId()).targets().getFirst().version()).isEqualTo(originalReadyTarget.version());
        assertThat(packages.previewArticle(publishing, ordinaryTarget.targetId(), originalVersionId)).isEqualTo(originalPreview);
        assertThat(supplier.records()).hasSize(beforeOrdinary);

        var beforeRotation = connections.state(ownerContext, connected.id());
        var rotation = credentials.prepare(ownerContext, new AccountCredentialPrepareForm(workspaceId, connected.id(),
                beforeRotation.account().identityVersion(), beforeRotation.account().authVersion(),
                beforeRotation.credential().credentialVersion(), uuid(), rule.sceneKey(), rule.ruleBundleId(), rule.ruleHash()));
        confirmAccountIntent(ownerContext, rotation.commandId());
        var rotated = credentials.execute(ownerContext, new AccountCredentialExecuteForm(workspaceId, rotation.commandId(),
                "test-secret:" + connected.externalAccountId()));
        var unverified = identities.snapshot(ownerContext, connected.id());
        assertThat(unverified.identityBinding()).isEqualTo("userReported");
        assertThat(unverified.identityVersion()).isGreaterThan(connected.identityVersion());
        assertThatThrownBy(() -> confirmations.confirm(publishing, originalConfirmation)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> packages.reprepare(publishing, new PublishPackageVersionReprepareForm(workspaceId,
                originalReadyTarget.targetId(), originalReadyTarget.version(), originalVersionId, ordinaryPrepare.payloadJson())))
                .isInstanceOf(BusinessException.class);
        assertThat(supplier.records()).hasSize(beforeOrdinary);
        var reverified = verifyStoredCredential(ownerContext, unverified, rule, rotated.credentialVersion(), "draft.write",
                System.nanoTime() + JOB_WAIT.toNanos());
        int afterVerification = supplier.records().size();
        var currentScene = catalog.scene(rule.sceneKey());
        var refreshedPlan = plans.prepare(publishing, new PublishPlanPrepareForm(workspaceId, uuid(), ordinaryWork.contentBodyId(),
                ordinaryWork.bodyHash(), List.of(new PublishPlanPrepareForm.Target(reverified.id(), reverified.identityVersion(),
                        currentScene.sceneKey(), currentScene.version(), null))));
        var refreshedTarget = refreshedPlan.targets().getFirst();
        var refreshedPackage = packages.prepare(publishing, new PublishPackageVersionPrepareForm(workspaceId,
                refreshedTarget.targetId(), refreshedTarget.version(), ordinaryPrepare.payloadJson(), null, null, null, null));
        assertThat(refreshedPackage.packageVersionId()).isNotEqualTo(originalPackage.packageVersionId());
        assertThat(refreshedPackage.payloadHash()).isEqualTo(originalPackage.payloadHash());
        assertThat(refreshedPackage.executionContractHash()).isNotEqualTo(originalPackage.executionContractHash());
        assertThat(packageVersionCount(workspaceId, ordinaryTarget.targetId())).isEqualTo(originalVersionCount);
        assertThat(packages.previewArticle(publishing, ordinaryTarget.targetId(), originalVersionId)).isEqualTo(originalPreview);
        assertThat(revisions.detail(ownerContext, ordinaryWork.contentBodyId()).bodyHash()).isEqualTo(ordinaryWork.bodyHash());
        assertThatThrownBy(() -> confirmations.confirm(publishing, originalConfirmation)).isInstanceOf(BusinessException.class);
        assertThat(supplier.records()).hasSize(afterVerification);
        assertThat(results.result(publishing, ordinary.planId()).targets().getFirst().attemptId()).isNull();
        // 历史unknown保持原Attempt和占用代次；治理晋级也不能把它变成成功或自动补发。
        var originalUnknown = results.result(publishing, unknownDelivery.planId()).targets().getFirst();
        assertThat(originalUnknown.resultStatus()).isEqualTo("unknown");
        assertThat(originalUnknown.attemptId()).isEqualTo(unknown.attemptId());
        assertThat(originalUnknown.claimVersion()).isEqualTo(unknown.claimVersion());
        assertThat(supplier.records()).hasSize(afterVerification);
        var freshReady = plans.detail(publishing, refreshedPlan.planId());
        var freshReadyTarget = freshReady.targets().getFirst();
        var freshConfirmation = new PublishPlanConfirmForm(workspaceId, freshReady.planId(), freshReady.version(), uuid(),
                List.of(new PublishPlanConfirmForm.Target(freshReadyTarget.targetId(), freshReadyTarget.version(),
                        Long.valueOf(refreshedPackage.packageVersionId()), refreshedPackage.payloadHash(), null,
                        refreshedPackage.executionContractHash())));
        return new GovernedEchoFixture(publishing, ownerContext, reverified, rules.rule(rule.ruleBundleId()), ordinaryWork,
                new PreparedDelivery(freshReady.planId(), freshConfirmation), refreshedPackage, actors);
    }

    record GovernedEchoFixture(WorkspaceRequestContext context, WorkspaceRequestContext ownerContext,
            PlatformAccountIdentityDTO account, PlatformSceneRuleRefDTO rule, ContentRevisionDTO frozen,
            PreparedDelivery prepared, com.pip.studio.module.publish.model.vo.PublishPackageVersionVO version,
            GovernanceActors actors) {}

    record GovernanceActors(CurrentUserIdentity owner, CurrentUserIdentity author, CurrentUserIdentity operator,
            CurrentUserIdentity reviewer, CurrentUserIdentity verifier, CurrentUserIdentity approver) {}

    @Test
    @Timeout(180)
    void compatibleEndpointBindingChangeKeepsOriginalPayloadButRequiresNewExecutionContract() throws Exception {
        var fixture = governedEchoFixture(false);
        var context = fixture.context();
        var originalTarget = plans.detail(context, fixture.prepared().planId()).targets().getFirst();
        Long versionId = Long.valueOf(fixture.version().packageVersionId());
        var originalPreview = packages.previewArticle(context, originalTarget.targetId(), versionId);
        var originalVersion = packageVersionRows.selectById(versionId);
        long versionCount = packageVersionCount(context.getWorkspaceId(), originalTarget.targetId());
        int originalCalls = supplier.records().size();
        int originalEffects = supplier.committedEffects();
        var endpoint = endpoints.getEndpoints().get(OwnerFlowEnvironment.ENDPOINT_PROFILE);
        String originalUri = endpoint.getBaseUri();
        endpoint.setBaseUri(alternateSupplier.baseUri().toString());
        try {
            assertThatThrownBy(() -> confirmations.confirm(context, fixture.prepared().confirmation()))
                    .isInstanceOf(BusinessException.class);
            assertThat(supplier.records()).hasSize(originalCalls);
            assertThat(alternateSupplier.records()).isEmpty();
            var reconnected = connect(fixture.ownerContext(), fixture.account(), fixture.rule(),
                    System.nanoTime() + JOB_WAIT.toNanos());
            int verificationCalls = alternateSupplier.records().size();
            assertThat(verificationCalls).isPositive();
            var currentScene = catalog.scene(fixture.rule().sceneKey());
            var plan = plans.prepare(context, new PublishPlanPrepareForm(context.getWorkspaceId(), uuid(),
                    fixture.frozen().contentBodyId(), fixture.frozen().bodyHash(),
                    List.of(new PublishPlanPrepareForm.Target(reconnected.id(), reconnected.identityVersion(),
                            currentScene.sceneKey(), currentScene.version(), null))));
            var target = plan.targets().getFirst();
            var prepared = packages.prepare(context, new PublishPackageVersionPrepareForm(context.getWorkspaceId(),
                    target.targetId(), target.version(), "{\"fields\":{\"author\":\"editor\"}}", null, null, null, null));
            var changedVersion = packageVersionRows.selectById(Long.valueOf(prepared.packageVersionId()));
            assertThat(prepared.payloadHash()).isEqualTo(fixture.version().payloadHash());
            assertThat(changedVersion.getMediaManifestJson()).isEqualTo(originalVersion.getMediaManifestJson());
            assertThat(prepared.executionContractHash()).isNotEqualTo(fixture.version().executionContractHash());
            assertThat(packageVersionCount(context.getWorkspaceId(), originalTarget.targetId())).isEqualTo(versionCount);
            assertThat(packages.previewArticle(context, originalTarget.targetId(), versionId)).isEqualTo(originalPreview);
            assertThatThrownBy(() -> confirmations.confirm(context, fixture.prepared().confirmation()))
                    .isInstanceOf(BusinessException.class);
            assertThat(revisions.detail(fixture.ownerContext(), fixture.frozen().contentBodyId()).bodyHash()).isEqualTo(fixture.frozen().bodyHash());
            assertThat(supplier.records()).hasSize(originalCalls);
            assertThat(supplier.committedEffects()).isEqualTo(originalEffects);
            assertThat(alternateSupplier.records()).hasSize(verificationCalls);
            assertThat(alternateSupplier.committedEffects()).isZero();
        } finally {
            endpoint.setBaseUri(originalUri);
        }
    }

    @Test
    @Timeout(300)
    void independentlyGovernedNewBindingPreservesMotherWorkAndRetiresOriginalRule() throws Exception {
        var original = governedEchoFixture(false);
        var originalScene = catalog.scene(original.rule().sceneKey());
        var target = original.prepared().confirmation().targets().getFirst();
        var originalVersion = packageVersionRows.selectById(target.packageVersionId());
        var originalPreview = packages.previewArticle(original.context(), target.targetId(), target.packageVersionId());
        var changed = governedEchoFixture(false, original);
        var currentScene = catalog.scene(changed.rule().sceneKey());
        var changedVersion = packageVersionRows.selectById(Long.valueOf(changed.version().packageVersionId()));
        assertThat(changed.account().id()).isEqualTo(original.account().id());
        assertThat(changed.frozen().contentBodyId()).isEqualTo(original.frozen().contentBodyId());
        assertThat(changed.frozen().bodyHash()).isEqualTo(original.frozen().bodyHash());
        assertThat(changed.rule().ruleBundleId()).isNotEqualTo(original.rule().ruleBundleId());
        assertThat(changed.rule().spec().protocolBinding().endpointProfileKey()).isEqualTo(OwnerFlowEnvironment.ALTERNATE_ENDPOINT_PROFILE);
        assertThat(original.rule().spec().protocolBinding().endpointProfileKey()).isEqualTo(OwnerFlowEnvironment.ENDPOINT_PROFILE);
        assertThat(currentScene.version()).isGreaterThan(originalScene.version());
        assertThat(currentScene.currentRuleBundleId()).isEqualTo(changed.rule().ruleBundleId());
        assertThat(rules.rule(original.rule().ruleBundleId()).status()).isEqualTo("retired");
        assertThat(changed.version().payloadHash()).isEqualTo(original.version().payloadHash());
        assertThat(changedVersion.getMediaManifestJson()).isEqualTo(originalVersion.getMediaManifestJson());
        assertThat(changed.version().executionContractHash()).isNotEqualTo(original.version().executionContractHash());
        assertThat(changedVersion.getProtocolBindingSnapshotJson()).isNotEqualTo(originalVersion.getProtocolBindingSnapshotJson());
        assertThat(packageVersionRows.selectById(originalVersion.getId()).getProtocolBindingSnapshotJson())
                .isEqualTo(originalVersion.getProtocolBindingSnapshotJson());
        int originalCalls = supplier.records().size();
        int newCalls = alternateSupplier.records().size();
        int originalEffects = supplier.committedEffects();
        int newEffects = alternateSupplier.committedEffects();
        assertThat(newCalls).isPositive();
        assertThatThrownBy(() -> confirmations.confirm(original.context(), original.prepared().confirmation()))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> packages.reprepare(original.context(), new PublishPackageVersionReprepareForm(
                original.context().getWorkspaceId(), target.targetId(), target.expectedTargetVersion(), target.packageVersionId(),
                "{\"fields\":{\"author\":\"editor\"}}"))).isInstanceOf(BusinessException.class);
        assertThat(packages.previewArticle(original.context(), target.targetId(), target.packageVersionId())).isEqualTo(originalPreview);
        assertThat(revisions.detail(original.ownerContext(), original.frozen().contentBodyId()).bodyHash()).isEqualTo(original.frozen().bodyHash());
        assertThat(supplier.records()).hasSize(originalCalls);
        assertThat(alternateSupplier.records()).hasSize(newCalls);
        assertThat(supplier.committedEffects()).isEqualTo(originalEffects);
        assertThat(alternateSupplier.committedEffects()).isEqualTo(newEffects);
    }

    @Test
    @Timeout(180)
    void reviewedPackageCannotConfirmAfterEndpointOrCredentialChanges() throws Exception {
        var owner = register("invalidation_owner");
        var author = register("invalidation_author");
        var operator = register("invalidation_operator");
        grantFoundationDuty(owner, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_ACTIVATE);
        grantFoundationDuty(author, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_CONFIG_EDIT);
        grantFoundationDuty(operator, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW);
        Long workspaceId = workspaces.findDefaultWorkspaceShell(owner.userId()).id();
        var ownerContext = context(workspaceId, owner);
        workspaces.addMember(ownerContext, operator.userId(), "operator");
        var publishing = context(workspaceId, operator);
        String platformKey = "test_echo_" + uuid().replace("-", "");
        var preview = configPackages.preview(author, TestEchoConfigPackages.alpha(codec, platformKey, OwnerFlowEnvironment.ENDPOINT_PROFILE));
        var imported = configPackages.importDrafts(author, new PlatformConfigImportForm(preview.packageJson(), uuid(),
                preview.previewHash(), false, "原目标失效资产"));
        var platform = catalog.platform(platformKey);
        testControl.controlPlatform(owner, new PlatformTestCatalogControlForm(platformKey, platform.version(), true, "隔离目录"));
        var rule = rules.rule(imported.rules().getFirst().ruleBundleId());
        var account = identities.saveRecord(ownerContext, new PlatformAccountRecordSaveForm(workspaceId, null, null,
                platformKey, "原目标账号", "external_" + uuid().replace("-", ""), "editor"));
        var connected = connect(ownerContext, account, rule, System.nanoTime() + JOB_WAIT.toNanos());
        var scene = catalog.scene(rule.sceneKey());
        var grant = testGrants.issue(operator, new PlatformRuleTestGrantIssueForm(uuid(), workspaceId, connected.id(),
                scene.sceneKey(), rule.ruleBundleId(), scene.version(), rule.version(), rule.ruleHash(),
                LocalDateTime.now(ZoneOffset.UTC).plusMinutes(10), "原目标失效资产"));
        var frozen = freezeWork(ownerContext);
        var prepared = prepareDelivery(publishing, connected, rule, grant.id(), frozen);
        int requestCount = supplier.records().size();
        int effectCount = supplier.committedEffects();
        var endpoint = endpoints.getEndpoints().get(OwnerFlowEnvironment.ENDPOINT_PROFILE);
        String originalUri = endpoint.getBaseUri();
        endpoint.setEnabled(false);
        try {
            assertThatThrownBy(() -> confirmations.confirm(publishing, prepared.confirmation())).isInstanceOf(BusinessException.class);
            assertThat(supplier.records()).hasSize(requestCount);
        } finally {
            endpoint.setEnabled(true);
        }
        try (var replacement = new TestEchoSupplier(mapper)) {
            endpoint.setBaseUri(replacement.baseUri().toString());
            try {
                assertThatThrownBy(() -> confirmations.confirm(publishing, prepared.confirmation())).isInstanceOf(BusinessException.class);
                assertThat(replacement.records()).isEmpty();
                assertThat(supplier.records()).hasSize(requestCount);
            } finally {
                endpoint.setBaseUri(originalUri);
            }
        }
        var current = identities.snapshot(ownerContext, connected.id());
        var oldCredential = connections.state(ownerContext, connected.id()).credential();
        var rotation = credentials.prepare(ownerContext, new AccountCredentialPrepareForm(workspaceId, connected.id(),
                current.identityVersion(), current.authVersion(), oldCredential.credentialVersion(), uuid(),
                rule.sceneKey(), rule.ruleBundleId(), rule.ruleHash()));
        confirmAccountIntent(ownerContext, rotation.commandId());
        var rotated = credentials.execute(ownerContext, new AccountCredentialExecuteForm(workspaceId, rotation.commandId(),
                "test-secret:" + connected.externalAccountId()));
        assertThat(rotated.credentialVersion()).isNotNull();
        // 凭据替换采用新引用；两个不同凭据行的CAS不是可比较的全局代次。
        var replacedIdentity = identities.snapshot(ownerContext, connected.id());
        assertThat(replacedIdentity.authVersion()).isGreaterThan(current.authVersion());
        assertThat(replacedIdentity.identityVersion()).isGreaterThan(current.identityVersion());
        assertThat(replacedIdentity.identityBinding()).isEqualTo("userReported");
        assertThatThrownBy(() -> confirmations.confirm(publishing, prepared.confirmation())).isInstanceOf(BusinessException.class);
        assertThat(supplier.records()).hasSize(requestCount);
        assertThat(supplier.committedEffects()).isEqualTo(effectCount);
        assertThat(results.result(publishing, prepared.planId()).targets().getFirst().attemptId()).isNull();
        assertThat(revisions.detail(ownerContext, frozen.contentBodyId()).bodyHash()).isEqualTo(frozen.bodyHash());
    }

    @Test
    @Timeout(180)
    void heterogeneousSubmissionQueriesAndSignedCallbacksKeepAcceptanceSeparateFromPublication() throws Exception {
        var owner = register("review_owner");
        var author = register("review_author");
        var operator = register("review_operator");
        var outsider = register("review_outsider");
        grantFoundationDuty(owner, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_ACTIVATE);
        grantFoundationDuty(author, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_CONFIG_EDIT);
        grantFoundationDuty(operator, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW);
        Long workspaceId = workspaces.findDefaultWorkspaceShell(owner.userId()).id();
        var ownerContext = context(workspaceId, owner);
        workspaces.addMember(ownerContext, operator.userId(), "operator");
        var publishing = context(workspaceId, operator);
        var preview = configPackages.preview(author, TestReviewConfigPackage.create(codec));
        assertThat(preview.importAllowed()).isTrue();
        assertThat(preview.requiresDependencyAcceptance()).isFalse();
        var imported = configPackages.importDrafts(author, new PlatformConfigImportForm(preview.packageJson(), uuid(),
                preview.previewHash(), false, "隔离异构投稿协议"));
        var platform = catalog.platform("test_review");
        testControl.controlPlatform(owner, new PlatformTestCatalogControlForm(platform.platformKey(), platform.version(), true, "隔离投稿目录"));
        var rule = rules.rule(imported.rules().getFirst().ruleBundleId());
        var account = identities.saveRecord(ownerContext, new PlatformAccountRecordSaveForm(workspaceId, null, null,
                "test_review", "异构投稿账号", "review_" + uuid().replace("-", ""), "editor"));
        long deadline = System.nanoTime() + JOB_WAIT.toNanos();
        var connected = connect(ownerContext, account, rule, deadline, "test-review-secret:", "post.write");
        var scene = catalog.scene(rule.sceneKey());
        var grant = testGrants.issue(operator, new PlatformRuleTestGrantIssueForm(uuid(), workspaceId, connected.id(),
                scene.sceneKey(), rule.ruleBundleId(), scene.version(), rule.version(), rule.ruleHash(),
                LocalDateTime.now(ZoneOffset.UTC).plusMinutes(10), "隔离投稿查询/回调"));
        int effectsBefore = reviewSupplier.committedEffects();
        for (boolean pending : List.of(true, false)) {
            var frozen = freezeGallery(ownerContext, pending ? "等待隔离审核" : "异构审核作品");
            var prepared = prepareDelivery(publishing, connected, rule, grant.id(), frozen, "{\"fields\":{\"category\":\"tech\"}}");
            var confirmed = confirmations.confirm(publishing, prepared.confirmation());
            var job = confirmed.jobs().getFirst();
            assertThat(waitForOriginalJob(publishing, Long.valueOf(job.jobId()), Long.valueOf(confirmed.commandId()), connected.id(), deadline)
                    .getStatus()).isEqualTo("completed");
            var accepted = results.result(publishing, prepared.planId()).targets().getFirst();
            assertThat(accepted.resultStatus()).isEqualTo("accepted");
            assertThat(accepted.externalRefId()).startsWith("test-submission:");
            Long attemptId = Long.valueOf(accepted.attemptId());
            int callsBefore = reviewSupplier.records().size();
            int effectsAfter = reviewSupplier.committedEffects();
            assertThat(confirmations.confirm(publishing, prepared.confirmation()).jobs().getFirst().jobId()).isEqualTo(job.jobId());
            assertThat(reviewSupplier.records()).hasSize(callsBefore);
            assertThat(reviewSupplier.committedEffects()).isEqualTo(effectsAfter);
            assertThatThrownBy(() -> providerQueries.query(context(workspaceId, outsider), attemptId)).isInstanceOf(BusinessException.class);
            assertThat(reviewSupplier.records()).hasSize(callsBefore);
            if (pending) {
                var absent = providerQueries.query(publishing, attemptId);
                assertThat(absent.queried()).isTrue();
                assertThat(absent.status()).isEqualTo("pending");
                assertThat(absent.receiptId()).isNull();
                assertThat(results.result(publishing, prepared.planId()).targets().getFirst().resultStatus()).isEqualTo("accepted");
            } else {
                reviewSupplier.publishEvent(accepted.externalRefId(), attemptId, 1, PublishProviderStatusEnum.UNDER_REVIEW);
                var underReview = providerQueries.query(publishing, attemptId);
                assertThat(underReview.queried()).isTrue();
                assertThat(underReview.status()).isEqualTo("underReview");
                var published = reviewSupplier.publishEvent(accepted.externalRefId(), attemptId, 3, PublishProviderStatusEnum.PUBLIC);
                assertThatThrownBy(() -> reviewCallbacks.accept(published.body(), "0".repeat(64))).isInstanceOf(BusinessException.class);
                var receipt = reviewCallbacks.accept(published.body(), published.signature());
                assertThat(receipt.current()).isTrue();
                assertThat(reviewCallbacks.accept(published.body(), published.signature()).receiptId()).isEqualTo(receipt.receiptId());
                var late = reviewSupplier.publishEvent(accepted.externalRefId(), attemptId, 2, PublishProviderStatusEnum.UNDER_REVIEW);
                assertThat(reviewCallbacks.accept(late.body(), late.signature()).current()).isFalse();
                var wrongTarget = reviewSupplier.publishEvent(accepted.externalRefId(), attemptId + 1, 4, PublishProviderStatusEnum.PUBLIC);
                assertThatThrownBy(() -> reviewCallbacks.accept(wrongTarget.body(), wrongTarget.signature())).isInstanceOf(BusinessException.class);
                int beforeLocalQuery = reviewSupplier.records().size();
                var current = providerQueries.query(publishing, attemptId);
                assertThat(current.queried()).isFalse();
                assertThat(current.status()).isEqualTo("public");
                assertThat(current.receiptId()).isEqualTo(receipt.receiptId().toString());
                assertThat(reviewSupplier.records()).hasSize(beforeLocalQuery);
                assertThat(results.result(publishing, prepared.planId()).targets().getFirst().resultStatus()).isEqualTo("public");
            }
            assertThat(revisions.detail(ownerContext, frozen.contentBodyId()).bodyHash()).isEqualTo(frozen.bodyHash());
        }
        assertThat(reviewSupplier.committedEffects() - effectsBefore).isEqualTo(4);
        var records = reviewSupplier.records().stream().filter(record -> record.workspaceId() == workspaceId).toList();
        assertThat(records).hasSize(7).allMatch(record -> record.accountId() == connected.id() && record.authenticated());
        assertThat(records.stream().filter(record -> record.path().endsWith("/media"))).allMatch(record -> record.method().equals("PUT"));
        assertThat(records.stream().filter(record -> !record.path().endsWith("/connection") && !record.method().equals("GET")))
                .allMatch(record -> record.requestKey() != null);
    }

    @Test
    @Timeout(180)
    void localHandoffPersistsOriginalMaterialsAndReportsOnceWithoutRemoteCredentialsOrEffects() throws Exception {
        var owner = register("handoff_owner");
        var author = register("handoff_author");
        var operator = register("handoff_operator");
        var outsider = register("handoff_outsider");
        grantFoundationDuty(owner, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_ACTIVATE);
        grantFoundationDuty(author, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_CONFIG_EDIT);
        grantFoundationDuty(operator, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW);
        var workspaceId = workspaces.findDefaultWorkspaceShell(owner.userId()).id();
        var ownerContext = context(workspaceId, owner);
        workspaces.addMember(ownerContext, operator.userId(), "operator");
        var publishing = context(workspaceId, operator);
        var preview = configPackages.preview(author, TestHandoffConfigPackage.create(codec));
        assertThat(preview.importAllowed()).isTrue();
        assertThat(preview.requiresDependencyAcceptance()).isFalse();
        var imported = configPackages.importDrafts(author, new PlatformConfigImportForm(preview.packageJson(), uuid(),
                preview.previewHash(), false, "隔离无远端材料交接"));
        var platform = catalog.platform("test_handoff");
        testControl.controlPlatform(owner, new PlatformTestCatalogControlForm(platform.platformKey(), platform.version(), true,
                "仅开放隔离目录，规则仍是草稿"));
        var rule = rules.rule(imported.rules().getFirst().ruleBundleId());
        var account = identities.saveRecord(ownerContext, new PlatformAccountRecordSaveForm(workspaceId, null, null,
                "test_handoff", "材料交接账号", "handoff_" + uuid().replace("-", ""), ""));
        var scene = catalog.scene(rule.sceneKey());
        var issue = new PlatformRuleTestGrantIssueForm(uuid(), workspaceId, account.id(), scene.sceneKey(),
                rule.ruleBundleId(), scene.version(), rule.version(), rule.ruleHash(),
                LocalDateTime.now(ZoneOffset.UTC).plusMinutes(10), "本地材料资格，无平台授权");
        var grant = testGrants.issue(operator, issue);
        assertThat(testGrants.issue(operator, issue).id()).isEqualTo(grant.id());
        assertThat(grant.credentialVersion()).isNull();
        assertThat(grant.authExpiresAt()).isNull();
        assertThat(grant.protocolBinding()).isNull();
        assertThat(grant.identityVersion()).isEqualTo(account.identityVersion());
        assertThat(grant.authVersion()).isEqualTo(account.authVersion());
        assertThat(identities.snapshot(ownerContext, account.id()).credentialConfigured()).isFalse();
        assertThat(identities.snapshot(ownerContext, account.id()).identityBinding()).isEqualTo("userReported");
        assertThat(rules.rule(rule.ruleBundleId()).status()).isEqualTo("draft");
        assertThat(catalog.scene(rule.sceneKey()).currentRuleBundleId()).isNull();
        var frozen = freezeWork(ownerContext, "隔离双图材料作品", true, true);
        int echoCalls = supplier.records().size();
        int reviewCalls = reviewSupplier.records().size();
        var ordinary = capabilities.detail(publishing, account.id(), scene.sceneKey(), frozen.contentBodyId(), null, 1, 20);
        assertThat(ordinary.records().getFirst().prepare().status().getValue()).isEqualTo("blocked");
        var prepared = prepareDelivery(publishing, account, rule, grant.id(), frozen,
                "{\"fields\":{\"handoffNote\":\"原始双图与备注\"}}");
        var confirmed = confirmations.confirm(publishing, prepared.confirmation());
        var job = confirmed.jobs().getFirst();
        assertThat(waitForOriginalJob(publishing, Long.valueOf(job.jobId()), Long.valueOf(confirmed.commandId()), account.id(),
                System.nanoTime() + JOB_WAIT.toNanos()).getStatus()).isEqualTo("completed");
        var outcome = results.result(publishing, prepared.planId()).targets().getFirst();
        assertThat(outcome.resultStatus()).isEqualTo("handoffReady");
        assertThat(outcome.externalRefId()).isNull();
        var targetId = Long.valueOf(outcome.targetId());
        var attemptId = Long.valueOf(outcome.attemptId());
        var artifact = handoffArtifacts.find(workspaceId, Long.valueOf(job.jobId()));
        assertThat(artifact).isNotNull();
        var materials = handoffs.detail(publishing, prepared.planId(), targetId, attemptId);
        var bytes = handoffs.download(publishing, prepared.planId(), targetId, attemptId);
        assertThat(cn.hutool.crypto.digest.DigestUtil.sha256Hex(bytes)).isEqualTo(materials.artifactHash());
        assertThat(bytes).isEqualTo(artifact.payloadJson().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(materials.artifactId()).isEqualTo(artifact.artifactId().toString());
        assertThat(materials.providerVerified()).isFalse();
        assertThat(materials.media()).hasSize(2);
        var original = revisions.detail(ownerContext, frozen.contentBodyId());
        for (int index = 0; index < materials.media().size(); index++) {
            var media = materials.media().get(index);
            assertThat(media.position()).isEqualTo(index);
            assertThat(media.assetId()).isEqualTo(original.document().media().get(index).assetId().toString());
            var image = images.read(publishing, Long.valueOf(media.assetId()), media.checksum());
            assertThat(cn.hutool.crypto.digest.DigestUtil.sha256Hex(image.bytes())).isEqualTo(media.checksum());
            assertThat(image.bytes().length).isEqualTo(media.sizeBytes());
            assertThat(image.image().width()).isEqualTo(media.width());
            assertThat(image.image().height()).isEqualTo(media.height());
        }
        assertThat(plans.detail(publishing, prepared.planId()).targets().getFirst().observedClaim().status().getValue()).isEqualTo("reserved");
        var foreign = context(workspaces.findDefaultWorkspaceShell(outsider.userId()).id(), outsider);
        var report = new PublishHandoffAcknowledgeForm(workspaceId, prepared.planId(), targetId, attemptId);
        assertThatThrownBy(() -> handoffs.detail(foreign, prepared.planId(), targetId, attemptId)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> handoffs.download(foreign, prepared.planId(), targetId, attemptId)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> handoffs.acknowledge(foreign, report)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> handoffs.acknowledge(context(workspaceId, outsider), report)).isInstanceOf(BusinessException.class);
        var forged = new JobArtifactAddForm();
        forged.setWorkspaceId(workspaceId);
        forged.setJobId(Long.valueOf(job.jobId()));
        forged.setArtifactType(JobHandoffArtifactQueryService.ARTIFACT_TYPE);
        forged.setPayloadJson(artifact.payloadJson());
        assertThatThrownBy(() -> jobs.addArtifact(publishing, forged)).isInstanceOf(BusinessException.class);
        assertThat(confirmations.confirm(publishing, prepared.confirmation()).jobs().getFirst().jobId()).isEqualTo(job.jobId());
        assertThat(handoffArtifacts.find(workspaceId, Long.valueOf(job.jobId())).artifactId()).isEqualTo(artifact.artifactId());
        var reported = handoffs.acknowledge(publishing, report);
        assertThat(reported.status()).isEqualTo("handedOff");
        assertThat(reported.evidenceSource()).isEqualTo("userReported");
        assertThat(handoffs.acknowledge(publishing, report).receiptId()).isEqualTo(reported.receiptId());
        assertThat(results.result(publishing, prepared.planId()).targets().getFirst().resultStatus()).isEqualTo("handedOff");
        testGrants.revoke(operator, new PlatformRuleTestGrantRevokeForm(workspaceId, grant.id(), grant.version(), "撤销后只读原报告"));
        assertThat(handoffs.acknowledge(publishing, report).receiptId()).isEqualTo(reported.receiptId());
        assertThat(handoffs.detail(publishing, prepared.planId(), targetId, attemptId).artifactId()).isEqualTo(materials.artifactId());
        assertThatThrownBy(() -> testGrants.requireUsable(publishing, grant.id(), account.id(), rule.sceneKey(),
                rule.ruleBundleId(), rule.ruleHash(), "handoff")).isInstanceOf(BusinessException.class);

        var secondGrant = testGrants.issue(operator, new PlatformRuleTestGrantIssueForm(uuid(), workspaceId, account.id(),
                scene.sceneKey(), rule.ruleBundleId(), scene.version(), rule.version(), rule.ruleHash(),
                LocalDateTime.now(ZoneOffset.UTC).plusMinutes(10), "独立身份变更拒绝资产"));
        var second = prepareDelivery(publishing, account, rule, secondGrant.id(),
                freezeGallery(ownerContext, "身份变更前的材料"), "{\"fields\":{}}");
        var secondConfirmation = confirmations.confirm(publishing, second.confirmation());
        var secondJob = secondConfirmation.jobs().getFirst();
        assertThat(waitForOriginalJob(publishing, Long.valueOf(secondJob.jobId()), Long.valueOf(secondConfirmation.commandId()),
                account.id(), System.nanoTime() + JOB_WAIT.toNanos()).getStatus()).isEqualTo("completed");
        var secondOutcome = results.result(publishing, second.planId()).targets().getFirst();
        var current = identities.snapshot(ownerContext, account.id());
        identities.saveRecord(ownerContext, new PlatformAccountRecordSaveForm(workspaceId, account.id(), current.version(),
                account.platformKey(), account.name(), "changed_" + uuid().replace("-", ""), ""));
        assertThatThrownBy(() -> handoffs.acknowledge(publishing, new PublishHandoffAcknowledgeForm(workspaceId, second.planId(),
                Long.valueOf(secondOutcome.targetId()), Long.valueOf(secondOutcome.attemptId())))).isInstanceOf(BusinessException.class);
        assertThat(handoffs.detail(publishing, second.planId(), Long.valueOf(secondOutcome.targetId()), Long.valueOf(secondOutcome.attemptId()))
                .providerVerified()).isFalse();
        assertThat(plans.detail(publishing, second.planId()).targets().getFirst().observedClaim().status().getValue()).isEqualTo("reserved");
        assertThat(revisions.detail(ownerContext, frozen.contentBodyId()).bodyHash()).isEqualTo(frozen.bodyHash());
        assertThat(rules.rule(rule.ruleBundleId()).status()).isEqualTo("draft");
        assertThat(supplier.records()).hasSize(echoCalls);
        assertThat(reviewSupplier.records()).hasSize(reviewCalls);
    }

    @ParameterizedTest
    @EnumSource(value = HandoffPersistenceFaultConfiguration.Point.class, names = {"ARTIFACT", "ATTEMPT", "JOB"})
    @Timeout(180)
    void originalHandoffTransactionRollsBackEveryPartialWrite(HandoffPersistenceFaultConfiguration.Point point)
            throws Exception {
        var fixture = prepareLocalHandoff("rollback_" + point.name().toLowerCase(java.util.Locale.ROOT));
        var ticket = persistenceFaults.arm(point, fixture.account().id(), fixture.prepared().planId());
        try {
            int echoCalls = supplier.records().size();
            int reviewCalls = reviewSupplier.records().size();
            var confirmed = confirmations.confirm(fixture.context(), fixture.prepared().confirmation());
            Long jobId = Long.valueOf(confirmed.jobs().getFirst().jobId());
            assertThat(ticket.awaitCompletion(JOB_WAIT)).isEqualTo(TransactionSynchronization.STATUS_ROLLED_BACK);
            var job = jobs.findJobRef(jobId);
            assertThat(job.status()).isEqualTo("running");
            var attempts = attemptRows.selectList(Wrappers.<com.pip.studio.module.publish.entity.TbPublishAttempt>lambdaQuery()
                    .eq(com.pip.studio.module.publish.entity.TbPublishAttempt::getWorkspaceId, fixture.context().getWorkspaceId())
                    .eq(com.pip.studio.module.publish.entity.TbPublishAttempt::getJobId, jobId));
            assertThat(attempts).singleElement().satisfies(attempt -> {
                assertThat(attempt.getStatus()).isEqualTo("running");
                assertThat(attempt.getExternalRefId()).isNull();
                assertThat(receiptRows.selectCount(Wrappers.<com.pip.studio.module.publish.entity.TbPublishReceipt>lambdaQuery()
                        .eq(com.pip.studio.module.publish.entity.TbPublishReceipt::getPublishAttemptId, attempt.getId())))
                        .isZero();
            });
            assertThat(handoffArtifacts.find(fixture.context().getWorkspaceId(), jobId)).isNull();
            assertThat(plans.detail(fixture.context(), fixture.prepared().planId()).targets().getFirst()
                    .observedClaim().status().getValue()).isEqualTo("reserved");
            assertThat(confirmations.confirm(fixture.context(), fixture.prepared().confirmation()).jobs().getFirst().jobId())
                    .isEqualTo(jobId.toString());
            // 只移动租约时钟；终态、回执和占用仍由真实恢复 Owner 写入。
            var expired = Instant.now().minusSeconds(60).toString();
            assertThat(jobRows.update(null, Wrappers.<com.pip.studio.module.execution.entity.TbJob>lambdaUpdate()
                    .eq(com.pip.studio.module.execution.entity.TbJob::getWorkspaceId, fixture.context().getWorkspaceId())
                    .eq(com.pip.studio.module.execution.entity.TbJob::getId, jobId)
                    .eq(com.pip.studio.module.execution.entity.TbJob::getStatus, "running")
                    .set(com.pip.studio.module.execution.entity.TbJob::getLeaseExpireTime, expired)
                    .set(com.pip.studio.module.execution.entity.TbJob::getLeaseExpiresAt, expired))).isEqualTo(1);
            assertThat(jobs.recoverPublishJob(fixture.context().getWorkspaceId(), jobId)).isTrue();
            assertThat(jobs.findJobRef(jobId).status()).isEqualTo("failed");
            var originalAttempt = attemptRows.selectById(attempts.getFirst().getId());
            assertThat(originalAttempt.getStatus()).isEqualTo("failed");
            assertThat(originalAttempt.getStep()).isEqualTo("handoffPrepare");
            assertThat(plans.detail(fixture.context(), fixture.prepared().planId()).targets().getFirst()
                    .observedClaim().status().getValue()).isEqualTo("released");
            assertThat(handoffArtifacts.find(fixture.context().getWorkspaceId(), jobId)).isNull();
            assertThat(attemptRows.selectCount(Wrappers.<com.pip.studio.module.publish.entity.TbPublishAttempt>lambdaQuery()
                    .eq(com.pip.studio.module.publish.entity.TbPublishAttempt::getJobId, jobId))).isEqualTo(1L);
            assertThat(jobs.recoverPublishJob(fixture.context().getWorkspaceId(), jobId)).isFalse();
            assertThat(revisions.detail(fixture.context(), fixture.frozen().contentBodyId()).bodyHash())
                    .isEqualTo(fixture.frozen().bodyHash());
            assertThat(supplier.records()).hasSize(echoCalls);
            assertThat(reviewSupplier.records()).hasSize(reviewCalls);
        } finally {
            persistenceFaults.clear(ticket);
        }
    }

    @Test
    @Timeout(180)
    void aggregationFailureKeepsCommittedHandoffAndDoesNotReplayItsExecutor() throws Exception {
        var fixture = prepareLocalHandoff("aggregation");
        var ticket = persistenceFaults.arm(HandoffPersistenceFaultConfiguration.Point.AGGREGATION,
                fixture.account().id(), fixture.prepared().planId());
        try {
            var confirmed = confirmations.confirm(fixture.context(), fixture.prepared().confirmation());
            Long jobId = Long.valueOf(confirmed.jobs().getFirst().jobId());
            assertThat(ticket.awaitCompletion(JOB_WAIT)).isEqualTo(TransactionSynchronization.STATUS_ROLLED_BACK);
            assertThat(jobs.findJobRef(jobId).status()).isEqualTo("completed");
            var artifact = handoffArtifacts.find(fixture.context().getWorkspaceId(), jobId);
            assertThat(artifact).isNotNull();
            var original = results.result(fixture.context(), fixture.prepared().planId()).targets().getFirst();
            assertThat(original.resultStatus()).isEqualTo("handoffReady");
            var detail = handoffs.detail(fixture.context(), fixture.prepared().planId(), Long.valueOf(original.targetId()),
                    Long.valueOf(original.attemptId()));
            assertThat(detail.artifactId()).isEqualTo(artifact.artifactId().toString());
            assertThat(detail.artifactHash()).isEqualTo(artifact.checksum());
            assertThat(jobs.recoverPublishJob(fixture.context().getWorkspaceId(), jobId)).isFalse();
            jobs.settleOrphanedPublishCommand(fixture.context().getWorkspaceId(), Long.valueOf(confirmed.commandId()));
            assertThat(confirmations.confirm(fixture.context(), fixture.prepared().confirmation()).jobs().getFirst().jobId())
                    .isEqualTo(jobId.toString());
            assertThat(handoffArtifacts.find(fixture.context().getWorkspaceId(), jobId).artifactId())
                    .isEqualTo(artifact.artifactId());
            assertThat(plans.detail(fixture.context(), fixture.prepared().planId()).targets().getFirst()
                    .observedClaim().status().getValue()).isEqualTo("reserved");
            assertThat(receiptRows.selectCount(Wrappers.<com.pip.studio.module.publish.entity.TbPublishReceipt>lambdaQuery()
                    .eq(com.pip.studio.module.publish.entity.TbPublishReceipt::getPublishAttemptId, Long.valueOf(original.attemptId()))
                    .eq(com.pip.studio.module.publish.entity.TbPublishReceipt::getReceiptType, "handoffReady")))
                    .isEqualTo(1L);
        } finally {
            persistenceFaults.clear(ticket);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"missingArtifact", "missingReady", "badHash", "receiptNull", "providerVerified",
            "wrongAssociation", "duplicateArtifact", "duplicateReady", "trailingReady"})
    @Timeout(180)
    void damagedHandoffEvidenceNeverRebuildsMaterialsOrReleasesTheOriginalClaim(String damage) throws Exception {
        var fixture = prepareLocalHandoff("damage_" + damage);
        var confirmed = confirmations.confirm(fixture.context(), fixture.prepared().confirmation());
        Long jobId = Long.valueOf(confirmed.jobs().getFirst().jobId());
        waitForOriginalJob(fixture.context(), jobId, Long.valueOf(confirmed.commandId()), fixture.account().id(),
                System.nanoTime() + JOB_WAIT.toNanos());
        var result = results.result(fixture.context(), fixture.prepared().planId()).targets().getFirst();
        assertThat(result.resultStatus()).isEqualTo("handoffReady");
        Long attemptId = Long.valueOf(result.attemptId());
        Long targetId = Long.valueOf(result.targetId());
        var original = handoffArtifacts.find(fixture.context().getWorkspaceId(), jobId);
        var receipt = receiptRows.selectOne(Wrappers.<com.pip.studio.module.publish.entity.TbPublishReceipt>lambdaQuery()
                .eq(com.pip.studio.module.publish.entity.TbPublishReceipt::getPublishAttemptId, attemptId)
                .eq(com.pip.studio.module.publish.entity.TbPublishReceipt::getReceiptType, "handoffReady"));
        // 仅损坏本方法的原记录；不伪造新的业务成功或治理资格。
        switch (damage) {
            case "missingArtifact" -> assertThat(jobArtifactRows.deleteById(original.artifactId())).isEqualTo(1);
            case "missingReady" -> assertThat(receiptRows.deleteById(receipt.getId())).isEqualTo(1);
            case "duplicateArtifact" -> {
                var copy = new com.pip.studio.module.execution.entity.TbJobArtifact();
                org.springframework.beans.BeanUtils.copyProperties(jobArtifactRows.selectById(original.artifactId()), copy);
                copy.setId(com.baomidou.mybatisplus.core.toolkit.IdWorker.getId());
                assertThat(jobArtifactRows.insert(copy)).isEqualTo(1);
            }
            case "duplicateReady" -> {
                var copy = new com.pip.studio.module.publish.entity.TbPublishReceipt();
                org.springframework.beans.BeanUtils.copyProperties(receipt, copy);
                copy.setId(com.baomidou.mybatisplus.core.toolkit.IdWorker.getId());
                assertThat(receiptRows.insert(copy)).isEqualTo(1);
            }
            case "trailingReady" -> assertThat(receiptRows.update(null,
                    Wrappers.<com.pip.studio.module.publish.entity.TbPublishReceipt>lambdaUpdate()
                    .eq(com.pip.studio.module.publish.entity.TbPublishReceipt::getId, receipt.getId())
                    .set(com.pip.studio.module.publish.entity.TbPublishReceipt::getReceiptJson,
                            receipt.getReceiptJson() + " {}"))).isEqualTo(1);
            case "badHash" -> assertThat(jobArtifactRows.update(null,
                    Wrappers.<com.pip.studio.module.execution.entity.TbJobArtifact>lambdaUpdate()
                    .eq(com.pip.studio.module.execution.entity.TbJobArtifact::getId, original.artifactId())
                    .set(com.pip.studio.module.execution.entity.TbJobArtifact::getChecksum, "0".repeat(64)))).isEqualTo(1);
            case "receiptNull", "providerVerified" -> {
                var evidence = mapper.readTree(receipt.getReceiptJson());
                String changed = "receiptNull".equals(damage) ? "null"
                        : ((com.fasterxml.jackson.databind.node.ObjectNode) evidence).put("providerVerified", true).toString();
                assertThat(receiptRows.update(null,
                        Wrappers.<com.pip.studio.module.publish.entity.TbPublishReceipt>lambdaUpdate()
                        .eq(com.pip.studio.module.publish.entity.TbPublishReceipt::getId, receipt.getId())
                        .set(com.pip.studio.module.publish.entity.TbPublishReceipt::getReceiptJson, changed))).isEqualTo(1);
            }
            case "wrongAssociation" -> {
                String changed = ((com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(original.payloadJson()))
                        .put("planTargetId", targetId + 1).toString();
                String hash = cn.hutool.crypto.digest.DigestUtil.sha256Hex(changed);
                assertThat(jobArtifactRows.update(null,
                        Wrappers.<com.pip.studio.module.execution.entity.TbJobArtifact>lambdaUpdate()
                        .eq(com.pip.studio.module.execution.entity.TbJobArtifact::getId, original.artifactId())
                        .set(com.pip.studio.module.execution.entity.TbJobArtifact::getPayloadJson, changed)
                        .set(com.pip.studio.module.execution.entity.TbJobArtifact::getChecksum, hash)
                        .set(com.pip.studio.module.execution.entity.TbJobArtifact::getSizeBytes,
                                (long) changed.getBytes(java.nio.charset.StandardCharsets.UTF_8).length))).isEqualTo(1);
                var changedReceipt = ((com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(receipt.getReceiptJson()))
                        .put("artifactHash", hash).toString();
                assertThat(receiptRows.update(null,
                        Wrappers.<com.pip.studio.module.publish.entity.TbPublishReceipt>lambdaUpdate()
                        .eq(com.pip.studio.module.publish.entity.TbPublishReceipt::getId, receipt.getId())
                        .set(com.pip.studio.module.publish.entity.TbPublishReceipt::getReceiptJson, changedReceipt))).isEqualTo(1);
            }
            default -> throw new AssertionError(damage);
        }
        assertThatThrownBy(() -> handoffs.detail(fixture.context(), fixture.prepared().planId(), targetId, attemptId))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> handoffs.download(fixture.context(), fixture.prepared().planId(), targetId, attemptId))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> handoffs.acknowledge(fixture.context(), new PublishHandoffAcknowledgeForm(
                fixture.context().getWorkspaceId(), fixture.prepared().planId(), targetId, attemptId)))
                .isInstanceOf(BusinessException.class);
        assertThat(plans.detail(fixture.context(), fixture.prepared().planId()).targets().getFirst()
                .observedClaim().status().getValue()).isEqualTo("reserved");
        assertThat(jobs.findJobRef(jobId).status()).isEqualTo("completed");
        assertThat(attemptRows.selectById(attemptId).getStatus()).isEqualTo("succeeded");
        assertThat(revisions.detail(fixture.context(), fixture.frozen().contentBodyId()).bodyHash())
                .isEqualTo(fixture.frozen().bodyHash());
    }

    @Test
    @Timeout(180)
    void runningHandoffWithOriginalArtifactButNoReadyNeverReleasesOrRebuilds() throws Exception {
        var fixture = prepareLocalHandoff("mixed_running");
        var ticket = persistenceFaults.arm(HandoffPersistenceFaultConfiguration.Point.ARTIFACT,
                fixture.account().id(), fixture.prepared().planId());
        try {
            int echoCalls = supplier.records().size();
            int reviewCalls = reviewSupplier.records().size();
            var confirmed = confirmations.confirm(fixture.context(), fixture.prepared().confirmation());
            Long jobId = Long.valueOf(confirmed.jobs().getFirst().jobId());
            assertThat(ticket.awaitCompletion(JOB_WAIT)).isEqualTo(TransactionSynchronization.STATUS_ROLLED_BACK);
            var originalAttempt = originalAttempt(fixture.context(), jobId);
            assertThat(originalAttempt.getStatus()).isEqualTo("running");
            assertThat(handoffArtifacts.find(fixture.context().getWorkspaceId(), jobId)).isNull();
            // 独立损坏刺激：回填本次真实回滚前观察到的原产物，不制造成功终态或 ready。
            var originalArtifact = ticket.originalArtifactRow();
            assertThat(jobArtifactRows.insert(originalArtifact)).isEqualTo(1);
            expireOriginalJob(fixture.context(), jobId);
            assertThatThrownBy(() -> jobs.recoverPublishJob(fixture.context().getWorkspaceId(), jobId))
                    .isInstanceOf(BusinessException.class);
            assertThat(jobs.findJobRef(jobId).status()).isEqualTo("running");
            assertThat(attemptRows.selectById(originalAttempt.getId()).getStatus()).isEqualTo("running");
            assertThat(plans.detail(fixture.context(), fixture.prepared().planId()).targets().getFirst()
                    .observedClaim().status().getValue()).isEqualTo("reserved");
            assertThat(handoffArtifacts.find(fixture.context().getWorkspaceId(), jobId).artifactId())
                    .isEqualTo(originalArtifact.getId());
            assertThat(receiptRows.selectCount(Wrappers.<com.pip.studio.module.publish.entity.TbPublishReceipt>lambdaQuery()
                    .eq(com.pip.studio.module.publish.entity.TbPublishReceipt::getPublishAttemptId, originalAttempt.getId())))
                    .isZero();
            assertThat(supplier.records()).hasSize(echoCalls);
            assertThat(reviewSupplier.records()).hasSize(reviewCalls);
        } finally {
            persistenceFaults.clear(ticket);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"externalReference", "effectChecked"})
    @Timeout(180)
    void localIsolationMismatchExpiresToUnknownWithoutReleasingClaim(String evidence) throws Exception {
        var fixture = prepareLocalHandoff("isolation_" + evidence);
        var ticket = persistenceFaults.arm(HandoffPersistenceFaultConfiguration.Point.ARTIFACT,
                fixture.account().id(), fixture.prepared().planId());
        try {
            var confirmed = confirmations.confirm(fixture.context(), fixture.prepared().confirmation());
            Long jobId = Long.valueOf(confirmed.jobs().getFirst().jobId());
            assertThat(ticket.awaitCompletion(JOB_WAIT)).isEqualTo(TransactionSynchronization.STATUS_ROLLED_BACK);
            var attempt = originalAttempt(fixture.context(), jobId);
            var damage = Wrappers.<com.pip.studio.module.publish.entity.TbPublishAttempt>lambdaUpdate()
                    .eq(com.pip.studio.module.publish.entity.TbPublishAttempt::getId, attempt.getId());
            if ("externalReference".equals(evidence)) {
                damage.set(com.pip.studio.module.publish.entity.TbPublishAttempt::getExternalRefId, "mixed-local-evidence");
            } else {
                damage.set(com.pip.studio.module.publish.entity.TbPublishAttempt::getTestGrantEffectCheckedAtUtc,
                        LocalDateTime.now(ZoneOffset.UTC));
            }
            assertThat(attemptRows.update(null, damage)).isEqualTo(1);
            expireOriginalJob(fixture.context(), jobId);
            assertThat(jobs.recoverPublishJob(fixture.context().getWorkspaceId(), jobId)).isTrue();
            assertThat(jobs.findJobRef(jobId).status()).isEqualTo("unknown");
            assertThat(attemptRows.selectById(attempt.getId()).getStatus()).isEqualTo("unknown");
            assertThat(plans.detail(fixture.context(), fixture.prepared().planId()).targets().getFirst()
                    .observedClaim().status().getValue()).isEqualTo("unknown");
            assertThat(handoffArtifacts.find(fixture.context().getWorkspaceId(), jobId)).isNull();
            assertThat(originalAttempt(fixture.context(), jobId).getId()).isEqualTo(attempt.getId());
        } finally {
            persistenceFaults.clear(ticket);
        }
    }

    @Test
    @Timeout(180)
    void remoteEffectAndFailedObservationsExpireToUnknownOnOriginalAttempt() throws Exception {
        var fixture = prepareEchoDelivery("remote_recovery");
        var ticket = persistenceFaults.arm(HandoffPersistenceFaultConfiguration.Point.REMOTE_OBSERVATION,
                fixture.account().id(), fixture.prepared().planId());
        try {
            int effects = supplier.committedEffects();
            var confirmed = confirmations.confirm(fixture.context(), fixture.prepared().confirmation());
            Long jobId = Long.valueOf(confirmed.jobs().getFirst().jobId());
            assertThat(ticket.awaitCompletion(JOB_WAIT)).isEqualTo(TransactionSynchronization.STATUS_ROLLED_BACK);
            var attempt = originalAttempt(fixture.context(), jobId);
            assertThat(attempt.getStatus()).isEqualTo("running");
            assertThat(attempt.getTestGrantEffectCheckedAtUtc()).isNotNull();
            assertThat(supplier.committedEffects()).isGreaterThan(effects);
            int effectsAfter = supplier.committedEffects();
            int callsAfter = supplier.records().size();
            expireOriginalJob(fixture.context(), jobId);
            assertThat(jobs.recoverPublishJob(fixture.context().getWorkspaceId(), jobId)).isTrue();
            assertThat(jobs.findJobRef(jobId).status()).isEqualTo("unknown");
            assertThat(attemptRows.selectById(attempt.getId()).getStatus()).isEqualTo("unknown");
            assertThat(plans.detail(fixture.context(), fixture.prepared().planId()).targets().getFirst()
                    .observedClaim().status().getValue()).isEqualTo("unknown");
            assertThat(confirmations.confirm(fixture.context(), fixture.prepared().confirmation()).jobs().getFirst().jobId())
                    .isEqualTo(jobId.toString());
            assertThat(originalAttempt(fixture.context(), jobId).getId()).isEqualTo(attempt.getId());
            assertThat(supplier.records()).hasSize(callsAfter);
            assertThat(supplier.committedEffects()).isEqualTo(effectsAfter);
        } finally {
            persistenceFaults.clear(ticket);
        }
    }

    @Test
    @Timeout(180)
    void workerRejectsItsActualVersionBeforeAnySupplierRequest() throws Exception {
        var fixture = prepareEchoDelivery("wrong_worker_version");
        var executor = (TestEchoDeliveryExecutor) echoExecutor;
        assertThat(executor).isNotNull();
        int calls = supplier.records().size();
        int effects = supplier.committedEffects();
        executor.reportAdapterVersionForTest(2);
        try {
            var confirmed = confirmations.confirm(fixture.context(), fixture.prepared().confirmation());
            Long jobId = Long.valueOf(confirmed.jobs().getFirst().jobId());
            assertThat(waitForOriginalJob(fixture.context(), jobId, Long.valueOf(confirmed.commandId()), fixture.account().id(),
                    System.nanoTime() + JOB_WAIT.toNanos()).getStatus()).isEqualTo("failed");
            var attempt = originalAttempt(fixture.context(), jobId);
            assertThat(attempt.getStatus()).isEqualTo("failed");
            assertThat(attempt.getAdapterVersion()).isNull();
            assertThat(attempt.getTestGrantEffectCheckedAtUtc()).isNull();
            assertThat(attempt.getExternalRefId()).isNull();
            assertThat(supplier.records()).hasSize(calls);
            assertThat(supplier.committedEffects()).isEqualTo(effects);
            assertThat(plans.detail(fixture.context(), fixture.prepared().planId()).targets().getFirst()
                    .observedClaim().status().getValue()).isEqualTo("released");
        } finally {
            executor.reportAdapterVersionForTest(1);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "BEFORE_FIRST_CALL, grant", "BEFORE_FIRST_CALL, permission", "BEFORE_FIRST_CALL, credential",
            "BEFORE_FIRST_CALL, endpointDisabled", "BEFORE_FIRST_CALL, endpointReplacement",
            "AFTER_FIRST_MEDIA, grant", "AFTER_FIRST_MEDIA, permission", "AFTER_FIRST_MEDIA, credential",
            "AFTER_FIRST_MEDIA, endpointDisabled", "AFTER_FIRST_MEDIA, endpointReplacement"
    })
    @Timeout(180)
    void workerRechecksOriginalTargetAtEveryOutboundStage(TestEchoDeliveryExecutor.GateStage stage, String invalidation)
            throws Exception {
        var fixture = prepareEchoDelivery("outbound_stage_" + stage + "_" + invalidation);
        var target = fixture.prepared().confirmation().targets().getFirst();
        var preview = packages.previewArticle(fixture.ownerContext(), target.targetId(), target.packageVersionId());
        var executor = (TestEchoDeliveryExecutor) echoExecutor;
        var gate = executor.armGate(stage, fixture.context().getWorkspaceId(), fixture.account().id(), target.packageVersionId());
        var endpoint = endpoints.getEndpoints().get(OwnerFlowEnvironment.ENDPOINT_PROFILE);
        String originalUri = endpoint.getBaseUri();
        boolean originalEnabled = endpoint.isEnabled();
        int calls = supplier.records().size();
        int effects = supplier.committedEffects();
        int alternateCalls = alternateSupplier.records().size();
        boolean uploaded = stage == TestEchoDeliveryExecutor.GateStage.AFTER_FIRST_MEDIA;
        try {
            var confirmed = confirmations.confirm(fixture.context(), fixture.prepared().confirmation());
            Long jobId = Long.valueOf(confirmed.jobs().getFirst().jobId());
            gate.awaitReached(JOB_WAIT);
            assertThat(supplier.records()).hasSize(calls + (uploaded ? 1 : 0));
            assertThat(supplier.committedEffects()).isEqualTo(effects + (uploaded ? 1 : 0));
            switch (invalidation) {
                case "grant" -> {
                    var grant = testGrants.historicalReference(fixture.operator(), fixture.context().getWorkspaceId(), target.expectedTestGrantId());
                    testGrants.revoke(fixture.operator(), new PlatformRuleTestGrantRevokeForm(
                            fixture.context().getWorkspaceId(), grant.id(), grant.version(), "原Worker出站阶段撤资格"));
                }
                case "permission" -> workspaces.updateMemberRole(fixture.ownerContext(), fixture.operator().userId(), "viewer");
                case "credential" -> {
                    var state = connections.state(fixture.ownerContext(), fixture.account().id());
                    var prepared = credentials.prepare(fixture.ownerContext(), new AccountCredentialPrepareForm(
                            fixture.context().getWorkspaceId(), fixture.account().id(), state.account().identityVersion(),
                            state.account().authVersion(), state.credential().credentialVersion(), uuid(), fixture.rule().sceneKey(),
                            fixture.rule().ruleBundleId(), fixture.rule().ruleHash()));
                    confirmAccountIntent(fixture.ownerContext(), prepared.commandId());
                    credentials.execute(fixture.ownerContext(), new AccountCredentialExecuteForm(fixture.context().getWorkspaceId(),
                            prepared.commandId(), "test-secret:" + fixture.account().externalAccountId()));
                    assertThat(identities.snapshot(fixture.ownerContext(), fixture.account().id()).identityVersion())
                            .isGreaterThan(fixture.account().identityVersion());
                }
                case "endpointDisabled" -> endpoint.setEnabled(false);
                case "endpointReplacement" -> endpoint.setBaseUri(alternateSupplier.baseUri().toString());
                default -> throw new AssertionError("Unknown outbound invalidation");
            }
            gate.release();
            assertThat(waitForOriginalJob(fixture.ownerContext(), jobId, Long.valueOf(confirmed.commandId()), fixture.account().id(),
                    System.nanoTime() + JOB_WAIT.toNanos()).getStatus()).isEqualTo("failed");
            var attempt = originalAttempt(fixture.ownerContext(), jobId);
            assertThat(attempt.getStatus()).isEqualTo(uploaded ? "unknown" : "failed");
            assertThat(attempt.getExternalRefId()).isNull();
            var result = results.result(fixture.ownerContext(), fixture.prepared().planId()).targets().getFirst();
            assertThat(result.attemptId()).isEqualTo(attempt.getId().toString());
            assertThat(result.resultStatus()).isEqualTo(uploaded ? "unknown" : "failed");
            assertThat(plans.detail(fixture.ownerContext(), fixture.prepared().planId()).targets().getFirst()
                    .observedClaim().status().getValue()).isEqualTo(uploaded ? "unknown" : "released");
            assertThat(packages.previewArticle(fixture.ownerContext(), target.targetId(), target.packageVersionId())).isEqualTo(preview);
            assertThat(supplier.records()).hasSize(calls + (uploaded ? 1 : 0));
            assertThat(supplier.committedEffects()).isEqualTo(effects + (uploaded ? 1 : 0));
            assertThat(alternateSupplier.records()).hasSize(alternateCalls);
            // 再次读回不执行Executor；重复确认只能返回原Job或在当前撤权下拒绝。
            if ("permission".equals(invalidation)) {
                assertThatThrownBy(() -> confirmations.confirm(fixture.context(), fixture.prepared().confirmation()))
                        .isInstanceOf(BusinessException.class);
            } else {
                assertThat(confirmations.confirm(fixture.context(), fixture.prepared().confirmation()).jobs().getFirst().jobId())
                        .isEqualTo(jobId.toString());
            }
            assertThat(results.result(fixture.ownerContext(), fixture.prepared().planId()).targets().getFirst().attemptId())
                    .isEqualTo(attempt.getId().toString());
            assertThat(supplier.records()).hasSize(calls + (uploaded ? 1 : 0));
            assertThat(supplier.committedEffects()).isEqualTo(effects + (uploaded ? 1 : 0));
            assertThat(alternateSupplier.records()).hasSize(alternateCalls);
        } finally {
            executor.clearGate(gate);
            endpoint.setBaseUri(originalUri);
            endpoint.setEnabled(originalEnabled);
        }
    }

    @Test
    @Timeout(180)
    void damagedOriginalImageBytesBlockNewReportButPreserveOriginalMaterialEvidence() throws Exception {
        var fixture = prepareLocalHandoff("damaged_original_bytes");
        var confirmed = confirmations.confirm(fixture.context(), fixture.prepared().confirmation());
        Long jobId = Long.valueOf(confirmed.jobs().getFirst().jobId());
        waitForOriginalJob(fixture.context(), jobId, Long.valueOf(confirmed.commandId()), fixture.account().id(),
                System.nanoTime() + JOB_WAIT.toNanos());
        var attempt = originalAttempt(fixture.context(), jobId);
        Long targetId = fixture.prepared().confirmation().targets().getFirst().targetId();
        var original = handoffs.detail(fixture.context(), fixture.prepared().planId(), targetId, attempt.getId());
        var image = original.media().getFirst();
        var bytes = images.read(fixture.context(), Long.valueOf(image.assetId()), image.checksum()).bytes();
        var row = mediaRows.selectById(Long.valueOf(image.assetId()));
        byte[] damaged = bytes.clone();
        damaged[0] ^= 1;
        // 只改本方法新上传的隔离对象字节，原素材行及证据不修改；finally恢复原件。
        minio.putObject(row.getStorageKey(), row.getContentType(), row.getFileName(),
                new java.io.ByteArrayInputStream(damaged), damaged.length);
        try {
            assertThatThrownBy(() -> images.read(fixture.context(), row.getId(), image.checksum()))
                    .isInstanceOf(BusinessException.class);
            assertThatThrownBy(() -> handoffs.acknowledge(fixture.context(), new PublishHandoffAcknowledgeForm(
                    fixture.context().getWorkspaceId(), fixture.prepared().planId(), targetId, attempt.getId())))
                    .isInstanceOf(BusinessException.class);
            assertThat(handoffs.detail(fixture.context(), fixture.prepared().planId(), targetId, attempt.getId()))
                    .isEqualTo(original);
            assertThat(cn.hutool.crypto.digest.DigestUtil.sha256Hex(handoffs.download(fixture.context(),
                    fixture.prepared().planId(), targetId, attempt.getId()))).isEqualTo(original.artifactHash());
            assertThat(plans.detail(fixture.context(), fixture.prepared().planId()).targets().getFirst()
                    .observedClaim().status().getValue()).isEqualTo("reserved");
            assertThat(revisions.detail(fixture.context(), fixture.frozen().contentBodyId()).bodyHash())
                    .isEqualTo(fixture.frozen().bodyHash());
        } finally {
            minio.putObject(row.getStorageKey(), row.getContentType(), row.getFileName(),
                    new java.io.ByteArrayInputStream(bytes), bytes.length);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"grant", "publishPermission", "membership"})
    @Timeout(180)
    void firstHandoffReportRequiresCurrentGrantAndMembership(String revoked) throws Exception {
        var fixture = prepareLocalHandoff("first_report_" + revoked);
        var confirmed = confirmations.confirm(fixture.context(), fixture.prepared().confirmation());
        Long jobId = Long.valueOf(confirmed.jobs().getFirst().jobId());
        waitForOriginalJob(fixture.context(), jobId, Long.valueOf(confirmed.commandId()), fixture.account().id(),
                System.nanoTime() + JOB_WAIT.toNanos());
        var attempt = originalAttempt(fixture.context(), jobId);
        Long targetId = fixture.prepared().confirmation().targets().getFirst().targetId();
        var original = handoffs.detail(fixture.context(), fixture.prepared().planId(), targetId, attempt.getId());
        int echoCalls = supplier.records().size();
        int reviewCalls = reviewSupplier.records().size();
        if ("grant".equals(revoked)) {
            testGrants.revoke(fixture.operator(), new PlatformRuleTestGrantRevokeForm(fixture.context().getWorkspaceId(),
                    fixture.grant().id(), fixture.grant().version(), "首次报告前撤销隔离资格"));
        } else if ("publishPermission".equals(revoked)) {
            workspaces.updateMemberRole(fixture.ownerContext(), fixture.operator().userId(), "viewer");
        } else {
            workspaces.removeMember(fixture.ownerContext(), fixture.operator().userId());
        }
        var report = new PublishHandoffAcknowledgeForm(fixture.context().getWorkspaceId(), fixture.prepared().planId(),
                targetId, attempt.getId());
        assertThatThrownBy(() -> handoffs.acknowledge(fixture.context(), report)).isInstanceOf(BusinessException.class);
        assertThat(receiptRows.selectCount(Wrappers.<com.pip.studio.module.publish.entity.TbPublishReceipt>lambdaQuery()
                .eq(com.pip.studio.module.publish.entity.TbPublishReceipt::getWorkspaceId, fixture.context().getWorkspaceId())
                .eq(com.pip.studio.module.publish.entity.TbPublishReceipt::getPublishAttemptId, attempt.getId())
                .eq(com.pip.studio.module.publish.entity.TbPublishReceipt::getReceiptType, "handedOff"))).isZero();
        assertThat(plans.detail(fixture.ownerContext(), fixture.prepared().planId()).targets().getFirst()
                .observedClaim().status().getValue()).isEqualTo("reserved");
        assertThat(handoffArtifacts.find(fixture.context().getWorkspaceId(), jobId).artifactId().toString()).isEqualTo(original.artifactId());
        if ("membership".equals(revoked)) {
            assertThatThrownBy(() -> handoffs.detail(fixture.context(), fixture.prepared().planId(), targetId, attempt.getId()))
                    .isInstanceOf(BusinessException.class);
            assertThatThrownBy(() -> handoffs.download(fixture.context(), fixture.prepared().planId(), targetId, attempt.getId()))
                    .isInstanceOf(BusinessException.class);
        } else {
            assertThat(handoffs.detail(fixture.context(), fixture.prepared().planId(), targetId, attempt.getId())).isEqualTo(original);
        }
        assertThat(supplier.records()).hasSize(echoCalls);
        assertThat(reviewSupplier.records()).hasSize(reviewCalls);
    }

    @ParameterizedTest
    @ValueSource(strings = {"unconfigured", "storedUnverified"})
    @Timeout(180)
    void serverApiGrantNeverUsesLocalHandoffNullableEvidence(String missing) throws Exception {
        var fixture = prepareEchoDelivery("remote_grant_" + missing);
        var account = identities.saveRecord(fixture.ownerContext(), new PlatformAccountRecordSaveForm(
                fixture.context().getWorkspaceId(), null, null, fixture.account().platformKey(), "无远端证明账号",
                "external_" + uuid().replace("-", ""), "editor"));
        var rule = fixture.rule();
        int calls = supplier.records().size();
        if ("storedUnverified".equals(missing)) {
            var intent = credentials.prepare(fixture.ownerContext(), new AccountCredentialPrepareForm(fixture.context().getWorkspaceId(),
                    account.id(), account.identityVersion(), account.authVersion(), null, uuid(), rule.sceneKey(), rule.ruleBundleId(), rule.ruleHash()));
            confirmAccountIntent(fixture.ownerContext(), intent.commandId());
            credentials.execute(fixture.ownerContext(), new AccountCredentialExecuteForm(fixture.context().getWorkspaceId(),
                    intent.commandId(), "test-secret:" + account.externalAccountId()));
        }
        var state = connections.state(fixture.ownerContext(), account.id());
        assertThat(state.account().identityBinding()).isEqualTo("userReported");
        assertThat(state.account().verifiedExternalIdentity()).isNullOrEmpty();
        assertThat(state.account().authExpiresAt()).isNull();
        assertThat(state.verifiedAt()).isNull();
        long before = grantRows.selectCount(Wrappers.<com.pip.studio.module.account.entity.TbPlatformRuleTestGrant>lambdaQuery()
                .eq(com.pip.studio.module.account.entity.TbPlatformRuleTestGrant::getWorkspaceId, fixture.context().getWorkspaceId()));
        var scene = catalog.scene(rule.sceneKey());
        assertThatThrownBy(() -> testGrants.issue(fixture.operator(), new PlatformRuleTestGrantIssueForm(uuid(),
                fixture.context().getWorkspaceId(), account.id(), scene.sceneKey(), rule.ruleBundleId(), scene.version(), rule.version(),
                rule.ruleHash(), LocalDateTime.now(ZoneOffset.UTC).plusMinutes(10), "拒绝空远端证明")))
                .isInstanceOf(BusinessException.class);
        assertThat(grantRows.selectCount(Wrappers.<com.pip.studio.module.account.entity.TbPlatformRuleTestGrant>lambdaQuery()
                .eq(com.pip.studio.module.account.entity.TbPlatformRuleTestGrant::getWorkspaceId, fixture.context().getWorkspaceId()))).isEqualTo(before);
        assertThat(supplier.records()).hasSize(calls);
    }

    private long packageVersionCount(Long workspaceId, Long targetId) {
        return packageVersionRows.selectCount(Wrappers.<com.pip.studio.module.publish.entity.TbPublishPackageVersion>lambdaQuery()
                .eq(com.pip.studio.module.publish.entity.TbPublishPackageVersion::getWorkspaceId, workspaceId)
                .eq(com.pip.studio.module.publish.entity.TbPublishPackageVersion::getPlanTargetId, targetId));
    }

    private com.pip.studio.module.publish.entity.TbPublishAttempt originalAttempt(WorkspaceRequestContext context, Long jobId) {
        var attempts = attemptRows.selectList(Wrappers.<com.pip.studio.module.publish.entity.TbPublishAttempt>lambdaQuery()
                .eq(com.pip.studio.module.publish.entity.TbPublishAttempt::getWorkspaceId, context.getWorkspaceId())
                .eq(com.pip.studio.module.publish.entity.TbPublishAttempt::getJobId, jobId));
        assertThat(attempts).hasSize(1);
        return attempts.getFirst();
    }

    private void expireOriginalJob(WorkspaceRequestContext context, Long jobId) {
        String expired = Instant.now().minusSeconds(60).toString();
        assertThat(jobRows.update(null, Wrappers.<com.pip.studio.module.execution.entity.TbJob>lambdaUpdate()
                .eq(com.pip.studio.module.execution.entity.TbJob::getWorkspaceId, context.getWorkspaceId())
                .eq(com.pip.studio.module.execution.entity.TbJob::getId, jobId)
                .eq(com.pip.studio.module.execution.entity.TbJob::getStatus, "running")
                .set(com.pip.studio.module.execution.entity.TbJob::getLeaseExpireTime, expired)
                .set(com.pip.studio.module.execution.entity.TbJob::getLeaseExpiresAt, expired))).isEqualTo(1);
    }

    private EchoDeliveryFixture prepareEchoDelivery(String label) throws Exception {
        var owner = register("echo_owner");
        var author = register("echo_author");
        var operator = register("echo_operator");
        grantFoundationDuty(owner, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_ACTIVATE);
        grantFoundationDuty(author, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_CONFIG_EDIT);
        grantFoundationDuty(operator, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW);
        Long workspaceId = workspaces.findDefaultWorkspaceShell(owner.userId()).id();
        var ownerContext = context(workspaceId, owner);
        workspaces.addMember(ownerContext, operator.userId(), "operator");
        var publishing = context(workspaceId, operator);
        String platformKey = "test_echo_" + uuid().replace("-", "");
        var preview = configPackages.preview(author, TestEchoConfigPackages.alpha(codec, platformKey, OwnerFlowEnvironment.ENDPOINT_PROFILE));
        var imported = configPackages.importDrafts(author, new PlatformConfigImportForm(preview.packageJson(), uuid(),
                preview.previewHash(), false, "隔离执行及恢复资产"));
        var platform = catalog.platform(platformKey);
        testControl.controlPlatform(owner, new PlatformTestCatalogControlForm(platformKey, platform.version(), true, "隔离目录"));
        var rule = rules.rule(imported.rules().getFirst().ruleBundleId());
        var account = identities.saveRecord(ownerContext, new PlatformAccountRecordSaveForm(workspaceId, null, null,
                platformKey, label, "external_" + uuid().replace("-", ""), "editor"));
        var connected = connect(ownerContext, account, rule, System.nanoTime() + JOB_WAIT.toNanos());
        var scene = catalog.scene(rule.sceneKey());
        var grant = testGrants.issue(operator, new PlatformRuleTestGrantIssueForm(uuid(), workspaceId, connected.id(),
                scene.sceneKey(), rule.ruleBundleId(), scene.version(), rule.version(), rule.ruleHash(),
                LocalDateTime.now(ZoneOffset.UTC).plusMinutes(10), "隔离执行及恢复资格"));
        var frozen = freezeWork(ownerContext, label);
        return new EchoDeliveryFixture(publishing, connected, prepareDelivery(publishing, connected, rule, grant.id(), frozen),
                ownerContext, operator, rule);
    }

    private record EchoDeliveryFixture(WorkspaceRequestContext context, PlatformAccountIdentityDTO account,
            PreparedDelivery prepared, WorkspaceRequestContext ownerContext, CurrentUserIdentity operator,
            PlatformSceneRuleRefDTO rule) {}

    private LocalHandoffFixture prepareLocalHandoff(String label) throws Exception {
        var owner = register("local_owner");
        var author = register("local_author");
        var operator = register("local_operator");
        grantFoundationDuty(owner, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_ACTIVATE);
        grantFoundationDuty(author, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_CONFIG_EDIT);
        grantFoundationDuty(operator, AdminPermissionEnum.SOCIAL_PLATFORM_READ, AdminPermissionEnum.SOCIAL_PLATFORM_RULE_REVIEW);
        Long workspaceId = workspaces.findDefaultWorkspaceShell(owner.userId()).id();
        var ownerContext = context(workspaceId, owner);
        workspaces.addMember(ownerContext, operator.userId(), "operator");
        var publishing = context(workspaceId, operator);
        var preview = configPackages.preview(author, TestHandoffConfigPackage.create(codec));
        var imported = configPackages.importDrafts(author, new PlatformConfigImportForm(preview.packageJson(), uuid(),
                preview.previewHash(), false, "隔离原子写入资产"));
        var platform = catalog.platform("test_handoff");
        testControl.controlPlatform(owner, new PlatformTestCatalogControlForm(platform.platformKey(), platform.version(),
                true, "只开放隔离目录，不激活规则"));
        var rule = rules.rule(imported.rules().getFirst().ruleBundleId());
        var account = identities.saveRecord(ownerContext, new PlatformAccountRecordSaveForm(workspaceId, null, null,
                "test_handoff", label, "handoff_" + uuid().replace("-", ""), ""));
        var scene = catalog.scene(rule.sceneKey());
        var grant = testGrants.issue(operator, new PlatformRuleTestGrantIssueForm(uuid(), workspaceId, account.id(),
                scene.sceneKey(), rule.ruleBundleId(), scene.version(), rule.version(), rule.ruleHash(),
                LocalDateTime.now(ZoneOffset.UTC).plusMinutes(10), "无远端执行能力的本地资格"));
        var frozen = freezeWork(ownerContext, label, true, true);
        var prepared = prepareDelivery(publishing, account, rule, grant.id(), frozen, "{\"fields\":{}}");
        return new LocalHandoffFixture(publishing, account, frozen, prepared, ownerContext, operator, grant);
    }

    private record LocalHandoffFixture(WorkspaceRequestContext context, PlatformAccountIdentityDTO account,
            ContentRevisionDTO frozen, PreparedDelivery prepared, WorkspaceRequestContext ownerContext,
            CurrentUserIdentity operator, com.pip.studio.module.account.model.dto.PlatformRuleTestGrantDTO grant) {}

    private DeliveryObservation deliver(WorkspaceRequestContext context, PlatformAccountIdentityDTO account,
            PlatformSceneRuleRefDTO rule, Long grantId, ContentRevisionDTO frozen, String expectedStatus, long deadline)
            throws InterruptedException {
        var supplier = OwnerFlowEnvironment.ALTERNATE_ENDPOINT_PROFILE.equals(rule.spec().protocolBinding().endpointProfileKey())
                ? alternateSupplier : this.supplier;
        var prepared = prepareDelivery(context, account, rule, grantId, frozen);
        var confirmation = prepared.confirmation();
        var confirmed = confirmations.confirm(context, confirmation);
        var job = confirmed.jobs().getFirst();
        waitForOriginalJob(context, Long.valueOf(job.jobId()), Long.valueOf(confirmed.commandId()), account.id(), deadline);
        var result = results.result(context, prepared.planId()).targets().getFirst();
        assertThat(result.resultStatus()).isEqualTo(expectedStatus);
        assertThat(result.attemptId()).isNotBlank();
        int beforeRepeat = supplier.records().size();
        int beforeEffects = supplier.committedEffects();
        assertThat(confirmations.confirm(context, confirmation).jobs().getFirst().jobId()).isEqualTo(job.jobId());
        assertThat(supplier.records()).hasSize(beforeRepeat);
        assertThat(supplier.committedEffects()).isEqualTo(beforeEffects);
        return new DeliveryObservation(prepared.planId(), result);
    }

    private PreparedDelivery prepareDelivery(WorkspaceRequestContext context, PlatformAccountIdentityDTO account,
            PlatformSceneRuleRefDTO rule, Long grantId, ContentRevisionDTO frozen) {
        return prepareDelivery(context, account, rule, grantId, frozen, "{\"fields\":{\"author\":\"editor\"}}");
    }

    private PreparedDelivery prepareDelivery(WorkspaceRequestContext context, PlatformAccountIdentityDTO account,
            PlatformSceneRuleRefDTO rule, Long grantId, ContentRevisionDTO frozen, String fieldsJson) {
        var scene = catalog.scene(rule.sceneKey());
        var plan = plans.prepare(context, new PublishPlanPrepareForm(context.getWorkspaceId(), uuid(), frozen.contentBodyId(),
                frozen.bodyHash(), List.of(new PublishPlanPrepareForm.Target(account.id(), account.identityVersion(),
                        scene.sceneKey(), scene.version(), grantId))));
        var target = plan.targets().getFirst();
        var prepared = packages.prepare(context, new PublishPackageVersionPrepareForm(context.getWorkspaceId(), target.targetId(),
                target.version(), fieldsJson, null, null, null, null));
        var review = packages.review(context, target.targetId(), Long.valueOf(prepared.packageVersionId()));
        assertThat(review.status()).isEqualTo("ready");
        var current = plans.detail(context, plan.planId());
        var currentTarget = current.targets().getFirst();
        var confirmation = new PublishPlanConfirmForm(context.getWorkspaceId(), plan.planId(), current.version(), uuid(),
                List.of(new PublishPlanConfirmForm.Target(currentTarget.targetId(), currentTarget.version(),
                        Long.valueOf(review.packageVersionId()), review.payloadHash(), grantId, review.executionContractHash())));
        return new PreparedDelivery(plan.planId(), confirmation);
    }

    private MockMultipartFile observationArtifact(String platformKey, PublishPlanResultVO.TargetResultVO success,
            PublishPlanResultVO.TargetResultVO rejected, PublishPlanResultVO.TargetResultVO unknown, TestEchoSupplier supplier) throws Exception {
        var picture = new BufferedImage(960, 240, BufferedImage.TYPE_INT_RGB);
        var graphics = picture.createGraphics();
        try {
            graphics.setColor(java.awt.Color.WHITE);
            graphics.fillRect(0, 0, picture.getWidth(), picture.getHeight());
            graphics.setColor(java.awt.Color.BLACK);
            graphics.drawString("Local OwnerFlow observations; NOT a production platform screenshot", 12, 24);
            graphics.drawString("Platform: " + platformKey, 12, 52);
            graphics.drawString("Saved draft attempt: " + success.attemptId(), 12, 80);
            graphics.drawString("Rejected attempt: " + rejected.attemptId(), 12, 108);
            graphics.drawString("Lost response attempt: " + unknown.attemptId() + "; claim version: " + unknown.claimVersion(), 12, 136);
            long calls = supplier.records().stream().filter(record -> platformKey.equals(record.platformKey())).count();
            graphics.drawString("Authenticated local HTTP request records: " + calls, 12, 164);
        } finally {
            graphics.dispose();
        }
        var bytes = new ByteArrayOutputStream();
        assertThat(ImageIO.write(picture, "png", bytes)).isTrue();
        return new MockMultipartFile("file", "ownerflow-observations.png", "image/png", bytes.toByteArray());
    }

    private record DeliveryObservation(Long planId, PublishPlanResultVO.TargetResultVO result) {}
    record PreparedDelivery(Long planId, PublishPlanConfirmForm confirmation) {}

    private PlatformAccountIdentityDTO connect(WorkspaceRequestContext context, PlatformAccountIdentityDTO account,
            PlatformSceneRuleRefDTO rule, long deadline) throws InterruptedException {
        return connect(context, account, rule, deadline, "test-secret:", "draft.write");
    }

    private PlatformAccountIdentityDTO connect(WorkspaceRequestContext context, PlatformAccountIdentityDTO account,
            PlatformSceneRuleRefDTO rule, long deadline, String secretPrefix, String expectedScope) throws InterruptedException {
        var originalStorage = connections.state(context, account.id()).credential();
        var credential = credentials.prepare(context, new AccountCredentialPrepareForm(context.getWorkspaceId(), account.id(),
                account.identityVersion(), account.authVersion(), originalStorage.credentialVersion(), uuid(), rule.sceneKey(), rule.ruleBundleId(), rule.ruleHash()));
        confirmAccountIntent(context, credential.commandId());
        var stored = credentials.execute(context, new AccountCredentialExecuteForm(context.getWorkspaceId(), credential.commandId(),
                secretPrefix + account.externalAccountId()));
        var current = identities.snapshot(context, account.id());
        return verifyStoredCredential(context, current, rule, stored.credentialVersion(), expectedScope, deadline);
    }

    private PlatformAccountIdentityDTO verifyStoredCredential(WorkspaceRequestContext context, PlatformAccountIdentityDTO current,
            PlatformSceneRuleRefDTO rule, Long credentialVersion, String expectedScope, long deadline) throws InterruptedException {
        Long accountId = current.id();
        var connection = connections.prepare(context, new AccountConnectionPrepareForm(context.getWorkspaceId(), accountId,
                current.identityVersion(), current.authVersion(), credentialVersion, AccountConnectionOperationEnum.VERIFY,
                uuid(), rule.sceneKey(), rule.ruleBundleId(), rule.ruleHash()));
        confirmAccountIntent(context, connection.commandId());
        var submitted = connections.submit(context, connection.commandId());
        assertThat(waitForOriginalJob(context, submitted.jobId(), submitted.commandId(), accountId, deadline).getStatus()).isEqualTo("completed");
        var verified = identities.snapshot(context, accountId);
        assertThat(verified.authStatus()).isEqualTo("authorized");
        assertThat(verified.identityBinding()).isEqualTo("providerVerified");
        assertThat(verified.scopes()).contains(expectedScope);
        return verified;
    }

    private ContentRevisionDTO freezeWork(WorkspaceRequestContext context) throws Exception {
        return freezeWork(context, "隔离协议作品");
    }

    private ContentRevisionDTO freezeWork(WorkspaceRequestContext context, String title) throws Exception {
        return freezeWork(context, title, false);
    }

    private ContentRevisionDTO freezeGallery(WorkspaceRequestContext context, String title) throws Exception {
        return freezeWork(context, title, true);
    }

    private ContentRevisionDTO freezeWork(WorkspaceRequestContext context, String title, boolean gallery) throws Exception {
        return freezeWork(context, title, gallery, false);
    }

    private ContentRevisionDTO freezeWork(WorkspaceRequestContext context, String title, boolean gallery,
            boolean twoImages) throws Exception {
        var bytes = new ByteArrayOutputStream();
        assertThat(ImageIO.write(new BufferedImage(640, 480, BufferedImage.TYPE_INT_RGB), "png", bytes)).isTrue();
        var image = images.upload(context, uuid(), new MockMultipartFile("file", "ownerflow.png", "image/png", bytes.toByteArray()));
        var brief = briefs.save(context, new CreativeBriefSaveForm(context.getWorkspaceId(), null, null, uuid(), null, null,
                new CreativeBriefInputDTO(CreationEntryEnum.CREATION, CreationModeEnum.GENERAL, CreationMethodEnum.INDEPENDENT,
                        gallery ? CreationContentTypeEnum.IMAGE : CreationContentTypeEnum.ARTICLE,
                        gallery ? "imageGallery" : "richArticle", null, null, "独立隔离协议作品", null, List.of(), null)));
        var richText = mapper.readTree("{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"隔离协议正文\"}]}]}");
        var evidence = new ContentDocumentDTO.ImageEvidence(1, image.contentType(), image.sizeBytes(), image.width(), image.height(), image.checksum());
        var media = new ArrayList<ContentDocumentDTO.MediaRef>();
        media.add(new ContentDocumentDTO.MediaRef(image.assetId(), gallery ? ContentMediaRoleEnum.GALLERY : ContentMediaRoleEnum.COVER, evidence));
        if (twoImages) {
            assertThat(gallery).isTrue();
            var secondBytes = new ByteArrayOutputStream();
            assertThat(ImageIO.write(new BufferedImage(480, 640, BufferedImage.TYPE_INT_RGB), "png", secondBytes)).isTrue();
            var secondImage = images.upload(context, uuid(), new MockMultipartFile("file", "ownerflow-second.png", "image/png", secondBytes.toByteArray()));
            media.add(new ContentDocumentDTO.MediaRef(secondImage.assetId(), ContentMediaRoleEnum.GALLERY,
                    new ContentDocumentDTO.ImageEvidence(1, secondImage.contentType(), secondImage.sizeBytes(), secondImage.width(),
                            secondImage.height(), secondImage.checksum())));
        }
        var document = new ContentDocumentDTO(gallery ? 4 : 3, gallery ? CreationContentTypeEnum.IMAGE : CreationContentTypeEnum.ARTICLE,
                gallery ? "imageGallery" : "richArticle", title, "", "",
                List.copyOf(media),
                gallery ? null : richText);
        var created = revisions.create(context, new ContentRevisionCreateForm(context.getWorkspaceId(), brief.briefId(), brief.version(), uuid(), document));
        var saved = revisions.save(context, new ContentRevisionSaveForm(context.getWorkspaceId(), created.contentItemId(), created.version(),
                created.working().contentBodyId(), created.working().bodyVersion(), document));
        return revisions.freeze(context, new ContentRevisionFreezeForm(context.getWorkspaceId(), saved.contentItemId(), saved.version(),
                saved.working().contentBodyId(), saved.working().bodyVersion(), saved.working().bodyHash()));
    }

    private void confirmAccountIntent(WorkspaceRequestContext context, Long commandId) {
        var form = new CommandConfirmForm();
        form.setWorkspaceId(context.getWorkspaceId());
        form.setCommandId(commandId);
        form.setDecision("confirmed");
        commands.confirmCommand(context, form);
    }

    private JobVO waitForOriginalJob(WorkspaceRequestContext context, Long jobId, Long commandId, Long accountId, long deadline) throws InterruptedException {
        do {
            var job = jobs.getJobDetailResponse(context.getWorkspaceId(), jobId, context.getOperatorUserId()).getJob();
            assertThat(job.getWorkspaceId()).isEqualTo(context.getWorkspaceId());
            assertThat(job.getJobId()).isEqualTo(jobId);
            assertThat(job.getCommandId()).isEqualTo(commandId);
            assertThat(job.getAccountId()).isEqualTo(accountId);
            if (JOB_TERMINAL.contains(job.getStatus())) return job;
            Thread.sleep(1000);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("OwnerFlow original job timed out: workspaceId=" + context.getWorkspaceId()
                + ", jobId=" + jobId + ", commandId=" + commandId + ", accountId=" + accountId);
    }

    private CurrentUserIdentity register(String kind) {
        String name = "ownerflow_" + kind + "_" + uuid().replace("-", "");
        var form = new UserRegisterForm();
        form.setName(name);
        form.setPassword(cn.hutool.crypto.digest.DigestUtil.md5Hex(uuid()));
        users.register(form);
        var row = userRows.selectOne(Wrappers.<TbUser>lambdaQuery().eq(TbUser::getName, name));
        assertThat(row).isNotNull();
        return new CurrentUserIdentity(row.getId(), row.getName(), row.getRole());
    }

    // 仅基础职责fixture：不直接写规则、账号连接、Command/Job/Attempt或任何业务终态。
    private void grantFoundationDuty(CurrentUserIdentity subject, AdminPermissionEnum... duties) {
        for (var duty : duties) {
            var row = new TbAdminPermissionGrant();
            row.setSubjectUserId(subject.userId());
            row.setPermissionKey(duty.getValue());
            row.setEnabled(true);
            row.setReason("隔离资产基础职责fixture");
            row.setCreateUserId(subject.userId());
            row.setUpdateUserId(subject.userId());
            assertThat(permissionRows.insert(row)).isEqualTo(1);
        }
    }

    private static WorkspaceRequestContext context(Long workspaceId, CurrentUserIdentity user) {
        return WorkspaceRequestContext.builder().workspaceId(workspaceId).operatorUserId(user.userId()).requestSource("admin").build();
    }

    private static String uuid() { return UUID.randomUUID().toString(); }
}
