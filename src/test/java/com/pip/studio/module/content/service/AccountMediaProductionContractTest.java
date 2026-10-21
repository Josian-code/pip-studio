package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.*;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.*;
import com.pip.studio.module.account.service.AccountProfileService;
import com.pip.studio.module.account.service.PlatformAccountIdentityService;
import com.pip.studio.module.account.service.SocialPlatformCatalogService;
import com.pip.studio.module.account.service.PlatformRuleValidationService;
import com.pip.studio.module.ai.model.dto.ManagedImageStepQuoteDTO;
import com.pip.studio.module.ai.model.dto.ManagedTextStepQuoteDTO;
import com.pip.studio.module.ai.model.dto.ManagedModelPolicySnapshotDTO;
import com.pip.studio.module.ai.model.dto.ManagedModelSpecDTO;
import com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO;
import com.pip.studio.module.ai.service.CreationModelSelectionService;
import com.pip.studio.module.ai.service.ManagedModelPolicyService;
import com.pip.studio.module.account.service.PlatformRuleSelectionService;
import com.pip.studio.module.content.model.form.CreativeBriefPrepareForm;
import com.pip.studio.module.ai.service.ManagedImageStepQuoteService;
import com.pip.studio.module.ai.service.ManagedTextModelInvocationService;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.entity.TbCreativeBrief;
import com.pip.studio.module.content.entity.TbCreativeBriefVersion;
import com.pip.studio.module.content.mapper.TbCreativeBriefMapper;
import com.pip.studio.module.content.mapper.TbCreativeBriefVersionMapper;
import com.pip.studio.module.content.model.dto.*;
import com.pip.studio.module.content.service.production.ArticleProductionStrategy;
import com.pip.studio.module.content.service.production.ContentProductionRegistry;
import com.pip.studio.module.content.service.production.ImageProductionRetryService;
import com.pip.studio.module.content.service.production.ImageProductionStrategy;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** 用真实合并、生产准备、Prompt 和不可变版本 Owner 证明新偏好进入执行冻结；不调用供应商。 */
class AccountMediaProductionContractTest {
    private final ContentProductionFixtures fixtures = new ContentProductionFixtures();
    private final ObjectMapper json = fixtures.mapper;
    private final CreativeRequirementService requirements = new CreativeRequirementService(fixtures.validation.getValidator());
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
    private final AccountProfileSnapshotDTO profile = new AccountProfileSnapshotDTO(11L, 21L, 3, 4, 2,
            "userConfirmed", new AccountProfileSpecDTO("教育账号", "教育", List.of("科学"), "家长", "zh-CN", "讲解者", "平实", "品牌色",
                    new AccountProfileSpecDTO.Constraints("温和", "共同要求", List.of(), List.of()),
                    new AccountProfileSpecDTO.MediaPreferences(
                            new AccountProfileSpecDTO.TextPreferences("先例子后解释", "简明", "具体来源"),
                            new AccountProfileSpecDTO.ImagePreferences("清晰插画", "主体居中", "9:16", 3),
                            new AccountProfileSpecDTO.VideoPreferences("实拍", null, null, null),
                            new AccountProfileSpecDTO.AudioPreferences("亲切", null, null, null),
                            new AccountProfileSpecDTO.CodePreferences(List.of("Java"), null, null, null))));
    @AfterEach void close() { fixtures.close(); }

