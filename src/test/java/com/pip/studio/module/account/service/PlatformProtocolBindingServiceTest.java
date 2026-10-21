package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformConfigDependencyDTO;
import com.pip.studio.module.account.model.dto.PlatformProtocolBindingSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointProperties;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointRegistry;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 无秘密摘要与控制的组件断言；不替代账号授权、候选期限和发布 Owner 全链资产。 */
class PlatformProtocolBindingServiceTest {
    @Test
    void ruleEvidenceChangesWithoutChangingTheConnectionTargetIdentity() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var rules = new PlatformRuleValidationService();
            var codec = new PlatformConfigPackageCodec(factory.getValidator(), rules,
                    new PlatformEvidenceService(null, null, null, null, null, null, factory.getValidator()));
            var endpoint = new PlatformProtocolEndpointProperties.Endpoint();
            endpoint.setProfileKey("fixture_endpoint");
            endpoint.setProtocolKey("fixture_protocol");
            endpoint.setContractVersion(1);
            endpoint.setBaseUri("https://api.fixture.example");
            endpoint.setAllowedPathPrefixes(List.of("/api/"));
            endpoint.setEnabled(true);
            var properties = new PlatformProtocolEndpointProperties();
            properties.setEndpoints(Map.of("fixture_endpoint", endpoint));
            var endpoints = new PlatformProtocolEndpointRegistry(properties, new MockEnvironment(), List.of());
            var dependencies = mock(PlatformConfigDependencyQueryService.class);
            when(dependencies.inspect(any(), any(), any())).thenReturn(new PlatformConfigDependencyDTO(true, 1, List.of()));
            var service = new PlatformProtocolBindingService(rules, dependencies, codec, endpoints);
            var scene = new PlatformSceneRefDTO(1L, "fixture_platform", "fixture_platform.article", "Fixture",
                    "article", "richArticle", "serverApi", "saveDraft", "draftSaved", null, null, false, false, 1L);
            var old = PlatformRuleTestFixtures.rule();
            var binding = new PlatformProtocolBindingSpecDTO(1, "fixture_protocol", 1, "fixture_endpoint");
            var initial = new PlatformRuleSpecDTO(2, old.adapterKey(), old.minAdapterVersion(), old.maxAdapterVersion(),
                    old.connectionStrategyKey(), old.requiredScopes(), old.fieldsSchema(), old.fields(), old.mediaRules(),
                    old.stylePolicyKey(), old.stylePolicyVersion(), binding);
            var first = service.resolve(scene, 1L, rules.compile(initial).ruleHash(), initial);
            var newFields = initial.fields().stream().map(field -> new PlatformRuleSpecDTO.FieldDTO(field.key(),
                    field.label() + "更新", field.source(), field.userConfirmationRequired())).toList();
            var changedRule = new PlatformRuleSpecDTO(2, old.adapterKey(), old.minAdapterVersion(), old.maxAdapterVersion(),
                    old.connectionStrategyKey(), old.requiredScopes(), old.fieldsSchema(), newFields, old.mediaRules(),
                    old.stylePolicyKey(), old.stylePolicyVersion(), binding);
            var second = service.resolve(scene, 2L, rules.compile(changedRule).ruleHash(), changedRule);
            assertThat(second.bindingHash()).isEqualTo(first.bindingHash());
            assertThat(second.sourceRuleHash()).isNotEqualTo(first.sourceRuleHash());
            service.requireUnchanged(first);
            endpoint.setBaseUri("https://new.fixture.example");
            assertThatThrownBy(() -> service.requireUnchanged(first)).isInstanceOf(BusinessException.class)
                    .extracting("codeInt").isEqualTo(Code.PLATFORM_PROTOCOL_BINDING_CHANGED.getCode());
        }
    }
}
