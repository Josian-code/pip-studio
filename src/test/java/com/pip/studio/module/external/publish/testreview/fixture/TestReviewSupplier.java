package com.pip.studio.module.external.publish.testreview.fixture;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.enums.PublishProviderStatusEnum;
import com.pip.studio.module.external.publish.testreview.client.TestReviewProtocolClient;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** 真HTTP隔离投稿/审核供应商；保留真实请求与幂等效果，不访问生产服务。 */
public final class TestReviewSupplier implements AutoCloseable {
    /** 包含PNG Base64的最大请求，单位字节。 */
    private static final int MAX_REQUEST_BYTES = 3_000_000;
    /** 测试签名协议固定头和算法。 */
    public static final String SIGNATURE_HEADER = "X-Test-Review-Signature";
    private static final String HMAC = "HmacSHA256";
    private final ObjectMapper mapper;
    private final HttpServer server;
    private final String signingSecret;
    private final List<RequestRecord> records = new CopyOnWriteArrayList<>();
    private final Map<String, Effect> effects = new ConcurrentHashMap<>();
    private final Map<String, Submission> submissions = new ConcurrentHashMap<>();
    private final Map<String, ObjectNode> events = new ConcurrentHashMap<>();

    public TestReviewSupplier(ObjectMapper mapper, String signingSecret) throws IOException {
        this.mapper = mapper;
        this.signingSecret = signingSecret;
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(TestReviewProtocolClient.PATH_PREFIX, this::handle);
        server.start();
    }

    public URI baseUri() { return URI.create("http://127.0.0.1:" + server.getAddress().getPort()); }
    public List<RequestRecord> records() { return List.copyOf(records); }
    public int committedEffects() { return effects.size(); }