    @Test void legacyReplicaBriefRestoresItsOriginalProfileAndContextHash() throws Exception {
        var raw = json.readTree(getClass().getResourceAsStream("/creation-fixtures/account-profile-v1-replica-brief.json"));
        assertThat(raw.path("expectedContextHash").asText())
                .isEqualTo("1a0c6097efaa8b4aad371d76e5e1b3245e2c78876b57a2181edf3093cecb2636");
        var row = new TbCreativeBrief();
        row.setId(42L); row.setWorkspaceId(11L); row.setVersion(3L); row.setSchemaVersion(1);
        row.setCreationMode("social"); row.setCreationMethod("replica"); row.setContentType("article");
        row.setPlatformAccountId(21L); row.setSourceSnapshotId(81L); row.setStatus("ready");
        row.setInputJson(raw.path("input").toString()); row.setAccountProfileJson(raw.path("accountProfile").toString());
        var rows = mock(TbCreativeBriefMapper.class);
        when(rows.selectOne(any())).thenReturn(row);
        var references = mock(CreativeSourceReferenceService.class);
        when(references.normalize(anyList())).thenAnswer(call -> call.getArgument(0));
        var currentProfiles = mock(AccountProfileService.class);
        var service = new CreativeBriefService(rows, mock(WorkspaceService.class), currentProfiles,
                mock(PlatformAccountIdentityService.class), mock(SocialPlatformCatalogService.class), requirements,
                references, mock(AuditLogService.class), mock(IdentifierGenerator.class), json, fixtures.validation.getValidator());
        var restored = service.detail(context, 42L);
        assertThat(restored.preview().accountProfile().schemaVersion()).isEqualTo(1);
        assertThat(restored.preview().accountProfile().profile().mediaPreferences()).isNull();
        assertThat(restored.preview().requirements().mediaPreferences()).isNull();
        assertThat(restored.preview().input().replicaMethod().contextHash()).isEqualTo(raw.path("expectedContextHash").asText());
        assertThat(json.writeValueAsString(restored.preview().accountProfile())).isEqualTo(row.getAccountProfileJson());
        verifyNoInteractions(currentProfiles);
        verify(rows, never()).updateById(any(TbCreativeBrief.class));
    }

    @Test void onlyCurrentMediumIsAdoptedAndExplicitRequirementsWin() {
        var article = requirements.merge(CreativeRequirementsDTO.empty(), profile, CreationContentTypeEnum.ARTICLE);
        assertThat(article.mediaPreferences().text().structure()).isEqualTo("先例子后解释");
        assertThat(article.mediaPreferences().image()).isNull();
        assertThat(article.mediaPreferences().video()).isNull();
        assertThat(article.effective().imageCount()).isNull();
        var image = requirements.merge(CreativeRequirementsDTO.empty(), profile, CreationContentTypeEnum.IMAGE);
        assertThat(image.effective().imageCount()).isEqualTo(3);
        assertThat(image.mediaPreferences().text()).isNull();
        assertThat(image.contentDefaults().image().canvas().ratioWidth()).isEqualTo(9);
        assertThat(image.origins()).contains(new CreativeRequirementMergeDTO.FieldOrigin(
                CreativeRequirementFieldEnum.IMAGE_COUNT, CreativeRequirementOriginEnum.ACCOUNT, false));
        var explicit = new CreativeRequirementsDTO(null, null, null, null, null, "", "", null, null,
                null, null, null, 1024, 1024, 1, null);
        var override = requirements.merge(explicit, profile, CreationContentTypeEnum.IMAGE);
        assertThat(override.effective().imageCount()).isEqualTo(1);
        assertThat(override.mediaPreferences().image().style()).isNull();
        assertThat(override.mediaPreferences().image().composition()).isEqualTo("主体居中");
        assertThat(requirements.merge(explicit, profile, CreationContentTypeEnum.ARTICLE).mediaPreferences().text().structure())
                .isEqualTo("先例子后解释");
        assertThat(requirements.merge(CreativeRequirementsDTO.empty(), profile, CreationContentTypeEnum.VIDEO).mediaPreferences()).isNull();
        assertThat(requirements.merge(CreativeRequirementsDTO.empty(), null, CreationContentTypeEnum.IMAGE).mediaPreferences()).isNull();
    }

