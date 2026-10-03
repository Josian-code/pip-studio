package com.pip.studio.module.external.publish.wechat.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.account.client.WechatAccessTokenClient;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatArticleDraftRequest;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatDraftCreationResult;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatInlineImage;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatNewspicDraftRequest;
import lombok.RequiredArgsConstructor;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 微信公众号发布适配器。
 */
@Component
@RequiredArgsConstructor
public class WeChatOfficialAccountClient implements PublishClient {

    private static final Pattern IMAGE_TAG_PATTERN = Pattern.compile("(?is)<img\\b[^>]*\\bsrc\\s*=\\s*([\"'])(.*?)\\1[^>]*>");
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final WechatAccessTokenClient accessTokenClient;

    private String uploadInlineImage(String accessToken, Path imagePath, Runnable guard)
            throws IOException, InterruptedException {
        guard.run();
        JsonNode data = postMultipart(
                "https://api.weixin.qq.com/cgi-bin/material/uploadimg?access_token=" + encodeQuery(accessToken),
                imagePath
        );
        if (data == null || textField(data, "url").isBlank()) {
            throw new BusinessException(Code.WECHAT_IMAGE_UPLOAD_FAILED);
        }
        return textField(data, "url");
    }

    private String uploadImageMaterial(String accessToken, Path imagePath, Runnable guard)
            throws IOException, InterruptedException {
        guard.run();
        JsonNode data = postMultipart(
                "https://api.weixin.qq.com/cgi-bin/material/add_material?access_token=" + encodeQuery(accessToken) + "&type=image",
                imagePath
        );
        if (data == null || textField(data, "media_id").isBlank()) {
            throw new BusinessException(Code.WECHAT_THUMB_UPLOAD_FAILED);
        }
        return textField(data, "media_id");
    }

    private String createArticleDraft(String accessToken, String title, String html, String digest, String thumbMediaId,
            String author, Runnable guard)
            throws IOException, InterruptedException {
        guard.run();
        JsonNode data = postJson(
                "https://api.weixin.qq.com/cgi-bin/draft/add?access_token=" + encodeQuery(accessToken),
                articleDraftBody(title, html, digest, thumbMediaId, author)
        );
        if (data == null || textField(data, "media_id").isBlank()) {
            throw new BusinessException(Code.WECHAT_DRAFT_CREATE_FAILED);
        }
        return textField(data, "media_id");
    }

    private WechatDraftCreationResult createImageDraft(String accessToken, String title, List<String> imageMediaIds,
            String content, Runnable guard)
            throws IOException, InterruptedException {
        guard.run();
        List<String> safeImageMediaIds = imageMediaIds == null ? List.of() : imageMediaIds;
        JsonNode data = postJson(
                "https://api.weixin.qq.com/cgi-bin/draft/add?access_token=" + encodeQuery(accessToken),
                imageDraftBody(title, safeImageMediaIds, content)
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
        return createArticleDraft(draftRequest, () -> {
        });
    }

    @Override
    public WechatDraftCreationResult createArticleDraft(WechatArticleDraftRequest draftRequest,
            Runnable beforeExternalCall) throws IOException, InterruptedException {
        return createArticleDraft(draftRequest, beforeExternalCall, beforeExternalCall);
    }

    @Override
    public WechatDraftCreationResult createArticleDraft(WechatArticleDraftRequest draftRequest,
            Runnable beforeExternalCall, Runnable beforeExternalEffect) throws IOException, InterruptedException {
        if (draftRequest == null) {
            throw new BusinessException(Code.WECHAT_DRAFT_CREATE_FAILED);
        }
        Runnable callGuard = beforeExternalCall == null ? () -> {
        } : beforeExternalCall;
        Runnable effectGuard = beforeExternalEffect == null ? callGuard : beforeExternalEffect;
        callGuard.run();
        String accessToken = accessTokenClient.accessToken(draftRequest.credentialContext(),
                draftRequest.appid(), draftRequest.secret(), false).getToken();
        InlineUploadResult inlineUpload = uploadAndRewriteInlineImages(accessToken, draftRequest.html(),
                draftRequest.inlineImages(), effectGuard);
        String thumbMediaId = draftRequest.thumbImagePath() == null ? ""
                : uploadImageMaterial(accessToken, draftRequest.thumbImagePath(), effectGuard);
        String mediaId = createArticleDraft(
                accessToken,
                valueOrEmpty(draftRequest.title()),
                inlineUpload.html(),
                valueOrEmpty(draftRequest.digest()),
                thumbMediaId,
                valueOrEmpty(draftRequest.author()), effectGuard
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
        return createNewspicDraft(draftRequest, () -> {
        });
    }

    @Override
    public WechatDraftCreationResult createNewspicDraft(WechatNewspicDraftRequest draftRequest,
            Runnable beforeExternalCall) throws IOException, InterruptedException {
        return createNewspicDraft(draftRequest, beforeExternalCall, beforeExternalCall);
    }

    @Override
    public WechatDraftCreationResult createNewspicDraft(WechatNewspicDraftRequest draftRequest,
            Runnable beforeExternalCall, Runnable beforeExternalEffect) throws IOException, InterruptedException {
        if (draftRequest == null) {
            throw new BusinessException(Code.WECHAT_DRAFT_CREATE_FAILED);
        }
        Runnable callGuard = beforeExternalCall == null ? () -> {
        } : beforeExternalCall;
        Runnable effectGuard = beforeExternalEffect == null ? callGuard : beforeExternalEffect;
        callGuard.run();
        String accessToken = accessTokenClient.accessToken(draftRequest.credentialContext(),
                draftRequest.appid(), draftRequest.secret(), false).getToken();
        List<String> mediaIds = draftRequest.imagePaths() == null
                ? List.of()
                : draftRequest.imagePaths().stream()
                .map(path -> uploadImageMaterialUnchecked(accessToken, path, effectGuard)).toList();
        return createImageDraft(
                accessToken,
                valueOrEmpty(draftRequest.title()),
                mediaIds,
                valueOrEmpty(draftRequest.content()), effectGuard
        );
    }

    private InlineUploadResult uploadAndRewriteInlineImages(String accessToken, String html,
            List<WechatInlineImage> inlineImages, Runnable guard) throws IOException, InterruptedException {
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
            String uploadedUrl = uploadInlineImage(accessToken, inlineImage.imagePath(), guard);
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

    private String uploadImageMaterialUnchecked(String accessToken, Path imagePath, Runnable guard) {
        try {
            return uploadImageMaterial(accessToken, imagePath, guard);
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

    private JsonNode postJson(String url, JsonNode body) throws InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(120))
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(toJsonString(body), StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response;
        try {
            response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException exception) {
            // 请求地址包含 Token，底层网络异常不得进入发布尝试或 Job 的错误详情。
            throw new BusinessException(Code.WECHAT_DRAFT_CREATE_FAILED);
        }
        JsonNode data = parseJsonObject(response.body());
        int errcode = intField(data, "errcode");
        if (errcode != 0) {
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
        HttpResponse<String> response;
        try {
            response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException exception) {
            throw new BusinessException(Code.WECHAT_IMAGE_UPLOAD_FAILED);
        }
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

}
