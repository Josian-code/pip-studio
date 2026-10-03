package com.pip.studio.module.external.publish.testecho.client;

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

import java.io.IOException;
import java.net.URI;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Objects;

/** 测试类路径的真实 HTTP 协议；没有业务权限、数据库或合成回执，不预列平台身份。 */
public final class TestEchoProtocolClient implements AutoCloseable {
    /** 已编译协议族、契约版本及固定路径，配置不能注入请求模板。 */
    public static final String PROTOCOL_KEY = "test_echo_protocol";
    public static final int CONTRACT_VERSION = 1;
    public static final String PATH_PREFIX = "/echo/v1/";
    public static final String SECRET_HEADER = "X-Test-Echo-Secret";
    public static final String IDEMPOTENCY_HEADER = "X-Test-Echo-Idempotency";
    /** 连接与单次请求超时；不在协议层重试有副作用调用。 */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);
    /** 本协议响应和测试媒体的有限读取预算，单位字节。 */
    private static final int MAX_RESPONSE_BYTES = 65_536;
    private static final int MAX_IMAGE_BYTES = 3_145_728;
    private final ObjectMapper mapper;
    private final PlatformProtocolEndpointRegistry endpoints;
    private final CloseableHttpClient transport;
    private final RestTemplate http;

    public TestEchoProtocolClient(ObjectMapper mapper, PlatformProtocolEndpointRegistry endpoints) {
        this.mapper = mapper;
        this.endpoints = endpoints;
        transport = HttpClients.custom().disableRedirectHandling().disableAutomaticRetries().build();
        var factory = new HttpComponentsClientHttpRequestFactory(transport);
        factory.setConnectTimeout(CONNECT_TIMEOUT);
        factory.setConnectionRequestTimeout(CONNECT_TIMEOUT);
        factory.setReadTimeout(REQUEST_TIMEOUT);
        http = new RestTemplate(factory);
    }

    /** 访问原受控端点核实真实连接证据；不保存账号状态。 */
    public AccountConnectionVerificationDTO verify(ConnectionCredentialRequest request) throws InterruptedException {
        if (request == null || request.credentialVersion() == null || request.credentialVersion() < 0
                || request.bindingHash() == null || !request.bindingHash().matches("[a-f0-9]{64}")) throw invalid();
        var body = identity(request.context(), request.platformKey(), request.externalIdentity());
        body.put("credentialVersion", request.credentialVersion());
        var result = post(request.protocolTarget(), request.secret(), null, PATH_PREFIX + "connection", body,
                request.endpointProfileHash());
        requireIdentity(result, body);
        if (!result.path("authorizationVerified").isBoolean() || !result.path("scopes").isArray()) throw invalid();
        var scopes = new java.util.ArrayList<String>();
        for (var scope : result.path("scopes")) {
            if (!scope.isTextual() || scope.textValue().isBlank()) throw invalid();
            scopes.add(scope.textValue());
        }
        try {
            return new AccountConnectionVerificationDTO(result.path("verifiedIdentity").textValue(),
                    Instant.parse(result.path("verifiedAt").asText()),
                    Instant.parse(result.path("credentialValidUntil").asText()),
                    result.path("authorizationVerified").booleanValue(), scopes,
                    Instant.parse(result.path("authorizationExpiresAt").asText()));
        } catch (IllegalArgumentException | java.time.DateTimeException exception) {
            throw invalid();
        }
    }

    /** 上传原不可变图片字节；返回供应商真实媒体引用，不处理作品或费用。 */
    public String upload(PlatformProtocolTargetDTO target, PlatformProtocolCredentialDTO credential,
            Long assetId, String checksum, String contentType, byte[] bytes, String idempotencyKey)
            throws InterruptedException {
        requireCredential(target, credential);
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_IMAGE_BYTES || assetId == null || assetId <= 0
                || contentType == null || !List.of("image/jpeg", "image/png").contains(contentType)
                || !Objects.equals(checksum, cn.hutool.crypto.digest.DigestUtil.sha256Hex(bytes))) throw invalid();
        var body = identity(credential.context(), credential.platformKey(), credential.externalIdentity());
        body.put("assetId", assetId).put("checksum", checksum).put("contentType", contentType)
                .put("bytesBase64", Base64.getEncoder().encodeToString(bytes));
        var result = post(target, credential.secret(), idempotencyKey, PATH_PREFIX + "media", body,
                credential.endpointProfileHash());
        requireIdentity(result, body);
        if (!Objects.equals(checksum, result.path("checksum").asText())) throw invalid();
        return reference(result, "mediaRef");
    }

    /** 提交实际冻结字段和已上传媒体；受理/未知由供应商响应及原发布 Owner 决定。 */
    public DraftResult submit(PlatformProtocolTargetDTO target, PlatformProtocolCredentialDTO credential,
            JsonNode fields, List<MediaRef> media, String idempotencyKey) throws InterruptedException {
        requireCredential(target, credential);
        if (fields == null || !fields.isObject() || media == null || media.size() > 9) throw invalid();
        for (var item : media) {
            if (item == null || item.role() == null || !List.of("cover", "inlineImages").contains(item.role())
                    || item.mediaRef() == null || !item.mediaRef().matches("[a-zA-Z0-9:._-]{1,256}")) throw invalid();
        }
        var body = identity(credential.context(), credential.platformKey(), credential.externalIdentity());
        body.set("fields", fields.deepCopy());
        var images = body.putArray("media");
        for (var item : media) images.addObject().put("role", item.role()).put("mediaRef", item.mediaRef());
        var result = post(target, credential.secret(), idempotencyKey, PATH_PREFIX + "drafts", body,
                credential.endpointProfileHash());
        requireIdentity(result, body);
        if ("rejected".equals(result.path("status").asText())) return new DraftResult(false, null);
        if (!"savedDraft".equals(result.path("status").asText())) throw invalid();
        return new DraftResult(true, reference(result, "draftRef"));
    }

    private JsonNode post(PlatformProtocolTargetDTO original, String secret, String key, String path,
            ObjectNode body, String expectedHash) throws InterruptedException {
        if (original == null || secret == null || secret.isBlank() || secret.contains("\r") || secret.contains("\n")
                || original.descriptor() == null || expectedHash == null
                || !expectedHash.matches("[a-f0-9]{64}")
                || !PATH_PREFIX.concat("connection").equals(path) && (key == null || key.isBlank()
                    || key.length() > 512 || key.contains("\r") || key.contains("\n"))) throw invalid();
        var descriptor = original.descriptor();
        var current = endpoints.requireTarget(descriptor.profileKey(), PROTOCOL_KEY, CONTRACT_VERSION, expectedHash);
        if (!Objects.equals(current, original)) throw invalid();
        URI uri = current.baseUri().resolve(path);
        if (!uri.getRawPath().equals(path) || current.allowedPathPrefixes().stream().noneMatch(path::startsWith)) throw invalid();
        try {
            byte[] payload = mapper.writeValueAsBytes(body);
            return http.execute(uri, HttpMethod.POST, request -> {
                request.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                request.getHeaders().set(SECRET_HEADER, secret);
                if (key != null) request.getHeaders().set(IDEMPOTENCY_HEADER, key);
                request.getBody().write(payload);
            }, response -> {
                if (response.getStatusCode().value() != 200) throw invalid();
                byte[] bytes = response.getBody().readNBytes(MAX_RESPONSE_BYTES + 1);
                if (bytes.length > MAX_RESPONSE_BYTES) throw invalid();
                var result = mapper.readTree(bytes);
                if (result == null || !result.isObject()) throw invalid();
                return result;
            });
        } catch (HttpClientErrorException exception) {
            // 不保存原始错误响应或请求，只有明确401按凭据拒绝处理。
            if (exception.getStatusCode().value() == 401) throw new BusinessException(Code.ACCOUNT_CREDENTIAL_REJECTED);
            throw invalid();
        } catch (IOException | RestClientException | IllegalArgumentException exception) {
            throw invalid();
        }
    }

    private ObjectNode identity(PlatformCredentialContextDTO context, String platform, String external) {
        if (context == null || !context.isComplete() || platform == null || platform.isBlank()
                || external == null || external.isBlank()) throw invalid();
        return mapper.createObjectNode().put("workspaceId", context.workspaceId()).put("accountId", context.accountId())
                .put("identityVersion", context.identityVersion()).put("authVersion", context.authVersion())
                .put("platformKey", platform).put("externalIdentity", external);
    }

    private void requireCredential(PlatformProtocolTargetDTO target, PlatformProtocolCredentialDTO credential) {
        if (target == null || target.descriptor() == null || credential == null || credential.context() == null
                || !credential.context().isComplete() || credential.credentialVersion() == null || credential.credentialVersion() < 0
                || credential.bindingHash() == null || !credential.bindingHash().matches("[a-f0-9]{64}")
                || !Objects.equals(credential.endpointProfileHash(), target.descriptor().endpointProfileHash())) throw invalid();
    }

    private void requireIdentity(JsonNode result, ObjectNode request) {
        for (String name : List.of("workspaceId", "accountId", "platformKey", "externalIdentity", "identityVersion", "authVersion")) {
            var expected = request.get(name);
            var actual = result.get(name);
            if (expected.isIntegralNumber()) {
                if (actual == null || !actual.isIntegralNumber() || !actual.canConvertToLong()
                        || actual.longValue() != expected.longValue()) throw invalid();
            } else if (!Objects.equals(actual, expected)) throw invalid();
        }
    }

    private String reference(JsonNode result, String field) {
        if (!result.path(field).isTextual() || !result.path(field).textValue().matches("[a-zA-Z0-9:._-]{1,256}")) throw invalid();
        return result.path(field).textValue();
    }

    private BusinessException invalid() { return new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID); }

    /** 测试上下文关闭时释放协议HTTP连接池；不保留单机外部会话。 */
    @Override
    public void close() throws IOException { transport.close(); }

    /** 协议真实媒体回执，非作品素材定位。 */
    public record MediaRef(String role, String mediaRef) {}
    /** 仅savedDraft是草稿成功，不是公开发布。 */
    public record DraftResult(boolean saved, String draftRef) {}
}
