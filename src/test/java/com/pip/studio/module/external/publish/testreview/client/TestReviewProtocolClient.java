package com.pip.studio.module.external.publish.testreview.client;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.account.model.dto.AccountConnectionVerificationDTO;
import com.pip.studio.module.external.account.model.dto.ConnectionCredentialRequest;
import com.pip.studio.module.external.account.model.dto.PlatformCredentialContextDTO;
import com.pip.studio.module.external.account.model.dto.PlatformProtocolCredentialDTO;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointRegistry;
import com.pip.studio.module.external.publish.model.dto.PlatformProtocolTargetDTO;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Objects;

/** 隔离投稿协议：独立路径/封套/上传动词，真实受理不等于审核或公开。 */
public final class TestReviewProtocolClient implements AutoCloseable {
    /** 测试类路径的协议身份与固定路径，不允许配置注入请求模板。 */
    public static final String PROTOCOL_KEY = "test_review_protocol";
    public static final int CONTRACT_VERSION = 1;
    public static final String PATH_PREFIX = "/review/v1/";
    public static final String SECRET_HEADER = "X-Test-Review-Secret";
    public static final String KEY_HEADER = "X-Test-Review-Idempotency";
    /** 请求/响应预算和超时；不重试或跟随重定向，单位字节/秒。 */
    private static final int MAX_IMAGE_BYTES = 2_097_152;
    private static final int MAX_RESPONSE_BYTES = 16_384;
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);
    private final ObjectMapper mapper;
    private final PlatformProtocolEndpointRegistry endpoints;
    private final CloseableHttpClient transport;
    private final RestTemplate http;

    public TestReviewProtocolClient(ObjectMapper mapper, PlatformProtocolEndpointRegistry endpoints) {
        this.mapper = mapper;
        this.endpoints = endpoints;
        transport = HttpClients.custom().disableAutomaticRetries().disableRedirectHandling().build();
        var factory = new HttpComponentsClientHttpRequestFactory(transport);
        factory.setConnectTimeout(CONNECT_TIMEOUT);
        factory.setConnectionRequestTimeout(CONNECT_TIMEOUT);
        factory.setReadTimeout(READ_TIMEOUT);
        http = new RestTemplate(factory);
    }

    /** 核对受控供应商的真实身份/授权响应，不写连接业务事实。 */
    public AccountConnectionVerificationDTO verify(ConnectionCredentialRequest request) {
        if (request == null || request.credentialVersion() == null || request.credentialVersion() < 0
                || request.bindingHash() == null || !request.bindingHash().matches("[a-f0-9]{64}")) throw invalid();
        var body = envelope(request.context(), request.platformKey(), request.externalIdentity());
        var response = exchange(request.protocolTarget(), request.endpointProfileHash(), request.secret(), null,
                "connection", HttpMethod.POST, body);
        requireIdentity(response, body);
        var result = response.path("result");
        if (!result.path("authorizationVerified").isBoolean() || !result.path("authorizationVerified").booleanValue()
                || !result.path("scopes").isArray() || !result.path("verifiedIdentity").isTextual()
                || !Objects.equals(result.path("verifiedIdentity").textValue(), request.externalIdentity())) throw invalid();
        var scopes = new java.util.ArrayList<String>();
        for (var scope : result.path("scopes")) {
            if (!scope.isTextual() || scope.textValue().isBlank()) throw invalid();
            scopes.add(scope.textValue());
        }
        try {
            return new AccountConnectionVerificationDTO(result.path("verifiedIdentity").textValue(),
                    Instant.parse(result.path("verifiedAt").asText()), Instant.parse(result.path("credentialValidUntil").asText()),
                    true, scopes, Instant.parse(result.path("authorizationExpiresAt").asText()));
        } catch (java.time.DateTimeException exception) { throw invalid(); }
    }

    /** 上传已核实PNG字节，返回供应商签发的媒体引用；不写作品。 */
    public String upload(PlatformProtocolTargetDTO target, PlatformProtocolCredentialDTO credential,
            Long assetId, String checksum, byte[] bytes, String key) {
        requireCredential(target, credential);
        if (assetId == null || assetId <= 0 || bytes == null || bytes.length == 0 || bytes.length > MAX_IMAGE_BYTES
                || !Objects.equals(checksum, DigestUtil.sha256Hex(bytes))) throw invalid();
        var body = envelope(credential.context(), credential.platformKey(), credential.externalIdentity());
        body.putObject("input").put("assetId", assetId).put("checksum", checksum)
                .put("mime", "image/png").put("bytesBase64", Base64.getEncoder().encodeToString(bytes));
        var response = exchange(target, credential.endpointProfileHash(), credential.secret(), key, "media", HttpMethod.PUT, body);
        requireIdentity(response, body);
        if (!Objects.equals(response.path("result").path("checksum").asText(), checksum)) throw invalid();
        return reference(response.path("result"), "mediaRef", "review-media:");
    }

    /** 原字段和真实上传引用投稿；只返回已受理引用，不返回公开结果。 */
    public String submit(PlatformProtocolTargetDTO target, PlatformProtocolCredentialDTO credential,
            JsonNode fields, List<String> media, String key) {
        requireCredential(target, credential);
        if (fields == null || !fields.isObject() || !fields.path("title").isTextual()
                || !fields.path("content").isTextual() || !fields.path("category").isTextual()
                || !List.of("tech", "culture").contains(fields.path("category").textValue())
                || media == null || media.isEmpty() || media.size() > 3
                || media.stream().anyMatch(ref -> ref == null || !ref.matches("review-media:[a-f0-9-]{36}"))) throw invalid();
        var body = envelope(credential.context(), credential.platformKey(), credential.externalIdentity());
        var input = body.putObject("input");
        input.set("fields", fields.deepCopy());
        var refs = input.putArray("media");
        media.forEach(refs::add);
        var response = exchange(target, credential.endpointProfileHash(), credential.secret(), key, "submissions", HttpMethod.POST, body);
        requireIdentity(response, body);
        if (!"accepted".equals(response.path("result").path("status").asText())) throw invalid();
        return reference(response.path("result"), "submissionRef", "test-submission:");
    }

    private JsonNode exchange(PlatformProtocolTargetDTO original, String hash, String secret, String key,
            String suffix, HttpMethod method, ObjectNode body) {
        if (original == null || original.descriptor() == null || hash == null || !hash.matches("[a-f0-9]{64}")
                || secret == null || secret.isBlank() || secret.contains("\r") || secret.contains("\n")
                || !"connection".equals(suffix) && (key == null || key.isBlank() || key.length() > 512
                    || key.contains("\r") || key.contains("\n"))) throw invalid();
        var target = endpoints.requireTarget(original.descriptor().profileKey(), PROTOCOL_KEY, CONTRACT_VERSION, hash);
        String path = PATH_PREFIX + suffix;
        if (!target.equals(original) || target.allowedPathPrefixes().stream().noneMatch(path::startsWith)) throw invalid();
        URI uri = target.baseUri().resolve(path);
        try {
            var bytes = mapper.writeValueAsBytes(body);
            return http.execute(uri, method, request -> {
                request.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                request.getHeaders().set(SECRET_HEADER, secret);
                if (key != null) request.getHeaders().set(KEY_HEADER, key);
                request.getBody().write(bytes);
            }, response -> {
                if (response.getStatusCode().value() != 200) throw invalid();
                byte[] result = response.getBody().readNBytes(MAX_RESPONSE_BYTES + 1);
                if (result.length > MAX_RESPONSE_BYTES) throw invalid();
                JsonNode decoded = mapper.readTree(result);
                if (decoded == null || !decoded.isObject() || !decoded.path("result").isObject()) throw invalid();
                return decoded;
            });
        } catch (IOException | RestClientException exception) { throw invalid(); }
    }

    private ObjectNode envelope(PlatformCredentialContextDTO context, String platform, String external) {
        if (context == null || !context.isComplete() || !"test_review".equals(platform)
                || external == null || external.isBlank()) throw invalid();
        var body = mapper.createObjectNode();
        body.putObject("identity").put("workspaceId", context.workspaceId()).put("accountId", context.accountId())
                .put("identityVersion", context.identityVersion()).put("authVersion", context.authVersion())
                .put("platformKey", platform).put("externalIdentity", external);
        return body;
    }

    private void requireCredential(PlatformProtocolTargetDTO target, PlatformProtocolCredentialDTO credential) {
        if (target == null || target.descriptor() == null || credential == null || credential.credentialVersion() == null
                || credential.credentialVersion() < 0 || credential.bindingHash() == null
                || !credential.bindingHash().matches("[a-f0-9]{64}")
                || !Objects.equals(credential.endpointProfileHash(), target.descriptor().endpointProfileHash())) throw invalid();
    }

    private void requireIdentity(JsonNode response, ObjectNode body) {
        if (!Objects.equals(response.get("identity"), body.get("identity"))) throw invalid();
    }

    private String reference(JsonNode body, String field, String prefix) {
        if (!body.path(field).isTextual() || !body.path(field).textValue().matches(prefix + "[a-f0-9-]{36}")) throw invalid();
        return body.path(field).textValue();
    }

    private BusinessException invalid() { return new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID); }

    /** 关闭测试协议连接池，不触发任何平台动作。 */
    @Override public void close() throws IOException { transport.close(); }
}
