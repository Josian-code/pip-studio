package com.pip.studio.module.external.publish.telegram.client;

import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.account.client.TelegramBotConnectionClient;
import com.pip.studio.module.external.account.model.dto.ConnectionCredentialRequest;
import com.pip.studio.module.external.account.model.dto.PlatformCredentialContextDTO;
import com.pip.studio.module.external.publish.telegram.model.dto.TelegramPhoto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TelegramBotClientTest {
    private static final ConnectionCredentialRequest ACCOUNT = new ConnectionCredentialRequest(
            new PlatformCredentialContextDTO(7L, 11L, 1, 4), "telegram", "-100900", "1234:" + "z".repeat(30));
    private static final String CHAT = "{\"type\":\"channel\",\"id\":-100900}";
    private static final String PERMISSION = "{\"status\":\"administrator\",\"can_post_messages\":true,"
            + "\"user\":{\"id\":1234,\"is_bot\":true}}";
    @TempDir Path folder;
    private final ArrayDeque<CompletableFuture<HttpResponse<byte[]>>> replies = new ArrayDeque<>();
    private final List<HttpRequest> sent = new ArrayList<>();
    private final AtomicInteger effects = new AtomicInteger();
    private final AtomicInteger calls = new AtomicInteger();
    private final HttpClient http = mock(HttpClient.class);
    private final TelegramBotClient client = new TelegramBotClient(http);

    TelegramBotClientTest() {
        when(http.sendAsync(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<byte[]>>any()))
                .thenAnswer(invocation -> {
                    sent.add(invocation.getArgument(0));
                    return replies.remove();
                });
    }

    @SuppressWarnings("unchecked")
    private void reply(int status, String body) {
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body.getBytes(StandardCharsets.UTF_8));
        replies.add(CompletableFuture.completedFuture(response));
    }

    private void ok(String value) {
        reply(200, "{\"ok\":true,\"result\":" + value + "}");
    }

    private void authorize(String permissions) {
        ok("{\"id\":1234,\"is_bot\":true}");
        ok(CHAT);
        ok(permissions);
    }

    private String message(int id) {
        return "{\"chat\":" + CHAT + ",\"message_id\":" + id + ",\"photo\":[{\"file_id\":\"private\"}]}";
    }

    private TelegramPhoto image(String text) throws Exception {
        return new TelegramPhoto(Files.writeString(folder.resolve(text + ".png"), text), "image/png");
    }

    private String body(HttpRequest request) throws Exception {
        var bytes = new ByteArrayOutputStream();
        var finished = new CompletableFuture<Void>();
        request.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<>() {
            public void onSubscribe(Flow.Subscription s) { s.request(Long.MAX_VALUE); }
            public void onNext(ByteBuffer b) {
                byte[] part = new byte[b.remaining()];
                b.get(part);
                bytes.writeBytes(part);
            }
            public void onError(Throwable ex) { finished.completeExceptionally(ex); }
            public void onComplete() { finished.complete(null); }
        });
        finished.get(3, TimeUnit.SECONDS);
        return bytes.toString(StandardCharsets.UTF_8);
    }

    @Test
    void checksChannelThenPostsOneAlbumInOriginalOrder() throws Exception {
        authorize(PERMISSION);
        ok("[" + message(9) + "," + message(10) + "]");
        var result = client.send(ACCOUNT, List.of(image("imageOne"), image("imageTwo")), "标题\n\n配文",
                calls::incrementAndGet, effects::incrementAndGet);
        assertEquals(List.of(9L, 10L), result.messageIds());
        assertFalse(result.rejected());
        assertEquals(4, calls.get());
        assertEquals(1, effects.get());
        assertEquals(List.of("getMe", "getChat", "getChatMember", "sendMediaGroup"), sent.stream()
                .map(item -> item.uri().getPath().substring(item.uri().getPath().lastIndexOf('/') + 1)).toList());
        assertTrue(sent.stream().allMatch(item -> item.method().equals("POST")
                && "https".equals(item.uri().getScheme()) && "api.telegram.org".equals(item.uri().getHost())));
        assertEquals("{\"chat_id\":-100900,\"user_id\":1234}", body(sent.get(2)));
        var data = body(sent.getLast());
        assertTrue(data.contains("\"media\":\"attach://photo0\",\"caption\":\"标题\\n\\n配文\""));
        assertTrue(data.contains("\"media\":\"attach://photo1\"}"));
        assertTrue(data.contains("name=\"chat_id\"\r\n\r\n-100900\r\n"));
        assertTrue(data.contains("imageOne") && data.indexOf("imageOne") < data.indexOf("imageTwo"));
        assertFalse(data.contains(ACCOUNT.secret()));
        assertFalse(result.toString().contains("private"));
    }

    @Test
    void singleImageUsesSendPhotoAndOnlyExplicitRejectionIsDefinitive() throws Exception {
        authorize(PERMISSION);
        reply(403, "{\"ok\":false,\"error_code\":403,\"description\":\"redacted\"}");
        var result = client.send(ACCOUNT, List.of(image("single")), "单图", calls::incrementAndGet, effects::incrementAndGet);
        assertTrue(result.rejected());
        assertTrue(result.messageIds().isEmpty());
        assertTrue(sent.getLast().uri().getPath().endsWith("/sendPhoto"));
        assertTrue(body(sent.getLast()).contains("name=\"photo\"; filename=\"photo.png\""));
        assertEquals(1, effects.get());
    }

    @Test
    void permissionMismatchAndStaleAuthorizationNeverReachUpload() throws Exception {
        authorize(PERMISSION.replace("messages\":true", "messages\":false"));
        assertThrows(BusinessException.class, () -> client.send(ACCOUNT, List.of(image("denied")), "x",
                calls::incrementAndGet, effects::incrementAndGet));
        assertEquals(0, effects.get());
        authorize(PERMISSION);
        assertThrows(IllegalStateException.class, () -> client.send(ACCOUNT, List.of(image("changed")), "x",
                calls::incrementAndGet, () -> { throw new IllegalStateException("revoked"); }));
        assertEquals(6, sent.size());
        ok("{\"id\":5678,\"is_bot\":true}");
        assertThrows(BusinessException.class, () -> client.checkChannel(ACCOUNT, calls::incrementAndGet));
        assertEquals(7, sent.size());
        assertThrows(BusinessException.class, () -> client.checkChannel(new ConnectionCredentialRequest(
                ACCOUNT.context(), "telegram", "@alias", ACCOUNT.secret()), calls::incrementAndGet));
        assertEquals(7, sent.size());
    }

    @Test
    void unexpectedRepliesAndTimeoutRemainUnknownWithoutRetryOrLeakingRequest() throws Exception {
        for (String result : List.of(message(1).replace("-100900", "-88"), message(0), "[]", "null", "malformed")) {
            authorize(PERMISSION);
            ok(result);
            assertThrows(BusinessException.class, () -> client.send(ACCOUNT, List.of(image("unknown")), "x",
                    calls::incrementAndGet, effects::incrementAndGet));
        }
        authorize(PERMISSION);
        replies.add(CompletableFuture.failedFuture(new HttpTimeoutException(ACCOUNT.secret())));
        var timeout = assertThrows(BusinessException.class, () -> client.send(ACCOUNT, List.of(image("timeout")),
                "x", calls::incrementAndGet, effects::incrementAndGet));
        assertFalse(timeout.toString().contains(ACCOUNT.secret()));
        assertNull(timeout.getCause());
        assertEquals(6, effects.get());
        assertEquals(24, sent.size());
    }

    @Test
    void sendsPlainTextWithExactLineBreaksAndNoFormattingOrLinkPreview() throws Exception {
        authorize(PERMISSION);
        ok("{\"chat\":" + CHAT + ",\"message_id\":70,\"text\":\"标题\\n\\n<正文>\"}");
        var response = client.sendText(ACCOUNT, "标题\n\n<正文>", calls::incrementAndGet, effects::incrementAndGet);
        assertEquals(List.of(70L), response.messageIds());
        assertEquals(1, effects.get());
        assertTrue(sent.getLast().uri().getPath().endsWith("/sendMessage"));
        assertEquals("{\"chat_id\":-100900,\"text\":\"标题\\n\\n<正文>\",\"link_preview_options\":{\"is_disabled\":true}}",
                body(sent.getLast()));
        assertThrows(BusinessException.class,
                () -> client.sendText(ACCOUNT, "a".repeat(4097), calls::incrementAndGet, effects::incrementAndGet));
        assertEquals(4, sent.size());
    }

    @Test
    void verificationIsForOneFixedChannelAndScope() throws Exception {
        authorize(PERMISSION);
        var verification = new TelegramBotConnectionClient(client).verify(ACCOUNT);
        assertEquals("-100900", verification.verifiedIdentity());
        assertEquals(List.of("can_post_messages"), verification.scopes());
        assertEquals(3, sent.size());
    }
}
