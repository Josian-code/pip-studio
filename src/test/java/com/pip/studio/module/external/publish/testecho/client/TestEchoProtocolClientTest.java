package com.pip.studio.module.external.publish.testecho.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.account.model.dto.ConnectionCredentialRequest;
import com.pip.studio.module.external.account.model.dto.PlatformCredentialContextDTO;
import com.pip.studio.module.external.account.model.dto.PlatformProtocolCredentialDTO;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointProperties;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointRegistry;
import com.pip.studio.module.external.publish.testecho.fixture.TestEchoSupplier;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 可执行的隔离HTTP资产，仅编译；不冒充真实Owner、DB/Redis/MinIO全链。 */
class TestEchoProtocolClientTest {
    @Test
    void invalidMediaShapeFailsBeforeAnyHttpRequestOrEffect() throws Exception {
        var mapper = new ObjectMapper();
        try (var supplier = new TestEchoSupplier(mapper)) {
            var registry = registry(endpoint(supplier), supplier);
            try (var client = new TestEchoProtocolClient(mapper, registry)) {
                var target = registry.requireTarget("test_echo_endpoint", TestEchoProtocolClient.PROTOCOL_KEY, 1,
                        registry.describe("test_echo_endpoint").endpointProfileHash());
                var credential = new PlatformProtocolCredentialDTO(new PlatformCredentialContextDTO(100L, 200L, 1, 1),
                        "test_runtime", "external", 0L, "a".repeat(64), target.descriptor().endpointProfileHash(), "test-secret:external");
                byte[] bytes = {1, 2, 3};
                String checksum = cn.hutool.crypto.digest.DigestUtil.sha256Hex(bytes);
                for (String type : java.util.Arrays.asList(null, "", "video/mp4")) {
                    assertThatThrownBy(() -> client.upload(target, credential, 1L, checksum, type, bytes, "invalid-upload"))
                            .isInstanceOf(BusinessException.class);
                }
                var fields = mapper.createObjectNode().put("title", "隔离协议草稿");
                for (var media : java.util.Arrays.asList(null, new TestEchoProtocolClient.MediaRef(null, "echo-media:1"),
                        new TestEchoProtocolClient.MediaRef("video", "echo-media:1"),
                        new TestEchoProtocolClient.MediaRef("cover", null))) {
                    assertThatThrownBy(() -> client.submit(target, credential, fields,
                            java.util.Collections.singletonList(media), "invalid-draft"))
                            .isInstanceOf(BusinessException.class);
                }
                assertThat(supplier.records()).isEmpty();
                assertThat(supplier.committedEffects()).isZero();
            }
        }
    }

    @Test
    void compiledProtocolCallsSupplierForUnlistedPlatformAndPreservesIdempotency() throws Exception {
        var mapper = new ObjectMapper();
        try (var supplier = new TestEchoSupplier(mapper)) {
            var endpoint = endpoint(supplier);
            var registry = registry(endpoint, supplier);
            try (var client = new TestEchoProtocolClient(mapper, registry)) {
                var target = registry.requireTarget("test_echo_endpoint", TestEchoProtocolClient.PROTOCOL_KEY, 1,
                        registry.describe("test_echo_endpoint").endpointProfileHash());
                String platform = "test_echo_" + UUID.randomUUID().toString().replace("-", "");
                var context = new PlatformCredentialContextDTO(100L, 200L, 2, 3);
                var bindingHash = "a".repeat(64);
                var credential = new PlatformProtocolCredentialDTO(context, platform, "external", 0L, bindingHash,
                        target.descriptor().endpointProfileHash(), "test-secret:external");
                var evidence = client.verify(new ConnectionCredentialRequest(context, platform, "external", credential.secret(),
                        target, bindingHash, credential.endpointProfileHash(), 0L));
                assertThat(evidence.authorizationVerified()).isTrue();
                assertThat(evidence.scopes()).containsExactly("draft.write");
                byte[] bytes = new byte[] {1, 2, 3};
                String checksum = cn.hutool.crypto.digest.DigestUtil.sha256Hex(bytes);
                String media = client.upload(target, credential, 1L, checksum, "image/png", bytes, "upload-key");
                var fields = mapper.createObjectNode().put("title", "隔离协议草稿").put("content", "正文");
                var first = client.submit(target, credential, fields, List.of(new TestEchoProtocolClient.MediaRef("cover", media)), "draft-key");
                var second = client.submit(target, credential, fields, List.of(new TestEchoProtocolClient.MediaRef("cover", media)), "draft-key");
                assertThat(first.saved()).isTrue();
                assertThat(second).isEqualTo(first);
                assertThat(supplier.committedEffects()).isEqualTo(2);
                assertThat(supplier.records()).hasSize(4).allMatch(record -> record.platformKey().equals(platform));
                endpoint.setEnabled(false);
                assertThatThrownBy(() -> client.submit(target, credential, fields, List.of(), "not-sent"))
                        .isInstanceOf(BusinessException.class);
                assertThat(supplier.records()).hasSize(4);
            }
        }
    }

    @Test
    void explicitRejectionAndCommittedButLostResponseAreActualHttpOutcomesWithoutRetry() throws Exception {
        var mapper = new ObjectMapper();
        try (var supplier = new TestEchoSupplier(mapper)) {
            var registry = registry(endpoint(supplier), supplier);
            try (var client = new TestEchoProtocolClient(mapper, registry)) {
                var target = registry.requireTarget("test_echo_endpoint", TestEchoProtocolClient.PROTOCOL_KEY, 1,
                        registry.describe("test_echo_endpoint").endpointProfileHash());
                var credential = new PlatformProtocolCredentialDTO(new PlatformCredentialContextDTO(100L, 200L, 1, 1),
                        "test_runtime", "external", 0L, "a".repeat(64), target.descriptor().endpointProfileHash(), "test-secret:external");
                var fields = mapper.createObjectNode().put("title", "[test:fail]").put("content", "正文");
                assertThat(client.submit(target, credential, fields, List.of(), "rejected-key").saved()).isFalse();
                fields.put("title", "[test:unknown]");
                assertThatThrownBy(() -> client.submit(target, credential, fields, List.of(), "lost-key"))
                        .isInstanceOf(BusinessException.class);
                assertThat(supplier.records()).hasSize(2);
                assertThat(supplier.committedEffects()).isEqualTo(1);
            }
        }
    }

    private PlatformProtocolEndpointProperties.Endpoint endpoint(TestEchoSupplier supplier) {
        var endpoint = new PlatformProtocolEndpointProperties.Endpoint();
        endpoint.setProfileKey("test_echo_endpoint");
        endpoint.setProtocolKey(TestEchoProtocolClient.PROTOCOL_KEY);
        endpoint.setContractVersion(TestEchoProtocolClient.CONTRACT_VERSION);
        endpoint.setBaseUri(supplier.baseUri().toString());
        endpoint.setAllowedPathPrefixes(List.of(TestEchoProtocolClient.PATH_PREFIX));
        endpoint.setEnabled(true);
        return endpoint;
    }

    private PlatformProtocolEndpointRegistry registry(PlatformProtocolEndpointProperties.Endpoint endpoint, TestEchoSupplier supplier) {
        var properties = new PlatformProtocolEndpointProperties();
        properties.setEndpoints(Map.of("test_echo_endpoint", endpoint));
        var environment = new MockEnvironment();
        environment.setActiveProfiles("test");
        return new PlatformProtocolEndpointRegistry(properties, environment, List.of((profile, uri) ->
                "test_echo_endpoint".equals(profile) && supplier.baseUri().equals(uri)));
    }
}
