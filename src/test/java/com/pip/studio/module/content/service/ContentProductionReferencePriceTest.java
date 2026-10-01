package com.pip.studio.module.content.service;

import com.pip.studio.module.ai.model.dto.ImageModelPriceSpecDTO;
import com.pip.studio.module.ai.model.dto.ManagedModelSpecDTO;
import com.pip.studio.module.ai.model.dto.ManagedModelPolicySnapshotDTO;
import com.pip.studio.module.ai.model.dto.ManagedImageStepInputDTO;
import com.pip.studio.module.ai.model.dto.ManagedImageStepQuoteDTO;
import com.pip.studio.module.content.model.dto.ContentProductionRefDTO;
import com.pip.studio.module.content.model.dto.CreativeFrozenInputDTO;
import com.pip.studio.module.content.service.production.ImageProductionStrategy;
import com.pip.studio.module.material.model.dto.MaterialFrozenImageRefDTO;
import com.pip.studio.common.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 参考图与纯生图价格不相同，冻结验证必须按实际请求类型校验；不调用供应商。 */
class ContentProductionReferencePriceTest {
    private final ContentProductionFixtures fixtures = new ContentProductionFixtures();
    @AfterEach void close() { fixtures.close(); }

    @Test void referenceUsesItsOwnFrozenPriceAndCannotClaimThePlainPrice() throws Exception {
        var old = fixtures.input("image");
        var step = old.imageSteps().getFirst();
        var policy = step.policy();
        var spec = policy.spec();
        var priced = new ManagedModelSpecDTO(spec.schemaVersion(), spec.endpointRef(), spec.model(), spec.maxInputCharacters(),
                spec.maxOutputTokens(), spec.timeoutSeconds(), spec.imageSizes(), spec.dataHandlingNotice(), null,
                new ImageModelPriceSpecDTO(2, BigDecimal.TEN, new BigDecimal("15")));
        var frozenPolicy = new ManagedModelPolicySnapshotDTO(policy.id(), policy.policyKey(), policy.name(), policy.role(),
                policy.protocol(), priced, policy.endpointIdentityHash(), policy.configurationHash(), policy.enabled(), policy.selectedDefault(), policy.version());
        var invocation = new ManagedImageStepInputDTO(2, step.invocation().policyId(), step.invocation().configurationHash(),
                step.invocation().prompt(), step.invocation().size(), new MaterialFrozenImageRefDTO(0, "fixture/reference.png", "b".repeat(64), "image/png", 100L, 1024, 1024));
        String hash = fixtures.imageHash.frozenInputHash(invocation);
        var correct = input(old, new CreativeFrozenInputDTO.ImageStep(step.stepKey(), ImageProductionStrategy.IMAGE_REFERENCE_PROMPT_VERSION,
                step.outputContract(), frozenPolicy, invocation, new ManagedImageStepQuoteDTO(hash, new BigDecimal("15"))), new BigDecimal("15"));
        assertThatCode(() -> fixtures.image.validateFrozen(correct)).doesNotThrowAnyException();
        var wrong = input(old, new CreativeFrozenInputDTO.ImageStep(step.stepKey(), ImageProductionStrategy.IMAGE_REFERENCE_PROMPT_VERSION,
                step.outputContract(), frozenPolicy, invocation, new ManagedImageStepQuoteDTO(hash, BigDecimal.TEN)), BigDecimal.TEN);
        assertThatThrownBy(() -> fixtures.image.validateFrozen(wrong)).isInstanceOf(BusinessException.class);
    }

    private CreativeFrozenInputDTO input(CreativeFrozenInputDTO old, CreativeFrozenInputDTO.ImageStep step, BigDecimal maximum) {
        return new CreativeFrozenInputDTO(2, old.workspaceId(), old.briefId(), old.briefHeadVersion(), old.input(), old.accountProfile(),
                old.requirements(), old.source(), old.platform(), List.of(), List.of(step), maximum, new ContentProductionRefDTO("neutral_image", 1));
    }
}
