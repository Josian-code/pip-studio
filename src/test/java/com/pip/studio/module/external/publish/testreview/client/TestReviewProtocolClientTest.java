package com.pip.studio.module.external.publish.testreview.client;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.PublishProviderStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.account.model.dto.ConnectionCredentialRequest;
import com.pip.studio.module.external.account.model.dto.PlatformCredentialContextDTO;
import com.pip.studio.module.external.account.model.dto.PlatformProtocolCredentialDTO;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointProperties;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointRegistry;
import com.pip.studio.module.external.publish.model.dto.PublishProviderQueryTargetDTO;
import com.pip.studio.module.external.publish.testreview.fixture.TestReviewSupplier;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 隔离HTTP组件资产；与真实Owner/队列IT分开，仅编译交付，不代表已运行。 */
class TestReviewProtocolClientTest {
    @Test
    void actualConnectionUploadSubmissionPendingAndSignedReviewUseOriginalEndpoint() throws Exception {
        var mapper = new ObjectMapper();
        String signingSecret = "isolated-review-signature-only";
        try (var supplier = new TestReviewSupplier(mapper, signingSecret)) {
            var endpoint = endpoint(supplier);
            var environment = new MockEnvironment().withProperty("pip.test-review.callback-secret", signingSecret);
            environment.setActiveProfiles("test");
            var properties = new PlatformProtocolEndpointProperties();
            properties.setEndpoints(Map.of("test_review_endpoint", endpoint));
            var registry = new PlatformProtocolEndpointRegistry(properties, environment, List.of((profile, uri) ->
                    "test_review_endpoint".equals(profile) && supplier.baseUri().equals(uri)));
            try (var client = new TestReviewProtocolClient(mapper, registry);
                    var query = new TestReviewQueryClient(environment, new TestReviewCallbackVerifier(environment, mapper), registry)) {
                var target = registry.requireTarget("test_review_endpoint", TestReviewProtocolClient.PROTOCOL_KEY, 1,
                        registry.describe("test_review_endpoint").endpointProfileHash());
                var context = new PlatformCredentialContextDTO(100L, 200L, 2, 3);
                var credential = new PlatformProtocolCredentialDTO(context, "test_review", "external", 0L,
                        "a".repeat(64), target.descriptor().endpointProfileHash(), "test-review-secret:external");
                var connected = client.verify(new ConnectionCredentialRequest(context, "test_review", "external", credential.secret(),
                        target, credential.bindingHash(), credential.endpointProfileHash(), credential.credentialVersion()));
                assertThat(connected.authorizationVerified()).isTrue();
                assertThat(connected.scopes()).containsExactly("post.write");
                byte[] image = {1, 2, 3};
                String media = client.upload(target, credential, 1L, DigestUtil.sha256Hex(image), image, "media-key");
                var fields = mapper.createObjectNode().put("title", "异构投稿").put("content", "正文").put("category", "tech");
                String ref = client.submit(target, credential, fields, List.of(media), "submit-key");
                assertThat(client.submit(target, credential, fields, List.of(media), "submit-key")).isEqualTo(ref);
                assertThat(supplier.committedEffects()).isEqualTo(2);
                var queryTarget = new PublishProviderQueryTargetDTO(100L, 300L, 200L, "test_review", "test_review_adapter", 1,
                        ref, target, credential.bindingHash(), credential.endpointProfileHash(), credential.credentialVersion(), credential);
                assertThat(query.query(queryTarget)).isEmpty();
                var signed = supplier.publishEvent(ref, 300L, 1, PublishProviderStatusEnum.UNDER_REVIEW);
                assertThat(query.query(queryTarget)).get().satisfies(event -> {
                    assertThat(event.status()).isEqualTo(PublishProviderStatusEnum.UNDER_REVIEW);
                    assertThat(event.attemptId()).isEqualTo(300L);
                    assertThat(event.source()).isEqualTo("query");
                });
                var verifier = new TestReviewCallbackVerifier(environment, mapper);
                assertThatThrownBy(() -> verifier.verify(signed.body(), "0".repeat(64))).isInstanceOf(BusinessException.class);
                int requests = supplier.records().size();
                var wrongTarget = new PublishProviderQueryTargetDTO(101L, 300L, 200L, "test_review", "test_review_adapter", 1,
                        ref, target, credential.bindingHash(), credential.endpointProfileHash(), credential.credentialVersion(), credential);
                assertThatThrownBy(() -> query.query(wrongTarget)).isInstanceOf(BusinessException.class);
                endpoint.setEnabled(false);
                assertThatThrownBy(() -> query.query(queryTarget)).isInstanceOf(BusinessException.class);
                assertThatThrownBy(() -> client.submit(target, credential, fields, List.of(media), "not-sent")).isInstanceOf(BusinessException.class);
                assertThat(supplier.records()).hasSize(requests);
                assertThat(supplier.committedEffects()).isEqualTo(2);
            }
        }
    }

    @Test
    void invalidChecksumOrMediaReferenceDoesNotProduceAnyHttpRequest() throws Exception {
        var mapper = new ObjectMapper();
        try (var supplier = new TestReviewSupplier(mapper, "isolated-signing-secret")) {
            var environment = new MockEnvironment();
            environment.setActiveProfiles("test");
            var properties = new PlatformProtocolEndpointProperties();
            properties.setEndpoints(Map.of("test_review_endpoint", endpoint(supplier)));
            var registry = new PlatformProtocolEndpointRegistry(properties, environment, List.of((profile, uri) ->
                    "test_review_endpoint".equals(profile) && supplier.baseUri().equals(uri)));
            try (var client = new TestReviewProtocolClient(mapper, registry)) {
                var target = registry.requireTarget("test_review_endpoint", TestReviewProtocolClient.PROTOCOL_KEY, 1,
                        registry.describe("test_review_endpoint").endpointProfileHash());
                var credential = new PlatformProtocolCredentialDTO(new PlatformCredentialContextDTO(1L, 2L, 1, 1),
                        "test_review", "external", 0L, "a".repeat(64), target.descriptor().endpointProfileHash(), "test-review-secret:external");
                assertThatThrownBy(() -> client.upload(target, credential, 1L, "bad", new byte[]{1}, "not-sent")).isInstanceOf(BusinessException.class);
                var fields = mapper.createObjectNode().put("title", "投稿").put("content", "正文").put("category", "tech");
                assertThatThrownBy(() -> client.submit(target, credential, fields, java.util.Collections.singletonList(null), "not-sent"))
                        .isInstanceOf(BusinessException.class);
                assertThat(supplier.records()).isEmpty();
                assertThat(supplier.committedEffects()).isZero();
            }
        }
    }

    private PlatformProtocolEndpointProperties.Endpoint endpoint(TestReviewSupplier supplier) {
        var endpoint = new PlatformProtocolEndpointProperties.Endpoint();
        endpoint.setProfileKey("test_review_endpoint");
        endpoint.setProtocolKey(TestReviewProtocolClient.PROTOCOL_KEY);
        endpoint.setContractVersion(TestReviewProtocolClient.CONTRACT_VERSION);
        endpoint.setBaseUri(supplier.baseUri().toString());
        endpoint.setAllowedPathPrefixes(List.of(TestReviewProtocolClient.PATH_PREFIX));
        endpoint.setEnabled(true);
        return endpoint;
    }
}