    @Test void articlePreferenceIsInActualPromptAndRecoverableFrozenVersion() throws Exception {
        var template = fixtures.input("article");
        var user = CreativeRequirementsDTO.empty();
        var input = socialInput(template.input(), user);
        var merge = requirements.merge(user, profile, CreationContentTypeEnum.ARTICLE);
        var text = mock(ManagedTextModelInvocationService.class);
        when(text.quote(any(), any())).thenAnswer(call -> new ManagedTextStepQuoteDTO(
                fixtures.textHash.frozenInputHash(call.getArgument(1)), new BigDecimal("10.0000")));
        when(text.frozenInputHash(any())).thenAnswer(call -> fixtures.textHash.frozenInputHash(call.getArgument(0)));
        var strategy = new ArticleProductionStrategy(text, mock(CreativeGenerationOutputService.class), json, fixtures.validation.getValidator());
        var platform = platform(input);
        var brief = brief(input, merge);
        var steps = strategy.prepareSteps(new ContentProductionInputContextDTO(context, brief, null, platform,
                template.textSteps().getFirst().policy()));
        assertThat(steps.textSteps().getFirst().promptVersion()).isEqualTo(ArticleProductionStrategy.MEDIA_ARTICLE_PROMPT_VERSION);
        assertThat(steps.textSteps().getFirst().invocation().userPrompt()).contains("accountMediaPreferences", "先例子后解释", "具体来源")
                .contains("教育账号", "教育", "科学", "家长", "zh-CN", "讲解者", "平实", "温和", "共同要求")
                .doesNotContain("实拍", "亲切", "Java", "清晰插画");
        var frozen = frozen(input, merge, platform, steps, strategy.descriptor().ref());
        var recovered = recover(frozen, new ContentProductionRegistry(List.of(strategy)));
        assertThat(recovered.requirements().mediaPreferences()).isEqualTo(merge.mediaPreferences());
        assertThat(recovered.accountProfile()).isEqualTo(profile);
        assertThat(recovered.textSteps()).isEqualTo(steps.textSteps());
        verify(text, never()).invoke(any(), any(), any(), any(), any(), any());
    }

    @Test void imageCountAndVisualPreferencesReachActualQuotedStepsAndFreeze() throws Exception {
        var template = fixtures.input("image");
        var user = new CreativeRequirementsDTO(null, null, null, null, null, null, null, null, null,
                null, null, null, 1024, 1024, null, null);
        var input = socialInput(template.input(), user);
        var merge = requirements.merge(user, profile, CreationContentTypeEnum.IMAGE);
        var image = mock(ManagedImageStepQuoteService.class);
        when(image.quote(any(), any())).thenAnswer(call -> new ManagedImageStepQuoteDTO(
                fixtures.imageHash.frozenInputHash(call.getArgument(1)), new BigDecimal("10.0000")));
        when(image.frozenInputHash(any())).thenAnswer(call -> fixtures.imageHash.frozenInputHash(call.getArgument(0)));
        var strategy = new ImageProductionStrategy(image, null, null, null, mock(ImageProductionRetryService.class),
                fixtures.documents, null, json, fixtures.validation.getValidator());
        var platform = platform(input);
        var steps = strategy.prepareSteps(new ContentProductionInputContextDTO(context, brief(input, merge), null, platform,
                template.imageSteps().getFirst().policy()));
        assertThat(steps.imageSteps()).hasSize(3);
        assertThat(steps.maximumQuotaUnits()).isEqualByComparingTo("30.0000");
        for (var step : steps.imageSteps()) {
            assertThat(step.promptVersion()).isEqualTo(ImageProductionStrategy.MEDIA_IMAGE_PROMPT_VERSION);
            assertThat(step.invocation().size()).isEqualTo("1024x1024");
            assertThat(step.invocation().prompt()).contains("accountMediaPreferences", "清晰插画", "主体居中")
                    .contains("教育账号", "科学", "家长", "zh-CN", "讲解者", "品牌色", "温和", "共同要求")
                    .doesNotContain("先例子后解释", "实拍", "亲切", "Java", "9:16");
        }
        var frozen = frozen(input, merge, platform, steps, strategy.descriptor().ref());
        assertThat(recover(frozen, new ContentProductionRegistry(List.of(strategy))).imageSteps()).isEqualTo(steps.imageSteps());
    }

