package com.pip.studio.module.publish.service.fixture;

import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformConfigPackageDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.service.PlatformConfigPackageCodec;
import com.pip.studio.module.account.service.PlatformEvidenceService;
import com.pip.studio.module.account.service.PlatformRuleValidationService;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutorRegistry;
import com.pip.studio.module.publish.service.adapter.PublishPackageProjectorRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.util.List;

import static com.pip.studio.common.util.JsonPayloads.parseJson;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlatformConfigExpansionContractTest {

    @Test
    void independentPlatformPackagesUseOneRegisteredProtocolButDifferentRules() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var rules = new PlatformRuleValidationService();
            var evidence = new PlatformEvidenceService(null, null, null, null, null, null, validator);
            var codec = new PlatformConfigPackageCodec(validator, rules, evidence);
            String alphaKey = "test_echo_" + java.util.UUID.randomUUID().toString().replace("-", "");
            String betaKey = "test_echo_" + java.util.UUID.randomUUID().toString().replace("-", "");
            PlatformConfigPackageDTO alpha = codec.read(TestEchoConfigPackages.alpha(codec, alphaKey, "test_echo_endpoint"));
            PlatformConfigPackageDTO beta = codec.read(TestEchoConfigPackages.beta(codec, betaKey, "test_echo_endpoint"));
            assertThatThrownBy(() -> codec.read(TestEchoConfigPackages.beta(codec, betaKey, "test_echo_endpoint")
                    .replace("Echo Beta", "Echo Forged")))
                    .isInstanceOf(BusinessException.class)
                    .extracting("codeInt").isEqualTo(Code.PLATFORM_CONFIG_PACKAGE_INVALID.getCode());
            var protocol = new TestEchoProtocolConfiguration();
            var environment = new MockEnvironment();
            environment.setActiveProfiles("test");
            var adapters = new PublishAdapterRegistry(List.of(protocol.testEchoAdapterDefinition()), environment);
            var projectors = new PublishPackageProjectorRegistry(
                    List.of(protocol.testEchoProjector(null, new ObjectMapper())));
            var executors = new PublishDeliveryExecutorRegistry(
                    List.of(protocol.testEchoExecutor(new ObjectMapper(), null, null, null, null)));

            assertThat(alpha.manifest().platformKey()).isNotEqualTo(beta.manifest().platformKey());
            assertThat(alpha.packageHash()).isNotEqualTo(beta.packageHash());
            assertThat(protocol.testEchoConnectionClient(null).platformKeys()).isEmpty();
            assertThat(alpha.manifest().formatVersion()).isEqualTo(2);
            assertThat(beta.manifest().formatVersion()).isEqualTo(2);
            for (var config : List.of(alpha, beta)) {
                var scene = config.manifest().scenes().getFirst();
                var ref = scene(config);
                assertThat(scene.rule().adapterKey()).isEqualTo("test_echo_adapter");
                assertThat(adapters.compatibility(ref, scene.rule()).blockedReasons()).isEmpty();
                assertThat(projectors.available(scene.rule().adapterKey(), ref)).isTrue();
                assertThat(executors.available(scene.rule().adapterKey(), ref)).isTrue();
            }
            assertThat(rules.acceptsFields(alpha.manifest().scenes().getFirst().rule(),
                    parseJson("{\"title\":\"有效标题\",\"content\":\"正文\"}"))).isTrue();
            assertThat(rules.acceptsFields(beta.manifest().scenes().getFirst().rule(),
                    parseJson("{\"title\":\"有效标题\",\"content\":\"正文\"}"))).isFalse();
            assertThat(rules.acceptsFields(beta.manifest().scenes().getFirst().rule(),
                    parseJson("{\"title\":\"有效标题\",\"content\":\"正文\",\"author\":\"editor\"}"))).isTrue();
            assertThat(rules.acceptsFields(beta.manifest().scenes().getFirst().rule(),
                    parseJson("{\"title\":\"有效标题\",\"content\":\"正文\",\"author\":\"unknown\"}"))).isFalse();
            assertThat(alpha.manifest().scenes().getFirst().rule().mediaRules().getFirst().minCount()).isZero();
            assertThat(beta.manifest().scenes().getFirst().rule().mediaRules().getFirst().minCount()).isEqualTo(1);
            var genuine = scene(alpha);
            var alias = new PlatformSceneRefDTO(genuine.id(), "test_echo_alias", genuine.sceneKey(), genuine.name(),
                    genuine.contentType(), genuine.presentationSubtype(), genuine.deliveryMode(),
                    genuine.deliveryAction(), genuine.successMeaning(), null, null, false, false, 1L);
            // Registry只匹配协议族；目标平台/场景的真实性由实际绑定Owner核对。
            var bindingOwner = new com.pip.studio.module.account.service.PlatformProtocolBindingService(rules, null, codec, null);
            var originalRule = alpha.manifest().scenes().getFirst().rule();
            assertThatThrownBy(() -> bindingOwner.resolve(alias, 1L, rules.compile(originalRule).ruleHash(), originalRule))
                    .isInstanceOf(BusinessException.class);
        }
    }

    @Test
    void testProtocolCannotRegisterWithoutIsolatedTestProfile() {
        var definition = new TestEchoProtocolConfiguration().testEchoAdapterDefinition();
        assertThatThrownBy(() -> new PublishAdapterRegistry(List.of(definition), new MockEnvironment()))
                .isInstanceOf(IllegalStateException.class);
        var production = new MockEnvironment();
        production.setActiveProfiles("test", "prod");
        assertThatThrownBy(() -> new PublishAdapterRegistry(List.of(definition), production))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void actualSpringProfilesDoNotRegisterAnyTestProtocolInProductionOrWithoutTest() {
        for (var profiles : List.of(new String[0], new String[]{"test", "prod"}, new String[]{"test", "prod", "echo_upgrade_v2"})) {
            try (var context = new AnnotationConfigApplicationContext()) {
                context.getEnvironment().setActiveProfiles(profiles);
                context.register(TestEchoProtocolConfiguration.class, TestReviewProtocolConfiguration.class,
                        TestHandoffProtocolConfiguration.class, TestEchoUpgradeV2Configuration.class, PublishAdapterRegistry.class);
                context.refresh();
                assertThat(context.getBeansOfType(com.pip.studio.module.external.account.client.AccountConnectionClient.class)).isEmpty();
                assertThat(context.getBeansOfType(com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutor.class)).isEmpty();
                assertThat(context.getBeansOfType(com.pip.studio.module.publish.service.adapter.PublishPackageProjector.class)).isEmpty();
                assertThat(context.getBean(PublishAdapterRegistry.class).descriptors()).isEmpty();
            }
        }
    }

    private PlatformSceneRefDTO scene(PlatformConfigPackageDTO config) {
        var entry = config.manifest().scenes().getFirst();
        return new PlatformSceneRefDTO(null, config.manifest().platformKey(), entry.sceneKey(), entry.name(),
                entry.contentType().getValue(), entry.presentationSubtype(),
                entry.deliveryMode().getValue(), entry.deliveryAction().getValue(),
                PlatformDeliveryActionEnum.SAVE_DRAFT.getSuccessMeaning(), null, null, false, false, 1L);
    }
}
