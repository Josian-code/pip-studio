package com.pip.studio.module.content.service;

import com.pip.studio.common.enums.*;
import com.pip.studio.module.account.service.PlatformAccountIdentityService;
import com.pip.studio.module.account.service.PlatformRuleSelectionService;
import com.pip.studio.module.account.service.SocialPlatformCatalogService;
import com.pip.studio.module.ai.model.dto.ManagedTextStepQuoteDTO;
import com.pip.studio.module.ai.model.dto.ManagedImageStepQuoteDTO;
import com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO;
import com.pip.studio.module.ai.service.CreationModelSelectionService;
import com.pip.studio.module.ai.service.ManagedModelPolicyService;
import com.pip.studio.module.content.model.dto.*;
import com.pip.studio.module.content.model.form.CreativeBriefPrepareForm;
import com.pip.studio.module.content.service.production.*;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** 公共输入 Owner 调用真实策略，只有报价边界被替代；资产本身不运行收费调用。 */
class ContentProductionInputDispatchTest {
    private final ContentProductionFixtures fixtures = new ContentProductionFixtures();
    @AfterEach void close() { fixtures.close(); }

    @Test void publicOwnerDispatchesBothProducersAndFreezesVersionedStepHashes() throws Exception {
        var context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
        var text = spy(fixtures.textHash);
        var imageQuote = spy(fixtures.imageHash);
        var selections = mock(CreationModelSelectionService.class);
        var policies = mock(ManagedModelPolicyService.class);
        var article = new ArticleProductionStrategy(text, mock(CreativeGenerationOutputService.class), fixtures.mapper, fixtures.validation.getValidator(), org.mockito.Mockito.mock(com.pip.studio.module.ai.service.WorkspaceTextModelInvocationService.class));
        var image = new ImageProductionStrategy(imageQuote, null, null, null, mock(ImageProductionRetryService.class),
                fixtures.documents, null, fixtures.mapper, fixtures.validation.getValidator());
        var registry = new ContentProductionRegistry(List.of(article, image));
        var owner = new CreativeGenerationInputService(mock(SocialPlatformCatalogService.class), mock(PlatformRuleSelectionService.class),
                mock(PlatformAccountIdentityService.class), selections, policies, registry);
        for (String type : List.of("article", "image")) {
            var old = fixtures.input(type);
            var policy = type.equals("article") ? old.textSteps().getFirst().policy() : old.imageSteps().getFirst().policy();
            when(selections.preview(eq(context), eq(policy.role()), any(), any())).thenReturn(new ModelSelectionPreviewDTO(
                    policy.role(), CreationModelSourceEnum.MANAGED, policy.id(), policy.version(), policy.configurationHash(),
                    policy.name(), policy.spec().model(), policy.protocol(), ModelSelectionReasonEnum.CONFIGURED,
                    policy.spec().dataHandlingNotice(), policy.spec().textPrice(), policy.spec().imagePrice()));
            when(policies.detail(23L)).thenReturn(policy);
            if (type.equals("article")) {
                doAnswer(call -> new ManagedTextStepQuoteDTO(text.frozenInputHash(call.getArgument(1)), old.maximumQuotaUnits()))
                        .when(text).quote(eq(context), any());
            } else {
                doAnswer(call -> new ManagedImageStepQuoteDTO(imageQuote.frozenInputHash(call.getArgument(1)), old.maximumQuotaUnits()))
                        .when(imageQuote).quote(eq(context), any());
            }
            var brief = new CreativeBriefSnapshotDTO(42L, 11L, 3L, 1, CreativeBriefStatusEnum.INCOMPLETE, null,
                    new CreativeBriefPreviewDTO(old.input(), null, old.requirements(), List.of(), true, false));
            var prepared = owner.prepare(context, brief, null, new CreativeBriefPrepareForm(11L, 42L, 3L, null, null));
            assertThat(prepared.schemaVersion()).isEqualTo(3);
            assertThat(prepared.productionRef()).isEqualTo(registry.prepareFor(old.input().contentType(), null).descriptor().ref());
            assertThat(prepared.input().presentationSubtype()).isNull();
            if (type.equals("article")) {
                var step = prepared.textSteps().getFirst();
                assertThat(step.promptVersion()).isEqualTo(ArticleProductionStrategy.EDITORIAL_ARTICLE_PROMPT_VERSION);
                assertThat(step.quote().inputHash()).isEqualTo(text.frozenInputHash(step.invocation()));
                assertThat(step.userPrompt()).contains(old.input().intent());
                registry.resolveFrozen(old).validateFrozen(old);
            } else assertThat(prepared.textSteps()).isEqualTo(old.textSteps());
            assertThat(prepared.imageSteps()).isEqualTo(old.imageSteps());
            registry.resolveFrozen(prepared).validateFrozen(prepared);
            verify(selections).preview(eq(context), eq(policy.role()), any(), any());
        }
    }
}
