package com.pip.studio.module.external.publish.testreview.client;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.publish.client.PublishProviderQueryClient;
import com.pip.studio.module.external.publish.model.dto.PublishProviderQueryTargetDTO;
import com.pip.studio.module.external.publish.model.dto.PublishProviderStatusEventDTO;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointRegistry;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;

/** 测试类路径的独立 HTTP 查询协议；只接受远端签名响应，不读取本地回执模拟结果。 */
@Component
@Profile("test & !prod")
public class TestReviewQueryClient implements PublishProviderQueryClient, AutoCloseable {
    /** 测试协议自身的 HTTP 连接超时。 */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    /** 测试协议自身的 HTTP 读取超时。 */
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);
    /** 验签前的有界原始响应读取，单位字节。 */
    private static final int MAX_RESPONSE_BYTES = 4096;
    /** 查询请求的 HMAC 算法。 */
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    /** 固定测试协议键，生产制品不会包含此实现。 */
    private static final String ADAPTER = "test_review_adapter";
    private static final String SIGNATURE_HEADER = "X-Test-Review-Signature";

    private final Environment environment;
    private final TestReviewCallbackVerifier verifier;
    private final PlatformProtocolEndpointRegistry endpoints;
    private final CloseableHttpClient transport;
    private final org.springframework.web.client.RestTemplate http;

    public TestReviewQueryClient(Environment environment, TestReviewCallbackVerifier verifier,
            PlatformProtocolEndpointRegistry endpoints) {
        this.environment = environment;
        this.verifier = verifier;
        this.endpoints = endpoints;
        transport = HttpClients.custom().disableAutomaticRetries().disableRedirectHandling().build();
        var factory = new HttpComponentsClientHttpRequestFactory(transport);
        factory.setConnectTimeout(CONNECT_TIMEOUT);
        factory.setConnectionRequestTimeout(CONNECT_TIMEOUT);
        factory.setReadTimeout(READ_TIMEOUT);
        this.http = new org.springframework.web.client.RestTemplate(factory);
    }

    @Override
    public String adapterKey() {
        return ADAPTER;
    }

    @Override
    public int adapterVersion() {
        return 1;
    }

    @Override
    public Optional<PublishProviderStatusEventDTO> query(PublishProviderQueryTargetDTO request) {
        String secret = environment.getProperty("pip.test-review.callback-secret");
        if (request == null || secret == null || secret.isBlank() || request.protocolTarget() == null
                || request.protocolTarget().descriptor() == null || request.credential() == null
                || request.credential().context() == null || !request.credential().context().isComplete()
                || !Objects.equals(request.credential().context().workspaceId(), request.workspaceId())
                || !Objects.equals(request.credential().context().accountId(), request.platformAccountId())
                || !Objects.equals(request.credential().platformKey(), request.platformKey())
                || !Objects.equals(request.credential().credentialVersion(), request.credentialVersion())
                || !Objects.equals(request.credential().bindingHash(), request.bindingHash())
                || !Objects.equals(request.credential().endpointProfileHash(), request.endpointProfileHash())
                || request.externalRefId() == null || !request.externalRefId().matches("test-submission:[a-f0-9-]{36}")
                || request.credential().secret() == null || request.credential().secret().isBlank()
                || request.credential().secret().contains("\r") || request.credential().secret().contains("\n")) {
            throw new BusinessException(Code.PUBLISH_PROVIDER_STATUS_INVALID);
        }
        try {
            var original = request.protocolTarget();
            var target = endpoints.requireTarget(original.descriptor().profileKey(), TestReviewProtocolClient.PROTOCOL_KEY,
                    TestReviewProtocolClient.CONTRACT_VERSION, request.endpointProfileHash());
            String path = TestReviewProtocolClient.PATH_PREFIX + "status";
            if (!target.equals(original) || target.allowedPathPrefixes().stream().noneMatch(path::startsWith)) {
                throw new BusinessException(Code.PUBLISH_PROVIDER_STATUS_INVALID);
            }
            URI base = target.baseUri().resolve(path);
            URI uri = UriComponentsBuilder.fromUri(base).queryParam("submissionRef", request.externalRefId())
                    .build().encode().toUri();
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            String signature = HexFormat.of().formatHex(mac.doFinal(
                    request.externalRefId().getBytes(StandardCharsets.UTF_8)));
            HttpHeaders headers = new HttpHeaders();
            headers.set(SIGNATURE_HEADER, signature);
            headers.set(TestReviewProtocolClient.SECRET_HEADER, request.credential().secret());
            var response = http.execute(uri, HttpMethod.GET, outgoing -> outgoing.getHeaders().putAll(headers), incoming -> {
                if (incoming.getStatusCode().value() == 204) return Optional.<PublishProviderStatusEventDTO>empty();
                if (!incoming.getStatusCode().is2xxSuccessful()) throw new BusinessException(Code.PUBLISH_PROVIDER_STATUS_INVALID);
                byte[] body = incoming.getBody().readNBytes(MAX_RESPONSE_BYTES + 1);
                if (body.length == 0 || body.length > MAX_RESPONSE_BYTES) throw new BusinessException(Code.PUBLISH_PROVIDER_STATUS_INVALID);
                return Optional.of(verifier.verify(new String(body, StandardCharsets.UTF_8), incoming.getHeaders().getFirst(SIGNATURE_HEADER)));
            });
            if (response == null) throw new BusinessException(Code.PUBLISH_PROVIDER_STATUS_INVALID);
            if (response.isEmpty()) return Optional.empty();
            var event = response.get();
            if (!Objects.equals(event.workspaceId(), request.workspaceId())
                    || !Objects.equals(event.attemptId(), request.attemptId())
                    || !Objects.equals(event.platformAccountId(), request.platformAccountId())
                    || !Objects.equals(event.platformKey(), request.platformKey())
                    || !Objects.equals(event.adapterKey(), request.adapterKey())
                    || !Objects.equals(event.externalRefId(), request.externalRefId())) {
                throw new BusinessException(Code.PUBLISH_PROVIDER_STATUS_INVALID);
            }
            return Optional.of(new PublishProviderStatusEventDTO(event.workspaceId(), event.attemptId(),
                    event.platformAccountId(), event.platformKey(), event.adapterKey(), event.externalRefId(),
                    event.providerEventId(), event.providerSequence(), event.status(),
                    event.occurredAtUtc(), "query"));
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(Code.PUBLISH_PROVIDER_STATUS_INVALID);
        }
    }

    /** 测试上下文结束关闭连接池，无额外HTTP请求。 */
    @Override public void close() throws java.io.IOException { transport.close(); }
}