    @Test void mediaFreezeRequiresItsDeclaredProfileAndPromptGeneration() throws Exception {
        for (String type : List.of("article", "image")) {
            var template = fixtures.input(type);
            var user = type.equals("article") ? CreativeRequirementsDTO.empty()
                    : new CreativeRequirementsDTO(null, null, null, null, null, null, null, null, null,
                        null, null, null, 1024, 1024, 1, null);
            var input = socialInput(template.input(), user);
            var merge = requirements.merge(user, profile, input.contentType());
            var steps = new ContentProductionStepsDTO(template.textSteps(), template.imageSteps(), template.maximumQuotaUnits());
            var candidate = frozen(input, merge, platform(input), steps, new ContentProductionRefDTO("neutral_" + type, 1));
            // 原样历史 Prompt 不能声明已经采用新的媒体字段，即使原字节摘要和报价均合法。
            assertThatThrownBy(() -> recover(candidate, fixtures.registry)).isInstanceOf(BusinessException.class)
                    .extracting("codeInt").isEqualTo(Code.CREATIVE_BRIEF_VERSION_INVALID.getCode());
        }
        var template = fixtures.input("article");
        var input = socialInput(template.input(), CreativeRequirementsDTO.empty());
        var merge = requirements.merge(input.requirements(), profile, input.contentType());
        var oldStep = template.textSteps().getFirst();
        var mediaStep = new CreativeFrozenInputDTO.TextStep(oldStep.stepKey(), ArticleProductionStrategy.MEDIA_ARTICLE_PROMPT_VERSION,
                oldStep.outputContract(), oldStep.policy(), oldStep.invocation(), oldStep.quote());
        var p = profile.profile();
        var legacyProfile = new AccountProfileSnapshotDTO(profile.workspaceId(), profile.accountId(), profile.identityVersion(),
                profile.profileVersion(), 1, profile.source(), new AccountProfileSpecDTO(p.positioning(), p.domain(), p.topics(),
                    p.audience(), p.languageTag(), p.writingPersona(), p.writingStyle(), p.visualStyle(), p.constraints(), null));
        var candidate = new CreativeFrozenInputDTO(2, 11L, 42L, 3L, input, legacyProfile, merge, null, platform(input),
                List.of(mediaStep), List.of(), template.maximumQuotaUnits(), new ContentProductionRefDTO("neutral_article", 1));
        assertThatThrownBy(() -> recover(candidate, fixtures.registry)).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.CREATIVE_BRIEF_VERSION_INVALID.getCode());
    }

    @Test void structuredImageDefaultsResolveRealCanvasAndFreezeThreeQuotedSteps() throws Exception {
        var old = fixtures.input("image");
        var p = profile.profile();
        var adopted = new AccountProfileSnapshotDTO(11L, 21L, 3, 5, 3, "userConfirmed",
                new AccountProfileSpecDTO(p.positioning(), p.domain(), p.topics(), p.audience(), p.languageTag(),
                        p.writingPersona(), p.writingStyle(), p.visualStyle(), p.constraints(), p.mediaPreferences(),
                        new AccountContentDefaultsDTO(null, new AccountContentDefaultsDTO.Image(null, 3), null, null)),
                new AccountContentDefaultsDTO(null, new AccountContentDefaultsDTO.Image(
                        new AccountContentDefaultsDTO.Canvas(AccountCanvasModeEnum.RATIO, 16, 9, null, null), 5), null, null),
                List.of("image"), null);
        var input = socialInput(old.input(), CreativeRequirementsDTO.empty());
        var merge = requirements.merge(input.requirements(), adopted, CreationContentTypeEnum.IMAGE);
        assertThat(merge.effective().widthPx()).isNull();
        assertThat(merge.effective().imageCount()).isEqualTo(3);
        var quote = mock(ManagedImageStepQuoteService.class);
        when(quote.quote(any(), any())).thenAnswer(call -> new ManagedImageStepQuoteDTO(
                fixtures.imageHash.frozenInputHash(call.getArgument(1)), new BigDecimal("10.0000")));
        when(quote.frozenInputHash(any())).thenAnswer(call -> fixtures.imageHash.frozenInputHash(call.getArgument(0)));
        var strategy = new ImageProductionStrategy(quote, null, null, null, mock(ImageProductionRetryService.class),
                fixtures.documents, null, json, fixtures.validation.getValidator());
        var selections = mock(CreationModelSelectionService.class);
        var policies = mock(ManagedModelPolicyService.class);
        var identities = mock(PlatformAccountIdentityService.class);
        var catalog = mock(SocialPlatformCatalogService.class);
        var rules = mock(PlatformRuleSelectionService.class);
        when(identities.snapshot(context, 21L)).thenReturn(new PlatformAccountIdentityDTO(21L, 11L, 0L,
                "fixture", "账号", "", "", "userReported", 3, null, "unconfigured", 1, List.of(), null, null, false));
        when(catalog.platform("fixture")).thenReturn(new SocialPlatformRefDTO(1L, "fixture", "平台", "active", true, true, false, 1L));
        var scene = new PlatformSceneRefDTO(2L, "fixture", input.sceneKey(), "图片", "image", "imageGallery",
                "serverApi", "saveDraft", "draft", 91L, null, false, false, 1L);
        when(catalog.scene(input.sceneKey())).thenReturn(scene);
        var mediaRule = new PlatformRuleSpecDTO.MediaRuleDTO("images", List.of("image/png"), 1, 20, null, null, null, null, null);
        var spec = new PlatformRuleSpecDTO(1, "fixture", 1, 1, "fixture", List.of(), json.createObjectNode(),
                List.of(), List.of(mediaRule), "fixture", 1);
        var rule = new PlatformSceneRuleRefDTO(91L, input.sceneKey(), 1, 1L, "active", "a".repeat(64), spec);
        when(rules.forTarget(scene, context, 21L)).thenReturn(new PlatformRuleSelectionService.Selection(rule, false));
        when(rules.isActive(scene, rule)).thenReturn(true);
        var oldPolicy = old.imageSteps().getFirst().policy();
        var policySpec = oldPolicy.spec();
        var imageSpec = new ManagedModelSpecDTO(policySpec.schemaVersion(), policySpec.endpointRef(), policySpec.model(),
                policySpec.maxInputCharacters(), policySpec.maxOutputTokens(), policySpec.timeoutSeconds(),
                List.of("1792x1008", "1024x1024", "1280x720"), policySpec.dataHandlingNotice(), null, policySpec.imagePrice());
        var policy = new ManagedModelPolicySnapshotDTO(oldPolicy.id(), oldPolicy.policyKey(), oldPolicy.name(),
                oldPolicy.role(), oldPolicy.protocol(), imageSpec, oldPolicy.endpointIdentityHash(), oldPolicy.configurationHash(), true, true, 1L);
        when(selections.preview(eq(context), eq(CreationModelRoleEnum.IMAGE), any(), any())).thenReturn(new ModelSelectionPreviewDTO(
                policy.role(), CreationModelSourceEnum.MANAGED, policy.id(), policy.version(), policy.configurationHash(),
                policy.name(), policy.spec().model(), policy.protocol(), ModelSelectionReasonEnum.CONFIGURED,
                policy.spec().dataHandlingNotice(), null, policy.spec().imagePrice()));
        when(policies.detail(policy.id())).thenReturn(policy);
        var owner = new CreativeGenerationInputService(catalog, rules, identities, selections, policies, new ContentProductionRegistry(List.of(strategy)));
        var brief = new CreativeBriefSnapshotDTO(42L, 11L, 3L, 1, CreativeBriefStatusEnum.READY, null,
                new CreativeBriefPreviewDTO(input, adopted, merge, List.of(), true, false));
        var prepared = owner.prepare(context, brief, null, new CreativeBriefPrepareForm(11L, 42L, 3L, null, null));
        assertThat(prepared.requirements().effective().widthPx()).isEqualTo(1280);
        assertThat(prepared.requirements().effective().heightPx()).isEqualTo(720);
        assertThat(prepared.imageSteps()).hasSize(3);
        assertThat(prepared.maximumQuotaUnits()).isEqualByComparingTo("30.0000");
        assertThat(prepared.requirements().origins()).anyMatch(origin -> origin.field() == CreativeRequirementFieldEnum.WIDTH_PX
                && origin.origin() == CreativeRequirementOriginEnum.PLATFORM);
        assertThat(recover(prepared, new ContentProductionRegistry(List.of(strategy))).requirements()).isEqualTo(prepared.requirements());
        var withoutScene = new CreativeBriefInputDTO(input.entry(), input.creationMode(), input.creationMethod(),
                input.contentType(), input.presentationSubtype(), input.accountId(), null, input.intent(), input.requirements(),
                input.sources(), input.replicaMethod(), input.factDecisions());
        var profileOnlyBrief = new CreativeBriefSnapshotDTO(42L, 11L, 3L, 1, CreativeBriefStatusEnum.READY, null,
                new CreativeBriefPreviewDTO(withoutScene, adopted, merge, List.of(), true, false));
        clearInvocations(catalog, rules);
        var profileOnly = owner.prepare(context, profileOnlyBrief, null, new CreativeBriefPrepareForm(11L, 42L, 3L, null, null));
        assertThat(profileOnly.schemaVersion()).isEqualTo(3);
        assertThat(profileOnly.platform()).isNull();
        assertThat(profileOnly.accountProfile()).isEqualTo(adopted);
        assertThat(profileOnly.imageSteps()).hasSize(3);
        assertThat(recover(profileOnly, new ContentProductionRegistry(List.of(strategy))).requirements()).isEqualTo(profileOnly.requirements());
        verifyNoInteractions(catalog, rules);
        var invalidLegacy = new CreativeFrozenInputDTO(2, profileOnly.workspaceId(), profileOnly.briefId(), profileOnly.briefHeadVersion(),
                profileOnly.input(), profileOnly.accountProfile(), profileOnly.requirements(), profileOnly.source(), null,
                profileOnly.textSteps(), profileOnly.imageSteps(), profileOnly.maximumQuotaUnits(), profileOnly.productionRef());
        assertThatThrownBy(() -> recover(invalidLegacy, new ContentProductionRegistry(List.of(strategy))))
                .isInstanceOf(BusinessException.class).extracting("codeInt").isEqualTo(Code.CREATIVE_BRIEF_VERSION_INVALID.getCode());
        when(policies.detail(policy.id())).thenReturn(oldPolicy);
        clearInvocations(quote);
        assertThatThrownBy(() -> owner.prepare(context, brief, null, new CreativeBriefPrepareForm(11L, 42L, 3L, null, null)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("16:9");
        verify(quote, never()).quote(any(), any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void structuredArticleDefaultsEnterTheActualPromptAndTemporaryValuesOverrideIndependently(boolean inheritPlatform) throws Exception {
        var p = profile.profile();
        var defaults = new AccountContentDefaultsDTO(new AccountContentDefaultsDTO.Article(1200, 6, 3), null, null, null);
        var adopted = new AccountProfileSnapshotDTO(11L, 21L, 3, 5, 3, "userConfirmed",
                new AccountProfileSpecDTO(p.positioning(), p.domain(), p.topics(), p.audience(), p.languageTag(),
                        p.writingPersona(), p.writingStyle(), p.visualStyle(), p.constraints(), p.mediaPreferences(),
                        inheritPlatform ? null : defaults), inheritPlatform ? defaults : null, List.of("article"), null);
        var user = new CreativeRequirementsDTO(null, null, null, null, null, "本次更简洁", null, null, null,
                null, null, null, null, null, null, null, 800, null);
        var input = socialInput(fixtures.input("article").input(), user);
        var merge = requirements.merge(user, adopted, CreationContentTypeEnum.ARTICLE);
        assertThat(merge.effective().targetWords()).isEqualTo(800);
        assertThat(merge.effective().paragraphCount()).isEqualTo(6);
        assertThat(merge.effective().imageCount()).isNull();
        assertThat(merge.mediaPreferences().text().structure()).isEqualTo("先例子后解释");
        var text = mock(ManagedTextModelInvocationService.class);
        when(text.quote(any(), any())).thenAnswer(call -> new ManagedTextStepQuoteDTO(
                fixtures.textHash.frozenInputHash(call.getArgument(1)), new BigDecimal("10.0000")));
        var strategy = new ArticleProductionStrategy(text, mock(CreativeGenerationOutputService.class), json, fixtures.validation.getValidator());
        var brief = new CreativeBriefSnapshotDTO(42L, 11L, 3L, 1, CreativeBriefStatusEnum.READY, null,
                new CreativeBriefPreviewDTO(input, adopted, merge, List.of(), true, false));
        var steps = strategy.prepareSteps(new ContentProductionInputContextDTO(context, brief, null, platform(input),
                fixtures.input("article").textSteps().getFirst().policy()));
        assertThat(steps.textSteps().getFirst().promptVersion()).isEqualTo(ArticleProductionStrategy.DEFAULTS_ARTICLE_PROMPT_VERSION);
        assertThat(steps.textSteps().getFirst().invocation().userPrompt()).contains("\"targetWords\":800", "\"paragraphCount\":6", "先例子后解释");
    }

    private CreativeFrozenInputDTO recover(CreativeFrozenInputDTO frozen, ContentProductionRegistry registry) throws Exception {
        var raw = json.writeValueAsString(frozen);
        var row = new TbCreativeBriefVersion();
        row.setId(71L); row.setWorkspaceId(11L); row.setBriefId(42L); row.setBriefHeadVersion(3L);
        row.setSchemaVersion(frozen.schemaVersion()); row.setVersionNo(1L); row.setContentType(frozen.input().contentType().getValue());
        row.setPlatformAccountId(frozen.input().accountId());
        row.setInputJson(raw); row.setInputHash(DigestUtil.sha256Hex(raw));
        var rows = mock(TbCreativeBriefVersionMapper.class);
        when(rows.selectOne(any())).thenReturn(row);
        var references = mock(CreativeSourceReferenceService.class);
        when(references.normalize(anyList())).thenAnswer(call -> call.getArgument(0));
        var rules = mock(PlatformRuleValidationService.class);
        if (frozen.platform() != null) {
            when(rules.compile(frozen.platform().spec())).thenReturn(new PlatformRuleCompilationDTO("{}", "a".repeat(64), frozen.platform().spec()));
        }
        var service = new CreativeBriefVersionService(mock(CreativeBriefService.class), mock(CreativeSourceSnapshotService.class), references,
                mock(CreativeGenerationInputService.class), registry, rules, mock(TbCreativeBriefMapper.class), rows,
                mock(WorkspaceService.class), mock(AuditLogService.class), mock(IdentifierGenerator.class), fixtures.validation.getValidator(), json);
        return service.detail(context, 71L).preparation().input();
    }

    private CreativeBriefInputDTO socialInput(CreativeBriefInputDTO template, CreativeRequirementsDTO user) {
        return new CreativeBriefInputDTO(template.entry(), CreationModeEnum.SOCIAL, template.creationMethod(), template.contentType(),
                template.presentationSubtype(), 21L, "fixture." + template.contentType().getValue(), template.intent(), user,
                template.sources(), null, List.of());
    }
    private CreativeBriefSnapshotDTO brief(CreativeBriefInputDTO input, CreativeRequirementMergeDTO merge) {
        return new CreativeBriefSnapshotDTO(42L, 11L, 3L, 1, CreativeBriefStatusEnum.READY, null,
                new CreativeBriefPreviewDTO(input, profile, merge, List.of(), true, false));
    }
    private CreativeFrozenInputDTO.PlatformSnapshot platform(CreativeBriefInputDTO input) {
        var spec = new PlatformRuleSpecDTO(1, "fixture", 1, 1, "fixture", List.of(), json.createObjectNode(), List.of(), List.of(), "fixture", 1, null);
        return new CreativeFrozenInputDTO.PlatformSnapshot("fixture", "演示平台", 1L, input.sceneKey(), "演示场景", 1L,
                input.presentationSubtype(), 91L, 1, "a".repeat(64), spec);
    }
    private CreativeFrozenInputDTO frozen(CreativeBriefInputDTO input, CreativeRequirementMergeDTO merge,
            CreativeFrozenInputDTO.PlatformSnapshot platform, ContentProductionStepsDTO steps, ContentProductionRefDTO ref) {
        return new CreativeFrozenInputDTO(2, 11L, 42L, 3L, input, profile, merge, null, platform,
                steps.textSteps(), steps.imageSteps(), steps.maximumQuotaUnits(), ref);
    }
}