    /** 供应商签发一个真实已受理引用的后续审核事件；不改任何Pip业务表。 */
    public SignedEvent publishEvent(String ref, long attemptId, long sequence, PublishProviderStatusEnum status) throws IOException {
        var submission = submissions.get(ref);
        if (submission == null || attemptId <= 0 || sequence <= 0 || status == null) throw new IllegalArgumentException("review event");
        var event = mapper.createObjectNode().put("workspaceId", submission.workspaceId()).put("attemptId", attemptId)
                .put("platformAccountId", submission.accountId()).put("submissionRef", ref)
                .put("providerEventId", "review-event:" + UUID.randomUUID()).put("providerSequence", sequence)
                .put("status", status.getValue()).put("occurredAtUtc", Instant.now().toString());
        events.put(ref, event);
        return sign(mapper.writeValueAsString(event));
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            if (path.equals(TestReviewProtocolClient.PATH_PREFIX + "status") && "GET".equals(exchange.getRequestMethod())) {
                query(exchange);
                return;
            }
            boolean upload = path.equals(TestReviewProtocolClient.PATH_PREFIX + "media");
            if (!(upload ? "PUT" : "POST").equals(exchange.getRequestMethod()) || exchange.getRequestURI().getRawQuery() != null) {
                respond(exchange, 405, mapper.createObjectNode());
                return;
            }
            byte[] bytes = exchange.getRequestBody().readNBytes(MAX_REQUEST_BYTES + 1);
            if (bytes.length > MAX_REQUEST_BYTES) { respond(exchange, 413, mapper.createObjectNode()); return; }
            JsonNode request = mapper.readTree(bytes);
            if (request == null || !request.path("identity").isObject()) { respond(exchange, 400, mapper.createObjectNode()); return; }
            var identity = request.path("identity");
            String secret = exchange.getRequestHeaders().getFirst(TestReviewProtocolClient.SECRET_HEADER);
            boolean authenticated = ("test-review-secret:" + identity.path("externalIdentity").asText()).equals(secret)
                    && "test_review".equals(identity.path("platformKey").asText());
            String key = exchange.getRequestHeaders().getFirst(TestReviewProtocolClient.KEY_HEADER);
            records.add(new RequestRecord(path, exchange.getRequestMethod(), identity.path("workspaceId").asLong(),
                    identity.path("accountId").asLong(), key, authenticated));
            if (!authenticated) { respond(exchange, 401, mapper.createObjectNode()); return; }
            var reply = mapper.createObjectNode();
            reply.set("identity", identity.deepCopy());
            var result = reply.putObject("result");
            if (path.equals(TestReviewProtocolClient.PATH_PREFIX + "connection")) {
                Instant now = Instant.now();
                result.put("verifiedIdentity", identity.path("externalIdentity").asText()).put("verifiedAt", now.toString())
                        .put("authorizationVerified", true).put("credentialValidUntil", now.plusSeconds(3600).toString())
                        .put("authorizationExpiresAt", now.plusSeconds(86_400).toString());
                result.putArray("scopes").add("post.write");
                respond(exchange, 200, reply);
                return;
            }
            if (key == null || key.isBlank()) { respond(exchange, 400, mapper.createObjectNode()); return; }
            var input = request.path("input");
            if (upload) {
                byte[] image = Base64.getDecoder().decode(input.path("bytesBase64").asText());
                if (!"image/png".equals(input.path("mime").asText()) || image.length == 0
                        || !DigestUtil.sha256Hex(image).equals(input.path("checksum").asText())) {
                    respond(exchange, 400, mapper.createObjectNode()); return;
                }
                result.put("mediaRef", "review-media:" + UUID.randomUUID()).put("checksum", input.path("checksum").asText());
            } else if (path.equals(TestReviewProtocolClient.PATH_PREFIX + "submissions")) {
                if (!input.path("media").isArray() || input.path("media").isEmpty()) { respond(exchange, 400, mapper.createObjectNode()); return; }
                for (var ref : input.path("media")) {
                    boolean known = effects.values().stream().anyMatch(effect -> effect.reply().path("result").path("mediaRef").asText().equals(ref.asText())
                            && effect.reply().path("identity").equals(identity));
                    if (!known) { respond(exchange, 400, mapper.createObjectNode()); return; }
                }
                result.put("status", "accepted").put("submissionRef", "test-submission:" + UUID.randomUUID());
            } else { respond(exchange, 404, mapper.createObjectNode()); return; }
            String effectKey = path + ":" + identity.path("workspaceId").asLong() + ":" + identity.path("accountId").asLong() + ":" + key;
            String hash = DigestUtil.sha256Hex(bytes);
            var stored = effects.computeIfAbsent(effectKey, ignored -> new Effect(hash, reply));
            if (!stored.hash().equals(hash)) { respond(exchange, 409, mapper.createObjectNode()); return; }
            if (!upload) {
                submissions.putIfAbsent(stored.reply().path("result").path("submissionRef").asText(),
                        new Submission(identity.path("workspaceId").asLong(), identity.path("accountId").asLong(), secret));
            }
            respond(exchange, 200, stored.reply());
        } catch (IllegalArgumentException exception) { respond(exchange, 400, mapper.createObjectNode()); }
        finally { exchange.close(); }
    }

    private void query(HttpExchange exchange) throws IOException {
        String rawQuery = exchange.getRequestURI().getRawQuery();
        if (rawQuery == null || !rawQuery.startsWith("submissionRef=") || rawQuery.contains("&")) { respond(exchange, 400, mapper.createObjectNode()); return; }
        String ref = URLDecoder.decode(rawQuery.substring("submissionRef=".length()), StandardCharsets.UTF_8);
        var original = submissions.get(ref);
        boolean authenticated = original != null && original.secret().equals(exchange.getRequestHeaders().getFirst(TestReviewProtocolClient.SECRET_HEADER))
                && sign(ref).signature().equals(exchange.getRequestHeaders().getFirst(SIGNATURE_HEADER));
        records.add(new RequestRecord(exchange.getRequestURI().getPath(), "GET", original == null ? 0 : original.workspaceId(),
                original == null ? 0 : original.accountId(), null, authenticated));
        if (!authenticated) { respond(exchange, 401, mapper.createObjectNode()); return; }
        var event = events.get(ref);
        if (event == null) { exchange.sendResponseHeaders(204, -1); return; }
        var signed = sign(mapper.writeValueAsString(event));
        exchange.getResponseHeaders().set(SIGNATURE_HEADER, signed.signature());
        respond(exchange, 200, event);
    }

    private SignedEvent sign(String body) throws IOException {
        try {
            var mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(signingSecret.getBytes(StandardCharsets.UTF_8), HMAC));
            return new SignedEvent(body, HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8))));
        } catch (java.security.GeneralSecurityException exception) { throw new IOException("test review signature"); }
    }

    private void respond(HttpExchange exchange, int status, JsonNode body) throws IOException {
        byte[] bytes = mapper.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    @Override public void close() { server.stop(0); }
    /** 只记录定位和是否认证，不保存正文/图片/秘密。 */
    public record RequestRecord(String path, String method, long workspaceId, long accountId, String requestKey, boolean authenticated) {}
    /** 原始签名事件只用于隔离回调资产，不当生产材料。 */
    public record SignedEvent(String body, String signature) {}
    private record Effect(String hash, ObjectNode reply) {}
    private record Submission(long workspaceId, long accountId, String secret) {
        @Override public String toString() { return "TestReviewSubmission[redacted]"; }
    }
}
