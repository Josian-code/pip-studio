package com.pip.studio.module.publish.service.fixture;

import com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformConfigManifestDTO;
import com.pip.studio.module.account.model.dto.PlatformProtocolBindingSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.service.PlatformConfigPackageCodec;
import com.pip.studio.module.account.service.PlatformEvidenceService;
import com.pip.studio.module.account.service.PlatformRuleValidationService;
import com.pip.studio.module.publish.model.dto.PublishAdapterDescriptorDTO;
import com.pip.studio.module.publish.service.adapter.PublishAdapterDefinition;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 仅证明配置/声明组件契约；真实 Owner 全链资产另外交付，不冒充连接或投递验收。 */
class PlatformConfiguredIdentityContractTest {
    @Test
    void deployedProtocolAcceptsAnUnlistedIdentityOnlyWithTheExactV2Binding() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var codec = codec(factory.getValidator());
            var original = codec.read(TestEchoConfigPackages.alpha(codec)).manifest().scenes().getFirst();
            var rule = configured(original.rule(), "test_echo", 1);
            String runtimeKey = "test_echo_" + UUID.randomUUID().toString().replace("-", "");
            var scene = new PlatformSceneRefDTO(null, runtimeKey, runtimeKey + ".article_draft", "Runtime",
                    original.contentType().getValue(), original.presentationSubtype(), original.deliveryMode().getValue(),
                    original.deliveryAction().getValue(), original.deliveryAction().getSuccessMeaning(), null, null, false, false, 1L);
            var environment = new MockEnvironment();
            environment.setActiveProfiles("test");
            var registry = new PublishAdapterRegistry(List.of(configuredDefinition()), environment);
            assertThat(registry.descriptor(rule.adapterKey()).combinations().getFirst().platformKeys()).isEmpty();
            assertThat(registry.compatibility(scene, rule).blockedReasons()).isEmpty();
            assertThat(registry.supportsIdentity(scene, rule)).isTrue();
            assertThat(registry.compatibility(scene, original.rule()).blockedReasons()).isNotEmpty();
            assertThat(registry.compatibility(scene, configured(original.rule(), "different_protocol", 1)).blockedReasons()).isNotEmpty();
            assertThat(registry.compatibility(scene, configured(original.rule(), "test_echo", 2)).blockedReasons()).isNotEmpty();
            var fixed = new PublishAdapterRegistry(List.of(fixedDefinition()), environment);
            assertThat(fixed.compatibility(scene, rule).blockedReasons()).isNotEmpty();
        }
    }

    @Test
    void v2PackageCanCarryBindingButV1PackageCannotAndOldNullsAreStillOmitted() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var codec = codec(factory.getValidator());
            var currentBase = codec.read(TestEchoConfigPackages.alpha(codec));
            var baseScene = currentBase.manifest().scenes().getFirst();
            var spec = baseScene.rule();
            var fixedSpec = new PlatformRuleSpecDTO(1, spec.adapterKey(), spec.minAdapterVersion(), spec.maxAdapterVersion(),
                    spec.connectionStrategyKey(), spec.requiredScopes(), spec.fieldsSchema(), spec.fields(), spec.mediaRules(),
                    spec.stylePolicyKey(), spec.stylePolicyVersion());
            var fixedScene = new PlatformConfigManifestDTO.SceneDTO(baseScene.sceneKey(), baseScene.name(), baseScene.contentType(),
                    baseScene.presentationSubtype(), baseScene.deliveryMode(), baseScene.deliveryAction(), fixedSpec, baseScene.references());
            var old = codec.create(new PlatformConfigManifestDTO(1, currentBase.manifest().platformKey(),
                    currentBase.manifest().name(), List.of(fixedScene)));
            assertThat(codec.encode(old)).doesNotContain("protocolBinding");
            assertThat(codec.read(codec.encode(old)).packageHash()).isEqualTo(old.packageHash());
            var manifest = old.manifest();
            var scene = manifest.scenes().getFirst();
            var configuredScene = new PlatformConfigManifestDTO.SceneDTO(scene.sceneKey(), scene.name(), scene.contentType(),
                    scene.presentationSubtype(), scene.deliveryMode(), scene.deliveryAction(), configured(scene.rule(), "test_echo", 1),
                    scene.references());
            var current = codec.create(new PlatformConfigManifestDTO(2, manifest.platformKey(), manifest.name(), List.of(configuredScene)));
            assertThat(codec.read(codec.encode(current)).packageHash()).isEqualTo(current.packageHash());
            assertThatThrownBy(() -> codec.create(new PlatformConfigManifestDTO(1, manifest.platformKey(), manifest.name(), List.of(configuredScene))))
                    .isInstanceOf(BusinessException.class);
            assertThatThrownBy(() -> codec.read(codec.encode(old).replace("\"adapterKey\":", "\"protocolBinding\":null,\"adapterKey\":")))
                    .isInstanceOf(BusinessException.class);
        }
    }

    @Test
    void testProtocolDeclarationDoesNotBecomeProductionCapability() {
        assertThatThrownBy(() -> new PublishAdapterRegistry(List.of(configuredDefinition()), new MockEnvironment()))
                .isInstanceOf(IllegalStateException.class);
        var environment = new MockEnvironment();
        environment.setActiveProfiles("test", "prod");
        assertThatThrownBy(() -> new PublishAdapterRegistry(List.of(configuredDefinition()), environment))
                .isInstanceOf(IllegalStateException.class);
    }

    private PublishAdapterDefinition configuredDefinition() {
        var fixed = new TestEchoProtocolConfiguration().testEchoAdapterDefinition().descriptor();
        var combination = fixed.combinations().getFirst();
        var configured = new PublishAdapterDescriptorDTO.CombinationDTO(Set.of(), combination.contentType(),
                combination.presentationSubtype(), combination.deliveryMode(), combination.deliveryAction(),
                combination.connectionStrategyKeys(), combination.fields(), combination.mediaRoles(), combination.stylePolicies(),
                combination.versionedPreparationSupported(), combination.frozenSubmissionSupported(),
                PlatformProtocolIdentityModeEnum.CONFIGURED, "test_echo", 1, 1);
        return () -> new PublishAdapterDescriptorDTO(fixed.adapterKey(), fixed.version(), List.of(configured),
                fixed.resultQuerySupported(), fixed.providerIdempotencySupported(), fixed.revokeSupported());
    }

    private PublishAdapterDefinition fixedDefinition() {
        var descriptor = new TestEchoProtocolConfiguration().testEchoAdapterDefinition().descriptor();
        var value = descriptor.combinations().getFirst();
        var fixed = new PublishAdapterDescriptorDTO.CombinationDTO(Set.of("test_echo_alpha"), value.contentType(),
                value.presentationSubtype(), value.deliveryMode(), value.deliveryAction(), value.connectionStrategyKeys(),
                value.fields(), value.mediaRoles(), value.stylePolicies(), value.versionedPreparationSupported(),
                value.frozenSubmissionSupported());
        return () -> new PublishAdapterDescriptorDTO(descriptor.adapterKey(), descriptor.version(), List.of(fixed), false, false, false);
    }

    private PlatformRuleSpecDTO configured(PlatformRuleSpecDTO old, String protocolKey, int protocolVersion) {
        return new PlatformRuleSpecDTO(2, old.adapterKey(), old.minAdapterVersion(), old.maxAdapterVersion(),
                old.connectionStrategyKey(), old.requiredScopes(), old.fieldsSchema(), old.fields(), old.mediaRules(),
                old.stylePolicyKey(), old.stylePolicyVersion(), new PlatformProtocolBindingSpecDTO(1, protocolKey, protocolVersion, "test_echo_local"));
    }

    private PlatformConfigPackageCodec codec(jakarta.validation.Validator validator) {
        return new PlatformConfigPackageCodec(validator, new PlatformRuleValidationService(),
                new PlatformEvidenceService(null, null, null, null, null, null, validator));
    }
}
