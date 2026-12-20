package com.pip.studio.module.external.publish.telegram.client;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.rest.BoundedResponseBody;
import com.pip.studio.module.external.account.model.dto.ConnectionCredentialRequest;
import com.pip.studio.module.external.publish.telegram.model.dto.TelegramPhoto;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

import static java.net.http.HttpRequest.BodyPublishers;

/** 固定 Bot API，按原图顺序执行一次上传。原始请求地址、响应描述及异常均可能含秘密。 */
@Component
public final class TelegramBotClient {
    public static final int MAX_PHOTOS = 10;
    public static final int MAX_PHOTO_BYTES = 10 * 1024 * 1024;
    public static final int MAX_CAPTION = 1024;
    public static final int MAX_TEXT = 4096;
    private static final Duration CHECK_TIMEOUT = Duration.ofSeconds(8);
    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(90);
    private static final int MAX_RESPONSE = 1024 * 1024;
    private static final Pattern TOKEN = Pattern.compile("[1-9][0-9]{0,15}:[A-Za-z0-9_-]{20,220}");
    private static final Pattern CHANNEL_ID = Pattern.compile("-[1-9][0-9]{0,15}");
    private static final ObjectMapper JSON = new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private final HttpClient http;

    public TelegramBotClient() {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER).version(HttpClient.Version.HTTP_1_1).build());
    }

    TelegramBotClient(HttpClient http) {
        this.http = http;
    }

    @PreDestroy
    public void close() {
        http.shutdownNow();
    }

    public void checkChannel(ConnectionCredentialRequest account, Runnable beforeCall) throws InterruptedException {
        if (account == null || !"telegram".equals(account.platformKey()) || account.protocolTarget() != null
                || account.context() == null || !account.context().isComplete()
                || account.externalIdentity() == null || !CHANNEL_ID.matcher(account.externalIdentity()).matches()
                || account.secret() == null || !TOKEN.matcher(account.secret()).matches()) {
            throw new BusinessException(Code.ACCOUNT_CREDENTIAL_UNAVAILABLE);
        }
        var bot = check(account, "getMe", "{}", beforeCall);
        long id = positive(bot.path("id"));
        if (id <= 0 || !bot.path("is_bot").booleanValue()
                || !account.secret().startsWith(id + ":")) throw unavailable();
        var channel = JSON.createObjectNode().put("chat_id", Long.parseLong(account.externalIdentity()));
        var chat = check(account, "getChat", channel.toString(), beforeCall);
        if (!matchesChannel(chat, account.externalIdentity())) throw unavailable();
        var member = check(account, "getChatMember", channel.put("user_id", id).toString(), beforeCall);
        if (!"administrator".equals(member.path("status").textValue())
                || !member.path("can_post_messages").booleanValue()
                || !member.path("user").path("is_bot").booleanValue()
                || positive(member.path("user").path("id")) != id) throw unavailable();
    }

    /** 成功时只保留有序的目标消息 ID。没有收到完整、可信的回复时由 Worker 按未知处理。 */
    public SendResult send(ConnectionCredentialRequest account, List<TelegramPhoto> photos, String caption,
            Runnable beforeCall, Runnable beforeEffect) throws InterruptedException {
        if (photos == null || photos.isEmpty() || photos.size() > MAX_PHOTOS || caption == null
                || caption.codePointCount(0, caption.length()) > MAX_CAPTION) throw invalid();
        checkChannel(account, beforeCall);
        boolean album = photos.size() > 1;
        String boundary = "pip-" + UUID.randomUUID();
        var parts = new ArrayList<HttpRequest.BodyPublisher>();
        field(parts, boundary, "chat_id", account.externalIdentity());
        if (album) {
            var media = JSON.createArrayNode();
            for (int i = 0; i < photos.size(); i++) {
                var item = media.addObject().put("type", "photo").put("media", "attach://photo" + i);
                if (i == 0) item.put("caption", caption);
            }
            field(parts, boundary, "media", media.toString());
        } else {
            field(parts, boundary, "caption", caption);
        }
        for (int i = 0; i < photos.size(); i++) {
            var photo = photos.get(i);
            String type = photo.contentType();
            if (!"image/png".equals(type) && !"image/jpeg".equals(type)) throw invalid();
            String name = album ? "photo" + i : "photo";
            String extension = "image/png".equals(type) ? ".png" : ".jpg";
            parts.add(BodyPublishers.ofString("--" + boundary + "\r\nContent-Disposition: form-data; name=\""
                    + name + "\"; filename=\"" + name + extension + "\"\r\nContent-Type: " + type + "\r\n\r\n"));
            try {
                long size = Files.size(photo.path());
                if (size <= 0 || size > MAX_PHOTO_BYTES) throw invalid();
                parts.add(BodyPublishers.ofFile(photo.path()));
            } catch (IOException failure) {
                throw invalid();
            }
            parts.add(BodyPublishers.ofString("\r\n"));
        }
        parts.add(BodyPublishers.ofString("--" + boundary + "--\r\n"));
        var request = request(account, album ? "sendMediaGroup" : "sendPhoto", SEND_TIMEOUT)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(BodyPublishers.concat(parts.toArray(HttpRequest.BodyPublisher[]::new))).build();
        beforeCall.run();
        beforeEffect.run();
        var response = exchange(request, SEND_TIMEOUT);
        if (response.rejected()) return new SendResult(true, List.of());
        JsonNode messages = response.result();
        if (album && (!messages.isArray() || messages.size() != photos.size())
                || !album && !messages.isObject()) throw unavailable();
        var ids = new LinkedHashSet<Long>();
        for (int i = 0; i < photos.size(); i++) {
            var message = album ? messages.path(i) : messages;
            long messageId = positive(message.path("message_id"));
            if (!matchesChannel(message.path("chat"), account.externalIdentity())
                    || !message.path("photo").isArray() || message.path("photo").isEmpty()
                    || messageId <= 0 || !ids.add(messageId)) throw unavailable();
        }
        return new SendResult(false, List.copyOf(ids));
    }

    /** 纯文字一次提交，不启用格式解析或自动展开链接。 */
    public SendResult sendText(ConnectionCredentialRequest account, String text,
            Runnable beforeCall, Runnable beforeEffect) throws InterruptedException {
        if (text == null || text.isBlank() || text.codePointCount(0, text.length()) > MAX_TEXT) throw invalid();
        checkChannel(account, beforeCall);
        var body = JSON.createObjectNode().put("chat_id", Long.parseLong(account.externalIdentity())).put("text", text);
        body.putObject("link_preview_options").put("is_disabled", true);
        var request = request(account, "sendMessage", SEND_TIMEOUT).header("Content-Type", "application/json")
                .POST(BodyPublishers.ofString(body.toString())).build();
        beforeCall.run();
        beforeEffect.run();
        var response = exchange(request, SEND_TIMEOUT);
        if (response.rejected()) return new SendResult(true, List.of());
        var message = response.result();
        long id = positive(message.path("message_id"));
        if (!matchesChannel(message.path("chat"), account.externalIdentity())
                || id <= 0 || !message.path("text").isTextual() || !text.equals(message.path("text").textValue())) {
            throw unavailable();
        }
        return new SendResult(false, List.of(id));
    }

    private static void field(List<HttpRequest.BodyPublisher> parts, String boundary, String key, String value) {
        parts.add(BodyPublishers.ofString("--" + boundary + "\r\nContent-Disposition: form-data; name=\""
                + key + "\"\r\n\r\n" + value + "\r\n"));
    }

    private JsonNode check(ConnectionCredentialRequest account, String method, String body, Runnable guard)
            throws InterruptedException {
        var request = request(account, method, CHECK_TIMEOUT).header("Content-Type", "application/json")
                .POST(BodyPublishers.ofString(body)).build();
        guard.run();
        var response = exchange(request, CHECK_TIMEOUT);
        if (response.rejected() || !response.result().isObject()) throw unavailable();
        return response.result();
    }

    private HttpRequest.Builder request(ConnectionCredentialRequest account, String method, Duration timeout) {
        return HttpRequest.newBuilder(URI.create("https://api.telegram.org/bot" + account.secret() + "/" + method))
                .timeout(timeout);
    }

    private Reply exchange(HttpRequest request, Duration timeout) throws InterruptedException {
        try {
            var future = http.sendAsync(request, BoundedResponseBody.bytes(MAX_RESPONSE));
            try {
                var response = future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
                var body = JSON.readTree(response.body());
                int status = response.statusCode();
                if (body != null && body.path("ok").isBoolean()) {
                    if (status == 200 && body.path("ok").booleanValue() && body.hasNonNull("result")) {
                        return new Reply(false, body.get("result"));
                    }
                    if (!body.path("ok").booleanValue() && status >= 400 && status < 500
                            && status != 408 && positive(body.path("error_code")) == status && !body.has("result")) {
                        return new Reply(true, null);
                    }
                }
                throw unavailable();
            } catch (TimeoutException | InterruptedException timeoutOrInterrupt) {
                future.cancel(true);
                throw timeoutOrInterrupt;
            }
        } catch (IOException | ExecutionException | TimeoutException | RuntimeException failure) {
            // 不传播 URI、响应体、原异常或供应商描述。
            throw unavailable();
        }
    }

    private static boolean matchesChannel(JsonNode chat, String id) {
        return "channel".equals(chat.path("type").textValue()) && chat.path("id").isIntegralNumber()
                && id.equals(chat.path("id").asText());
    }

    private static long positive(JsonNode value) {
        return value.isIntegralNumber() && value.canConvertToLong() && value.longValue() > 0 ? value.longValue() : 0;
    }

    private static BusinessException unavailable() {
        return new BusinessException(Code.ACCOUNT_CONNECTION_FAILED);
    }

    private static BusinessException invalid() {
        return new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
    }

    private record Reply(boolean rejected, JsonNode result) {}
    public record SendResult(boolean rejected, List<Long> messageIds) {}
}
