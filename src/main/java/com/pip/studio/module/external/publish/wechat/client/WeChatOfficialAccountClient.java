package com.pip.studio.module.external.publish.wechat.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.redis.RedisConstant;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatArticleDraftRequest;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatDraftCreationResult;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatInlineImage;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatNewspicDraftRequest;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 微信公众号发布适配器。
 */
@Component
@RequiredArgsConstructor
public class WeChatOfficialAccountClient implements PublishClient {

    private static final Pattern IMAGE_TAG_PATTERN = Pattern.compile("(?is)<img\\b[^>]*\\bsrc\\s*=\\s*([\"'])(.*?)\\1[^>]*>");
    private static final long TOKEN_REFRESH_SKEW_MILLIS = 300_000L;
    private static final int DEFAULT_TOKEN_EXPIRES_SECONDS = 7200;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final ObjectProvider<RedissonClient> redissonClientProvider;
    private final ConcurrentHashMap<String, WechatToken> localTokenCache = new ConcurrentHashMap<>();

    private String accessToken(String appid, String secret, boolean forceRefresh) throws IOException, InterruptedException {
        long now = System.currentTimeMillis();
        String normalizedAppid = valueOrEmpty(appid);
        WechatToken cached = cachedToken(normalizedAppid);
        if (!forceRefresh && cached != null && now < cached.expiresAtMillis()) {
            return cached.accessToken();
        }
        URI uri = URI.create("https://api.weixin.qq.com/cgi-bin/token?grant_type=client_credential"
                + "&appid=" + encodeQuery(appid)
                + "&secret=" + encodeQuery(secret));
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(60))
                .GET()
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        JsonNode data = parseJsonObject(response.body());
        if (data == null || textField(data, "access_token").isBlank()) {
            throw new BusinessException(Code.WECHAT_API_FAILED);
        }
        String token = textField(data, "access_token");
        int expiresIn = intField(data, "expires_in");
        cacheToken(normalizedAppid, token, expiresIn, now);
        return token;
    }

    private WechatToken cachedToken(String appid) {
        WechatToken redisToken = redisToken(appid);
        if (redisToken != null) {
            return redisToken;
        }
        return localTokenCache.get(valueOrEmpty(appid));
    }

    private WechatToken redisToken(String appid) {
        RedissonClient redissonClient = redissonClient();
        if (redissonClient == null) {
            return null;
        }
        try {
            RBucket<String> bucket = redissonClient.getBucket(tokenCacheKey(appid));
            String value = bucket.get();
            if (valueOrEmpty(value).isBlank()) {
                return null;
            }
            JsonNode tokenJson = parseJsonObject(value);
            String accessToken = textField(tokenJson, "accessToken");
            long expiresAtMillis = longField(tokenJson, "expiresAtMillis");
            if (accessToken.isBlank() || System.currentTimeMillis() >= expiresAtMillis) {
                return null;
            }
            return new WechatToken(accessToken, expiresAtMillis);
        } catch (Exception ignored) {
            return null;
        }
    }

    private void cacheToken(String appid, String accessToken, int expiresInSeconds, long nowMillis) {
        int safeExpiresInSeconds = expiresInSeconds <= 0 ? DEFAULT_TOKEN_EXPIRES_SECONDS : expiresInSeconds;
        long ttlMillis = Math.max(1_000L, safeExpiresInSeconds * 1000L - TOKEN_REFRESH_SKEW_MILLIS);
        long expiresAtMillis = nowMillis + ttlMillis;
        WechatToken token = new WechatToken(accessToken, expiresAtMillis);
        localTokenCache.put(valueOrEmpty(appid), token);

        RedissonClient redissonClient = redissonClient();
        if (redissonClient == null) {
            return;
        }
        try {
            ObjectNode tokenJson = objectNode();
            tokenJson.put("accessToken", accessToken);
            tokenJson.put("expiresAtMillis", expiresAtMillis);
            RBucket<String> bucket = redissonClient.getBucket(tokenCacheKey(appid));
            bucket.set(toJsonString(tokenJson), Math.max(1L, ttlMillis / 1000L), TimeUnit.SECONDS);
        } catch (Exception ignored) {
            // Redis 是多实例共享缓存；写入失败时保留本地进程兜底，不影响当前发布动作。
        }
    }

    private RedissonClient redissonClient() {
        try {
            return redissonClientProvider.getIfAvailable();
        } catch (Exception ignored) {
            return null;
        }
    }

    private String tokenCacheKey(String appid) {
        return RedisConstant.WECHAT_ACCESS_TOKEN + valueOrEmpty(appid);
    }

    private String uploadInlineImage(String accessToken, Path imagePath) throws IOException, InterruptedException {
        JsonNode data = postMultipart(
                "https://api.weixin.qq.com/cgi-bin/material/uploadimg?access_token=" + encodeQuery(accessToken),
                imagePath
        );
        if (data == null || textField(data, "url").isBlank()) {
            throw new BusinessException(Code.WECHAT_IMAGE_UPLOAD_FAILED);
        }
        return textField(data, "url");
    }

    private String uploadImageMaterial(String accessToken, Path imagePath) throws IOException, InterruptedException {
        JsonNode data = postMultipart(
                "https://api.weixin.qq.com/cgi-bin/material/add_material?access_token=" + encodeQuery(accessToken) + "&type=image",
                imagePath
        );
        if (data == null || textField(data, "media_id").isBlank()) {
            throw new BusinessException(Code.WECHAT_THUMB_UPLOAD_FAILED);
        }
        return textField(data, "media_id");
    }

    private String createArticleDraft(String accessToken, String title, String html, String digest, String thumbMediaId, String author)
            throws IOException, InterruptedException {
        JsonNode data = postJson(
                "https://api.weixin.qq.com/cgi-bin/draft/add?access_token=" + encodeQuery(accessToken),
                articleDraftBody(title, html, digest, thumbMediaId, author),
                "WeChat create_draft error"
        );
        if (data == null || textField(data, "media_id").isBlank()) {
            throw new BusinessException(Code.WECHAT_DRAFT_CREATE_FAILED);
        }
        return textField(data, "media_id");
    }

    private WechatDraftCreationResult createImageDraft(String accessToken, String title, List<String> imageMediaIds, String content)
            throws IOException, InterruptedException {
        List<String> safeImageMediaIds = imageMediaIds == null ? List.of() : imageMediaIds;
        JsonNode data = postJson(
                "https://api.weixin.qq.com/cgi-bin/draft/add?access_token=" + encodeQuery(accessToken),
                imageDraftBody(title, safeImageMediaIds, content),
                "WeChat create_image_post error"
        );
        if (data == null || textField(data, "media_id").isBlank()) {
            throw new BusinessException(Code.WECHAT_DRAFT_CREATE_FAILED);
        }
        return new WechatDraftCreationResult(textField(data, "media_id"), safeImageMediaIds.size(), 0);
    }

    /**
     * 按公众号账号凭据创建文章草稿，包含 token、正文图片上传、封面上传和草稿创建。
     *
     * @param draftRequest 文章草稿请求
     * @return 标准草稿响应
     * @throws IOException          文件或请求失败时抛出
     * @throws InterruptedException 请求被中断时抛出
     */
    @Override
    public WechatDraftCreationResult createArticleDraft(WechatArticleDraftRequest draftRequest) throws IOException, InterruptedException {
        if (draftRequest == null) {
            throw new BusinessException(Code.WECHAT_DRAFT_CREATE_FAILED);
        }
        String accessToken = accessToken(draftRequest.appid(), draftRequest.secret(), false);
        InlineUploadResult inlineUpload = uploadAndRewriteInlineImages(accessToken, draftRequest.html(), draftRequest.inlineImages());
        String thumbMediaId = draftRequest.thumbImagePath() == null ? "" : uploadImageMaterial(accessToken, draftRequest.thumbImagePath());
        String mediaId = createArticleDraft(
                accessToken,
                valueOrEmpty(draftRequest.title()),
                inlineUpload.html(),
                valueOrEmpty(draftRequest.digest()),
                thumbMediaId,
                valueOrEmpty(draftRequest.author())
        );
        return new WechatDraftCreationResult(mediaId, 0, inlineUpload.imageCount());
    }

    /**
     * 按公众号账号凭据创建图片草稿，包含 token、图片素材上传和 newspic 草稿创建。
     *
     * @param draftRequest 图片草稿请求
     * @return 标准草稿响应
     * @throws IOException          文件或请求失败时抛出
     * @throws InterruptedException 请求被中断时抛出
     */
    @Override
    public WechatDraftCreationResult createNewspicDraft(WechatNewspicDraftRequest draftRequest) throws IOException, InterruptedException {
        if (draftRequest == null) {
            throw new BusinessException(Code.WECHAT_DRAFT_CREATE_FAILED);
        }
        String accessToken = accessToken(draftRequest.appid(), draftRequest.secret(), false);
        List<String> mediaIds = draftRequest.imagePaths() == null
                ? List.of()
                : draftRequest.imagePaths().stream().map(path -> uploadImageMaterialUnchecked(accessToken, path)).toList();
        return createImageDraft(
                accessToken,
                valueOrEmpty(draftRequest.title()),
                mediaIds,
                valueOrEmpty(draftRequest.content())
        );
    }

    private InlineUploadResult uploadAndRewriteInlineImages(String accessToken, String html, List<WechatInlineImage> inlineImages) throws IOException, InterruptedException {
        String value = valueOrEmpty(html);
        if (inlineImages == null || inlineImages.isEmpty() || value.isBlank()) {
            return new InlineUploadResult(value, 0);
        }
        Matcher matcher = IMAGE_TAG_PATTERN.matcher(value);
        StringBuilder rewritten = new StringBuilder();
        int count = 0;
        int imageIndex = 0;
        while (matcher.find()) {
            String src = valueOrEmpty(matcher.group(2));
            WechatInlineImage inlineImage = nextMatchingInlineImage(inlineImages, imageIndex, src);
            if (inlineImage == null) {
                continue;
            }
            String uploadedUrl = uploadInlineImage(accessToken, inlineImage.imagePath());
            String updatedTag = matcher.group(0).replace(src, uploadedUrl);
            matcher.appendReplacement(rewritten, Matcher.quoteReplacement(updatedTag));
            count++;
            imageIndex++;
        }
        matcher.appendTail(rewritten);
        return new InlineUploadResult(rewritten.toString(), count);
    }

    private WechatInlineImage nextMatchingInlineImage(List<WechatInlineImage> inlineImages, int imageIndex, String sourceUrl) {
        if (inlineImages == null || imageIndex >= inlineImages.size()) {
            return null;
        }
        WechatInlineImage inlineImage = inlineImages.get(imageIndex);
        if (inlineImage == null || inlineImage.imagePath() == null || valueOrEmpty(inlineImage.sourceUrl()).isBlank()) {
            return null;
        }
        return valueOrEmpty(inlineImage.sourceUrl()).equals(sourceUrl) ? inlineImage : null;
    }

    private String uploadImageMaterialUnchecked(String accessToken, Path imagePath) {
        try {
            return uploadImageMaterial(accessToken, imagePath);
        } catch (IOException ex) {
            throw new BusinessException(Code.WECHAT_THUMB_UPLOAD_FAILED);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessException(Code.WECHAT_THUMB_UPLOAD_FAILED);
        }
    }

    static ObjectNode articleDraftBody(String title, String html, String digest, String thumbMediaId, String author) {
        ObjectNode article = objectNode();
        article.put("title", valueOrEmpty(title));
        article.put("author", valueOrEmpty(author));
        article.put("digest", valueOrEmpty(digest));
        article.put("content", valueOrEmpty(html));
        article.put("show_cover_pic", 0);
        if (!valueOrEmpty(thumbMediaId).isBlank()) {
            article.put("thumb_media_id", thumbMediaId);
        }
        ObjectNode body = objectNode();
        body.set("articles", arrayNode().add(article));
        return body;
    }

    static ObjectNode imageDraftBody(String title, List<String> imageMediaIds, String content) {
        ArrayNode imageList = arrayNode();
        for (String mediaId : imageMediaIds == null ? List.<String>of() : imageMediaIds) {
            ObjectNode image = objectNode();
            image.put("image_media_id", valueOrEmpty(mediaId));
            imageList.add(image);
        }
        ObjectNode imageInfo = objectNode();
        imageInfo.set("image_list", imageList);

        ObjectNode article = objectNode();
        article.put("article_type", "newspic");
        article.put("title", valueOrEmpty(title));
        article.put("content", valueOrEmpty(content));
        article.set("image_info", imageInfo);
        article.put("need_open_comment", 0);
        article.put("only_fans_can_comment", 0);

        ObjectNode body = objectNode();
        body.set("articles", arrayNode().add(article));
        return body;
    }

    private JsonNode postJson(String url, JsonNode body, String errorPrefix) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(120))
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(toJsonString(body), StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonNode data = parseJsonObject(response.body());
        int errcode = intField(data, "errcode");
        if (errcode != 0) {
            String errmsg = blankDefault(textField(data, "errmsg"), "unknown error");
            throw new BusinessException(Code.WECHAT_DRAFT_CREATE_FAILED);
        }
        return data;
    }

    private JsonNode postMultipart(String url, Path imagePath) throws IOException, InterruptedException {
        String boundary = "----PipStudio" + UUID.randomUUID().toString().replace("-", "");
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(120))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(multipartFileBody(imagePath, boundary))
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        return parseJsonObject(response.body());
    }

    private HttpRequest.BodyPublisher multipartFileBody(Path imagePath, String boundary) throws IOException {
        MediaType contentType = MediaTypeFactory.getMediaType(imagePath.getFileName().toString())
                .orElse(MediaType.APPLICATION_OCTET_STREAM);
        String header = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"media\"; filename=\"" + imagePath.getFileName() + "\"\r\n"
                + "Content-Type: " + contentType + "\r\n\r\n";
        String footer = "\r\n--" + boundary + "--\r\n";
        return HttpRequest.BodyPublishers.ofByteArrays(List.of(
                header.getBytes(StandardCharsets.UTF_8),
                Files.readAllBytes(imagePath),
                footer.getBytes(StandardCharsets.UTF_8)
        ));
    }

    private String encodeQuery(String value) {
        return URLEncoder.encode(valueOrEmpty(value), StandardCharsets.UTF_8);
    }

    static ObjectNode parseJsonObject(String value) {
        try {
            JsonNode node = OBJECT_MAPPER.readTree(blankDefault(value, "{}"));
            return node != null && node.isObject() ? (ObjectNode) node : objectNode();
        } catch (Exception ignored) {
            return objectNode();
        }
    }

    static ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    static ArrayNode arrayNode() {
        return OBJECT_MAPPER.createArrayNode();
    }

    static String toJsonString(JsonNode value) {
        return value == null ? "{}" : value.toString();
    }

    static String textField(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || value.isNull() || value.isMissingNode()) {
            return "";
        }
        return value.isValueNode() ? value.asText().trim() : value.toString().trim();
    }

    static int intField(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || value.isNull() || value.isMissingNode()) {
            return 0;
        }
        if (value.isNumber()) {
            return value.asInt();
        }
        try {
            return Integer.parseInt(textField(node, field));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    static long longField(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || value.isNull() || value.isMissingNode()) {
            return 0L;
        }
        if (value.isNumber()) {
            return value.asLong();
        }
        try {
            return Long.parseLong(textField(node, field));
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String blankDefault(Object value, String defaultValue) {
        String text = text(value);
        return text.isBlank() ? defaultValue : text;
    }

    private static String valueOrEmpty(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private record InlineUploadResult(String html, int imageCount) {
    }

    private record WechatToken(String accessToken, long expiresAtMillis) {
    }
}
