package com.pip.studio.module.external.publish;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointProperties;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointRegistry;
import com.pip.studio.module.external.publish.config.PlatformProtocolTestEndpointPolicy;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlatformProtocolEndpointRegistryTest {
    @Test
    void disabledControlIsNotPartOfIdentityButStopsTheOriginalTarget() {
        var endpoint = endpoint("https://api.fixture.example");
        var registry = registry(endpoint, new MockEnvironment(), List.of());
        var before = registry.describe("fixture_endpoint");
        assertThat(before.endpointProfileHash()).matches("[a-f0-9]{64}");
        assertThat(registry.requireTarget("fixture_endpoint", "fixture_protocol", 1, before.endpointProfileHash()).toString())
                .doesNotContain("fixture.example");
        endpoint.setEnabled(false);
        assertThat(registry.describe("fixture_endpoint").endpointProfileHash()).isEqualTo(before.endpointProfileHash());
        assertThatThrownBy(() -> registry.requireTarget("fixture_endpoint", "fixture_protocol", 1, before.endpointProfileHash()))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.PLATFORM_PROTOCOL_ENDPOINT_UNAVAILABLE.getCode());
    }

    @Test
    void originalHashCannotBeUsedAfterAddressOrPathsChange() {
        var endpoint = endpoint("https://api.fixture.example");
        var registry = registry(endpoint, new MockEnvironment(), List.of());
        String original = registry.describe("fixture_endpoint").endpointProfileHash();
        endpoint.setBaseUri("https://new.fixture.example");
        assertThatThrownBy(() -> registry.requireTarget("fixture_endpoint", "fixture_protocol", 1, original))
                .isInstanceOf(BusinessException.class).extracting("codeInt")
                .isEqualTo(Code.PLATFORM_PROTOCOL_BINDING_CHANGED.getCode());
        endpoint.setBaseUri("https://api.fixture.example");
        endpoint.setAllowedPathPrefixes(List.of("/changed/"));
        assertThat(registry.describe("fixture_endpoint").endpointProfileHash()).isNotEqualTo(original);
    }

    @Test
    void localSupplierRequiresExplicitPolicyAndIsolatedTestProfile() {
        var endpoint = endpoint("http://127.0.0.1:18080");
        PlatformProtocolTestEndpointPolicy policy = (key, uri) -> key.equals("fixture_endpoint")
                && uri.toString().equals("http://127.0.0.1:18080");
        assertThatThrownBy(() -> registry(endpoint, new MockEnvironment(), List.of(policy)).describe("fixture_endpoint"))
                .isInstanceOf(BusinessException.class);
        var test = new MockEnvironment();
        test.setActiveProfiles("test");
        assertThat(registry(endpoint, test, List.of(policy)).describe("fixture_endpoint").enabled()).isTrue();
        test.setActiveProfiles("test", "prod");
        assertThatThrownBy(() -> registry(endpoint, test, List.of(policy)).describe("fixture_endpoint"))
                .isInstanceOf(BusinessException.class);
        test.setActiveProfiles("test");
        assertThatThrownBy(() -> registry(endpoint, test, List.of()).describe("fixture_endpoint"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void refusesUnboundedOrAmbiguousDeploymentTargets() {
        for (String uri : List.of("https://secret@api.fixture.example", "https://api.fixture.example?token=x",
                "https://api.fixture.example#fragment", "https://*.fixture.example", "https://127.0.0.1",
                "https://api.fixture.example/a/../", "file:///tmp/x")) {
            var registry = registry(endpoint(uri), new MockEnvironment(), List.of());
            assertThatThrownBy(() -> registry.describe("fixture_endpoint")).isInstanceOf(BusinessException.class);
        }
        var endpoint = endpoint("https://api.fixture.example");
        var registry = registry(endpoint, new MockEnvironment(), List.of());
        for (String prefix : List.of("/api", "/api/../", "/api/%2e/", "//other.example/", "/api/?key=1/")) {
            endpoint.setAllowedPathPrefixes(List.of(prefix));
            assertThatThrownBy(() -> registry.describe("fixture_endpoint")).isInstanceOf(BusinessException.class);
        }
    }

    private PlatformProtocolEndpointProperties.Endpoint endpoint(String uri) {
        var value = new PlatformProtocolEndpointProperties.Endpoint();
        value.setProfileKey("fixture_endpoint");
        value.setProtocolKey("fixture_protocol");
        value.setContractVersion(1);
        value.setBaseUri(uri);
        value.setAllowedPathPrefixes(List.of("/api/"));
        value.setEnabled(true);
        return value;
    }

    private PlatformProtocolEndpointRegistry registry(PlatformProtocolEndpointProperties.Endpoint endpoint,
            MockEnvironment environment, List<PlatformProtocolTestEndpointPolicy> policies) {
        var properties = new PlatformProtocolEndpointProperties();
        properties.setEndpoints(Map.of("fixture_endpoint", endpoint));
        return new PlatformProtocolEndpointRegistry(properties, environment, policies);
    }
}
