package com.pip.studio.module.external.publish.testecho.fixture;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.external.publish.testecho.client.TestEchoProtocolClient;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** 隔离供应商真实HTTP资产，只绑定本机随机端口；不接生产账号、不持久化秘密。 */
public final class TestEchoSupplier implements AutoCloseable {
    /** 本协议测试请求上限，包含单张图片base64；单位字节。 */
    private static final int MAX_REQUEST_BYTES = 4_500_000;
    /** 在供应商侧控制明确拒绝与提交成功后失响应，不在业务Executor制造假结果。 */
    private static final String REJECT_TITLE = "[test:fail]";
    private static final String LOST_RESPONSE_TITLE = "[test:unknown]";
    private final ObjectMapper mapper;
    private final HttpServer server;
    private final List<RequestRecord> records = new CopyOnWriteArrayList<>();
    private final Map<String, StoredReply> effects = new ConcurrentHashMap<>();

    public TestEchoSupplier(ObjectMapper mapper) throws IOException {
        this.mapper = mapper;
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(TestEchoProtocolClient.PATH_PREFIX, this::handle);
        server.start();
    }

    public URI baseUri() { return URI.create("http://127.0.0.1:" + server.getAddress().getPort()); }
    public List<RequestRecord> records() { return List.copyOf(records); }
    public int committedEffects() { return effects.size(); }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            if (!"POST".equals(exchange.getRequestMethod()) || exchange.getRequestURI().getRawQuery() != null) {
                respond(exchange, 405, mapper.createObjectNode());
                return;
            }
            byte[] bytes = exchange.getRequestBody().readNBytes(MAX_REQUEST_BYTES + 1);
            if (bytes.length > MAX_REQUEST_BYTES) {
                respond(exchange, 413, mapper.createObjectNode());
                return;
            }
            var request = mapper.readTree(bytes);
            if (request == null || !request.isObject()) {
                respond(exchange, 400, mapper.createObjectNode());
                return;
            }
            String path = exchange.getRequestURI().getPath();
            String key = exchange.getRequestHeaders().getFirst(TestEchoProtocolClient.IDEMPOTENCY_HEADER);
            boolean authenticated = ("test-secret:" + request.path("externalIdentity").asText())
                    .equals(exchange.getRequestHeaders().getFirst(TestEchoProtocolClient.SECRET_HEADER));
            String requestHash = cn.hutool.crypto.digest.DigestUtil.sha256Hex(bytes);
            records.add(new RequestRecord(path, request.path("platformKey").asText(),
                    request.path("workspaceId").asLong(), request.path("accountId").asLong(),
                    request.path("identityVersion").asInt(), request.path("authVersion").asInt(), key, requestHash, authenticated));
            if (!authenticated) {
                respond(exchange, 401, mapper.createObjectNode());
                return;
            }
            ObjectNode reply = ((ObjectNode) request).deepCopy();
            // 供应商不把正文、图片字节或凭据原样写入响应/调用记录。
            reply.remove(List.of("fields", "bytesBase64", "media"));
            if (path.equals(TestEchoProtocolClient.PATH_PREFIX + "connection")) {
                Instant now = Instant.now();
                reply.put("verifiedIdentity", request.path("externalIdentity").asText())
                        .put("verifiedAt", now.toString()).put("credentialValidUntil", now.plus(1, ChronoUnit.HOURS).toString())
                        .put("authorizationVerified", true).put("authorizationExpiresAt", now.plus(1, ChronoUnit.DAYS).toString());
                reply.putArray("scopes").add("draft.write");
                respond(exchange, 200, reply);
                return;
            }
            if (key == null || key.isBlank()) {
                respond(exchange, 400, mapper.createObjectNode());
                return;
            }
            if (path.equals(TestEchoProtocolClient.PATH_PREFIX + "media")) {
                byte[] image = Base64.getDecoder().decode(request.path("bytesBase64").asText());
                if (!request.path("checksum").asText().equals(cn.hutool.crypto.digest.DigestUtil.sha256Hex(image))) {
                    respond(exchange, 400, mapper.createObjectNode());
                    return;
                }
                reply.put("mediaRef", "echo-media:" + UUID.randomUUID());
            } else if (path.equals(TestEchoProtocolClient.PATH_PREFIX + "drafts")) {
                if (REJECT_TITLE.equals(request.path("fields").path("title").asText())) {
                    reply.put("status", "rejected");
                    respond(exchange, 200, reply);
                    return;
                }
                reply.put("status", "savedDraft").put("draftRef", "echo-draft:" + UUID.randomUUID());
            } else {
                respond(exchange, 404, mapper.createObjectNode());
                return;
            }
            String effectKey = path + ":" + request.path("platformKey").asText() + ":" + request.path("workspaceId").asLong()
                    + ":" + request.path("accountId").asLong() + ":" + key;
            var stored = effects.computeIfAbsent(effectKey, ignored -> new StoredReply(requestHash, reply));
            if (!stored.requestHash().equals(requestHash)) {
                respond(exchange, 409, mapper.createObjectNode());
                return;
            }
            if (path.endsWith("/drafts") && LOST_RESPONSE_TITLE.equals(request.path("fields").path("title").asText())) {
                // 副作用已记录但连接关闭，真实客户端失响应；不能用业务返回值模拟unknown。
                exchange.close();
                return;
            }
            respond(exchange, 200, stored.reply());
        } catch (IllegalArgumentException exception) {
            respond(exchange, 400, mapper.createObjectNode());
        } finally {
            exchange.close();
        }
    }

    private void respond(HttpExchange exchange, int status, JsonNode body) throws IOException {
        byte[] bytes = mapper.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    @Override public void close() { server.stop(0); }

    /** 脱敏调用证据，不含secret、正文或原图片字节。 */
    public record RequestRecord(String path, String platformKey, long workspaceId, long accountId,
            int identityVersion, int authVersion, String idempotencyKey, String requestHash, boolean authenticated) {}
    private record StoredReply(String requestHash, ObjectNode reply) {}
}
