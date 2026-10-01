package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountPublishCredentialDTO;
import com.pip.studio.module.external.account.model.dto.PlatformCredentialContextDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.content.model.dto.ArticlePublishSnapshotDTO;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatArticleDraftRequest;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatDraftCreationResult;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatInlineImage;
import com.pip.studio.module.external.publish.wechat.client.PublishClient;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.material.model.dto.ThemeConfigSnapshot;
import com.pip.studio.module.material.service.MediaReferenceService;
import com.pip.studio.module.material.service.TemplateAssetResourceService;
import com.pip.studio.module.publish.entity.TbPublishAttempt;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 公众号文章草稿执行服务。
 */
@Service
@RequiredArgsConstructor
public class WechatDraftExecutionService {

    /** 旧文章草稿的稳定微信场景身份。 */
    private static final String ARTICLE_SCENE_KEY = "wechat_mp.article.draft";
    private static final Pattern HTML_SCRIPT_STYLE_PATTERN = Pattern.compile("(?is)<(script|style)[^>]*>.*?</\\1>");
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("(?is)<[^>]+>");
    private static final Pattern BODY_PATTERN = Pattern.compile("(?is)<body[^>]*>(.*?)</body>");
    private static final Pattern IMAGE_TAG_PATTERN = Pattern.compile("(?is)<img\\b[^>]*\\bsrc\\s*=\\s*([\"'])(.*?)\\1[^>]*>");
    private static final Pattern PREVIEW_ATTRIBUTE_PATTERN = Pattern.compile("(?is)\\s+data-preview-[\\w:-]+(?:\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>/]+))?");
    private static final Pattern TEMPLATE_CONTAINER_BLOCK_PATTERN = Pattern.compile("(?ims)^\\s*:::\\s*(lead|summary|quote|compare|cards|cta|dialogue|timeline|callout)([^\\n]*)\\n(.*?)^\\s*:::\\s*$");
    private static final Pattern TEMPLATE_CONTAINER_OPEN_PATTERN = Pattern.compile("(?im)^\\s*:::\\s*(lead|summary|quote|compare|cards|cta|dialogue|timeline|callout)([^\\n]*)$");
    private static final Pattern FAILED_INLINE_STATUS_PATTERN = Pattern.compile("(?is)data-image-status\\s*=\\s*([\"'])(failed|error|partial_failed)\\1|配图生成失败|All providers failed|Last error|non-JSON|status=\\d+|OpenAI returned|<empty response>|content-type=");
    private static final List<String> HTML_TEMPLATE_KINDS = List.of("html_template", "learned_html_template", "markdown_template");
    private static final String DEFAULT_THEME_NAME = "professional-clean";

    private final ContentService contentApplicationService;
    private final UserService userApplicationService;
    private final PlatformAccountService platformAccountService;
    private final PublishService publishApplicationService;
    private final LegacyPublishDistributionGuardService legacyDistributionGuard;
    private final PublishClient publishClient;
    private final MediaReferenceService mediaReferenceApplicationService;
    private final TemplateAssetResourceService templateAssetResourceService;

    /**
     * 执行微信文章草稿 Job，并记录 PublishAttempt。
     *
     * @param task 已认领任务快照
     * @return 执行结果
     * @throws IOException          请求或文件读取失败时抛出
     * @throws InterruptedException 请求被中断时抛出
     */
    public WechatDraftPublishResult executeJobDraft(JobRefDTO task) throws IOException, InterruptedException {
        if (task == null || task.getWorkspaceId() == null || task.getUserId() == null || task.getAccountId() == null) {
            throw new BusinessException(Code.ARTICLE_PUBLISH_PARAM_INVALID);
        }
        publishApplicationService.requireSubmissionPermission(task.getWorkspaceId(), task.getUserId());
        JsonNode input = PublishPayloads.parseJsonNode(task == null ? null : task.inputJson());
        Long articleId = longValue(input.get("article_id"));
        Long platformAccountId = longValue(input.get("platformAccountId"));
        if (platformAccountId != null && !platformAccountId.equals(task.getAccountId())) {
            throw new BusinessException(Code.ARTICLE_PUBLISH_PARAM_INVALID);
        }
        platformAccountId = task.getAccountId();
        ArticlePublishSnapshotDTO article = contentApplicationService.findArticlePublishSnapshot(articleId);
        if (article == null || !task.getWorkspaceId().equals(article.workspaceId())) {
            throw new BusinessException(Code.ARTICLE_NOT_FOUND);
        }
        Long publishPackageId = longText(firstNotBlank(text(input, "publishPackageId"), text(input, "publish_package_id")));
        legacyDistributionGuard.requireLegacyExecutionAllowed(task, publishPackageId,
                PublishService.PACKAGE_TYPE_WECHAT_ARTICLE_DRAFT);
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(task.getWorkspaceId()).operatorUserId(task.getUserId()).build();
        PlatformAccountPublishCredentialDTO credential = platformAccountService
                .wechatPublishCredentialForContext(context, platformAccountId);
        WechatDraftPublishResult result = publishArticleSnapshot(article, text(input, "cover_path"), credential,
                task, publishPackageId);
        if (publishPackageId != null) {
            result = result.withPublishPackageId(publishPackageId);
        }
        if (result.externalEffectUnknown()) {
            return result;
        }
        TbPublishAttempt attempt = recordPublishAttempt(task, articleId, platformAccountId, publishPackageId, result.success(), result.message(), result.output());
        if (attempt != null && attempt.getId() != null) {
            result = result.withPublishAttemptId(attempt.getId());
        } else if (result.success()) {
            String message = "微信已返回草稿 ID，但本地发布回执未完整保存；请核对原草稿，禁止重发。";
            return new WechatDraftPublishResult(false, true, message, result.output().withError(message));
        }
        return result;
    }

    /**
     * 记录微信文章草稿 Job 异常失败。
     *
     * @param task 已认领任务快照
     * @param ex   失败异常
     * @return 失败结果
     */
    public WechatDraftPublishResult recordJobFailure(JobRefDTO task, Exception ex) {
        JsonNode input = PublishPayloads.parseJsonNode(task == null ? null : task.inputJson());
        Long articleId = longValue(input.get("article_id"));
        Long platformAccountId = task == null ? null : task.getAccountId();
        Long publishPackageId = longText(firstNotBlank(text(input, "publishPackageId"), text(input, "publish_package_id")));
        String message = "发布失败：" + (ex == null ? "" : ex.getMessage());
        WechatDraftPublishOutput output = WechatDraftPublishOutput.article(articleId)
                .withPublishPackageId(publishPackageId)
                .withError(message);
        TbPublishAttempt attempt = recordPublishAttempt(task, articleId, platformAccountId, publishPackageId, false, message, output);
        if (attempt != null && attempt.getId() != null) {
            output = output.withPublishAttemptId(attempt.getId());
        }
        return new WechatDraftPublishResult(false, message, output);
    }

    private WechatDraftPublishResult publishArticleSnapshot(ArticlePublishSnapshotDTO article, String coverPath,
            PlatformAccountPublishCredentialDTO credential, JobRefDTO task, Long publishPackageId)
            throws IOException, InterruptedException {
        Long articleId = article.articleId();
        PublishHtml articleHtml = resolveArticlePublishHtml(article);
        String rawHtml = articleHtml.rawHtml();
        String publishHtml = articleHtml.publishHtml();
        for (String candidateHtml : List.of(rawHtml, publishHtml)) {
            String imageMessage = validateArticleImagesPublishable(candidateHtml);
            if (!imageMessage.isBlank()) {
                return publishFailed(articleId, imageMessage);
            }
        }
        String digest = wechatSafeDigestFromHtml(publishHtml.isBlank() ? rawHtml : publishHtml);
        article = contentApplicationService.markArticleReadyToPublish(article.articleId(), rawHtml, digest, coverPath);

        if (credential == null
                || PublishPayloads.valueOrEmpty(credential.getWechatAppId()).isBlank()
                || PublishPayloads.valueOrEmpty(credential.getWechatSecret()).isBlank()) {
            return publishFailed(articleId, "已生成可发布 HTML，但当前平台账号未配置 AppID/Secret，暂未推送到微信草稿箱。");
        }

        ArrayList<WechatInlineImage> inlineImages = collectWechatInlineImages(publishHtml);
        Path thumbImagePath = PublishPayloads.valueOrEmpty(coverPath).isBlank()
                ? null
                : mediaReferenceApplicationService.resolveMediaPath(coverPath);
        WechatDraftCreationResult draft = null;
        boolean dispatchStarted = false;
        try {
            platformAccountService.requireLegacyWechatSubmissionAllowed(ARTICLE_SCENE_KEY);
            legacyDistributionGuard.startLegacyDispatch(task, publishPackageId,
                    PublishService.PACKAGE_TYPE_WECHAT_ARTICLE_DRAFT);
            dispatchStarted = true;
            draft = publishClient.createArticleDraft(new WechatArticleDraftRequest(
                    credential.getWechatAppId(),
                    credential.getWechatSecret(),
                    PublishPayloads.valueOrEmpty(article.title()),
                    publishHtml,
                    digest,
                    thumbImagePath,
                    PublishPayloads.valueOrEmpty(credential.getWechatAuthor()),
                    inlineImages,
                    new PlatformCredentialContextDTO(credential.getWorkspaceId(), credential.getPlatformAccountId(),
                            credential.getIdentityVersion(), credential.getAuthVersion())
            ));
            if (draft == null || PublishPayloads.valueOrEmpty(draft.mediaId()).isBlank()) {
                return articlePublishUnknown(articleId, publishPackageId, draft);
            }
            contentApplicationService.markArticlePublished(article.articleId(), draft.mediaId());
        } catch (InterruptedException ex) {
            if (!dispatchStarted) {
                throw ex;
            }
            Thread.currentThread().interrupt();
            return articlePublishUnknown(articleId, publishPackageId, draft);
        } catch (IOException | RuntimeException ex) {
            if (!dispatchStarted) {
                throw ex;
            }
            return articlePublishUnknown(articleId, publishPackageId, draft);
        } finally {
            try {
                deleteTemporaryObjectFiles(inlineImages);
                mediaReferenceApplicationService.deleteTemporaryObjectFile(thumbImagePath);
            } catch (RuntimeException ignored) {
                // 临时文件清理不改变已发生的微信调用和原回执状态。
            }
        }
        String mediaId = draft.mediaId();
        int inlineImageCount = draft.inlineImageCount();

        WechatDraftPublishOutput output = WechatDraftPublishOutput.article(articleId)
                .withMediaId(mediaId)
                .withInlineImageCount(inlineImageCount);
        String imageMessage = inlineImageCount > 0 ? "，正文图片 " + inlineImageCount + " 张" : "";
        return new WechatDraftPublishResult(true, "已推送到微信草稿箱，media_id: " + mediaId + imageMessage, output);
    }

    private WechatDraftPublishResult articlePublishUnknown(Long articleId, Long publishPackageId,
                                                            WechatDraftCreationResult draft) {
        String mediaId = draft == null ? "" : PublishPayloads.valueOrEmpty(draft.mediaId());
        String message = mediaId.isBlank()
                ? "微信草稿调用已开始，平台结果待核对；禁止自动重发。"
                : "微信已返回草稿 ID，但本地文章结果未完整保存；请核对原草稿，禁止重发。";
        WechatDraftPublishOutput output = WechatDraftPublishOutput.article(articleId)
                .withPublishPackageId(publishPackageId)
                .withMediaId(mediaId)
                .withInlineImageCount(draft == null ? null : draft.inlineImageCount())
                .withError(message);
        return new WechatDraftPublishResult(false, true, message, output);
    }

    private TbPublishAttempt recordPublishAttempt(JobRefDTO task, Long articleId, Long platformAccountId, Long publishPackageId, boolean success, String message, WechatDraftPublishOutput output) {
        try {
            if (task == null || task.getWorkspaceId() == null || task.getUserId() == null || platformAccountId == null) {
                return null;
            }
            ArticlePublishSnapshotDTO article = contentApplicationService.findArticlePublishSnapshot(articleId);
            if (article == null || !task.getWorkspaceId().equals(article.workspaceId())) {
                return null;
            }
            UserRefDTO user = userApplicationService.userRef(task.getUserId());
            PlatformAccountShellDTO platformAccount = platformAccountService.shellForContext(
                    WorkspaceRequestContext.builder().workspaceId(task.getWorkspaceId())
                            .operatorUserId(task.getUserId()).build(), platformAccountId);
            return publishApplicationService.recordArticleDraftAttempt(user, platformAccount, article, task, publishPackageId, success, message, wechatDraftOutputJson(output));
        } catch (Exception ignored) {
            // Publish 事实记录不能影响微信草稿 Job 的状态收敛。
            return null;
        }
    }

    private WechatDraftPublishResult publishFailed(Long articleId, String message) {
        return new WechatDraftPublishResult(false, message, WechatDraftPublishOutput.article(articleId));
    }

    private ObjectNode wechatDraftOutputJson(WechatDraftPublishOutput output) {
        WechatDraftPublishOutput source = output == null ? WechatDraftPublishOutput.empty() : output;
        ObjectNode payload = JsonNodeFactory.instance.objectNode();
        putIfPresent(payload, "article_id", source.articleId());
        putIfPresent(payload, "publishPackageId", source.publishPackageId());
        putIfPresent(payload, "publishAttemptId", source.publishAttemptId());
        putIfPresent(payload, "media_id", source.mediaId());
        putIfPresent(payload, "inline_image_count", source.inlineImageCount());
        putIfPresent(payload, "error", source.error());
        putIfPresent(payload, "commandId", source.commandId());
        return payload;
    }

    private void putIfPresent(ObjectNode payload, String key, Object value) {
        if (payload == null || value == null) {
            return;
        }
        if (value instanceof String text && text.isBlank()) {
            return;
        }
        if (value instanceof Long number) {
            payload.put(key, number);
        } else if (value instanceof Integer number) {
            payload.put(key, number);
        } else if (value instanceof Boolean bool) {
            payload.put(key, bool);
        } else {
            payload.put(key, String.valueOf(value));
        }
    }

    private PublishHtml resolveArticlePublishHtml(ArticlePublishSnapshotDTO article) {
        JsonNode sourcePayload = PublishPayloads.parseJsonNode(article.sourcePayloadJson());
        String contentFormat = resolveContentFormat(text(sourcePayload, "template_kind"), text(sourcePayload, "content_format"));
        String rawHtml = resolveRawHtml(article, contentFormat);
        String publishHtml = resolvePublishHtml(rawHtml, article, sourcePayload, contentFormat);
        return new PublishHtml(rawHtml, publishHtml);
    }

    private String resolveRawHtml(ArticlePublishSnapshotDTO article, String contentFormat) {
        String html = PublishPayloads.valueOrEmpty(article.htmlContent()).strip();
        if (!html.isBlank()) {
            return bodyInnerHtml(html);
        }
        String markdown = PublishPayloads.valueOrEmpty(article.markdownContent()).strip();
        if ("html".equals(contentFormat) && TEMPLATE_CONTAINER_OPEN_PATTERN.matcher(markdown).find()) {
            return templateContainersToSemanticHtml(markdown);
        }
        return markdownLikeToHtml(markdown);
    }

    private String resolvePublishHtml(String rawHtml, ArticlePublishSnapshotDTO article, JsonNode sourcePayload, String contentFormat) {
        String fragment = stripPublishPreviewAnnotations(bodyInnerHtml(rawHtml));
        String templateKind = text(sourcePayload, "template_kind").strip();
        if ("html".equals(contentFormat) || HTML_TEMPLATE_KINDS.contains(templateKind)) {
            String themeName = firstNotBlank(
                    article == null ? "" : article.themeName(),
                    text(sourcePayload, "theme_name"),
                    text(sourcePayload, "template_key"),
                    DEFAULT_THEME_NAME
            );
            return stylePublishHtmlFragment(fragment, themeName);
        }
        return fragment;
    }

    private String bodyInnerHtml(String html) {
        String text = PublishPayloads.valueOrEmpty(html);
        Matcher matcher = BODY_PATTERN.matcher(text);
        return matcher.find() ? matcher.group(1).strip() : text.strip();
    }

    private String stripPublishPreviewAnnotations(String html) {
        String value = PublishPayloads.valueOrEmpty(html);
        if (value.isBlank()) {
            return "";
        }
        String withoutScripts = HTML_SCRIPT_STYLE_PATTERN.matcher(value).replaceAll("");
        return PREVIEW_ATTRIBUTE_PATTERN.matcher(withoutScripts).replaceAll("").strip();
    }

    private String resolveContentFormat(Object templateKind, Object requestedFormat) {
        String requested = PublishPayloads.valueOrEmpty(requestedFormat).strip().toLowerCase(Locale.ROOT);
        if ("markdown".equals(requested) || "html".equals(requested)) {
            return requested;
        }
        String kind = PublishPayloads.valueOrEmpty(templateKind).strip().toLowerCase(Locale.ROOT);
        return HTML_TEMPLATE_KINDS.contains(kind) ? "html" : "markdown";
    }

    private String stylePublishHtmlFragment(String htmlFragment, String themeName) {
        String fragment = stripPublishPreviewAnnotations(htmlFragment);
        if (fragment.isBlank()) {
            return "";
        }
        ThemeStyle theme = loadThemeStyle(themeName);
        Document document = Jsoup.parseBodyFragment(fragment);
        document.outputSettings().prettyPrint(false);
        for (Element element : document.body().getAllElements()) {
            stripPreviewAttributes(element);
        }
        applyPublishStyles(document, theme);
        return document.body().html().strip();
    }

    private void stripPreviewAttributes(Element element) {
        List<String> names = new ArrayList<>(element.attributes().asList().stream().map(attribute -> attribute.getKey()).toList());
        for (String name : names) {
            if (name.startsWith("data-preview-")) {
                element.removeAttr(name);
            }
        }
    }

    private void applyPublishStyles(Document document, ThemeStyle theme) {
        for (Element element : document.select("p")) {
            ensureStyles(element, Map.of("font-size", "16px", "line-height", "1.8", "color", theme.text(), "margin", "12px 0"));
        }
        for (Element element : document.select("h1")) {
            ensureStyles(element, Map.of("font-size", "26px", "font-weight", "700", "line-height", "1.4", "color", "#1a1a1a", "margin", "32px 0 16px 0", "padding-bottom", "12px", "border-bottom", "2px solid " + theme.primary()));
        }
        for (Element element : document.select("h2")) {
            ensureStyles(element, Map.of("font-size", "22px", "font-weight", "700", "line-height", "1.4", "color", "#1a1a1a", "margin", "28px 0 14px 0", "padding", "8px 0 8px 12px", "border-left", "4px solid " + theme.primary(), "border-bottom", "1px solid " + theme.border()));
        }
        for (Element element : document.select("h3")) {
            ensureStyles(element, Map.of("font-size", "18px", "font-weight", "600", "line-height", "1.4", "color", theme.text(), "margin", "24px 0 12px 0"));
        }
        for (Element element : document.select("h4")) {
            ensureStyles(element, Map.of("font-size", "16px", "font-weight", "600", "line-height", "1.4", "color", theme.text(), "margin", "20px 0 10px 0"));
        }
        for (Element element : document.select("strong,b")) {
            ensureStyles(element, Map.of("font-weight", "700", "color", "#1a1a1a"));
        }
        for (Element element : document.select("blockquote")) {
            ensureStyles(element, Map.of("border-left", "4px solid " + theme.quoteBorder(), "background", theme.quoteBg(), "margin", "16px 0", "padding", "12px 16px", "border-radius", "0 8px 8px 0", "color", theme.text()));
        }
        for (Element element : document.select("ul,ol")) {
            ensureStyles(element, Map.of("padding-left", "24px", "margin", "12px 0"));
        }
        for (Element element : document.select("li")) {
            ensureStyles(element, Map.of("font-size", "16px", "line-height", "1.8", "color", theme.text(), "margin", "6px 0"));
        }
        for (Element element : document.select("table")) {
            ensureStyles(element, Map.of("width", "100%", "border-collapse", "collapse", "margin", "16px 0", "font-size", "15px"));
        }
        for (Element element : document.select("th")) {
            applyTableHeaderStyles(element, theme);
        }
        for (Element element : document.select("td")) {
            ensureStyles(element, Map.of("padding", "10px 12px", "border", "1px solid " + theme.border(), "color", theme.text()));
        }
        for (Element element : document.select("img")) {
            ensureStyles(element, Map.of("max-width", "100%", "height", "auto", "display", "block", "margin", "16px auto"));
        }
        for (Element element : document.select("section[data-template-block=lead], section[data-template-block=summary], section[data-template-block=cards], section[data-template-block=cta]")) {
            ensureTemplateBlockStyle(element, theme);
        }
    }

    private void ensureTemplateBlockStyle(Element element, ThemeStyle theme) {
        String block = PublishPayloads.valueOrEmpty(element.attr("data-template-block"));
        if ("lead".equals(block)) {
            ensureStyles(element, Map.of("margin", "16px 0", "padding", "12px 14px", "background", theme.quoteBg(), "border-left", "4px solid " + theme.primary()));
        } else if ("summary".equals(block) || "cards".equals(block)) {
            ensureStyles(element, Map.of("margin", "16px 0", "padding", "12px 14px", "border", "1px solid " + theme.border(), "border-radius", "8px"));
        } else if ("cta".equals(block)) {
            ensureStyles(element, Map.of("margin", "20px 0", "padding", "14px 16px", "background", theme.quoteBg(), "border-radius", "8px"));
        }
    }

    private void ensureStyles(Element element, Map<String, String> styles) {
        String style = PublishPayloads.valueOrEmpty(element.attr("style"));
        for (Map.Entry<String, String> entry : styles.entrySet()) {
            style = ensureStyle(style, entry.getKey(), entry.getValue());
        }
        if (!style.isBlank()) {
            element.attr("style", style);
        }
    }

    private String ensureStyle(String style, String property, String value) {
        String current = PublishPayloads.valueOrEmpty(style).strip();
        if (Pattern.compile("(?i)(^|;)\\s*" + Pattern.quote(property) + "\\s*:").matcher(current).find()) {
            return current;
        }
        String suffix = property + ": " + value;
        if (current.isBlank()) {
            return suffix;
        }
        return current.endsWith(";") ? current + " " + suffix : current + "; " + suffix;
    }

    private void applyTableHeaderStyles(Element element, ThemeStyle theme) {
        String manualHeaderBg = firstNotBlank(element.attr("data-header-bg"), element.attr("data-cell-bg"));
        if (!manualHeaderBg.isBlank()) {
            ensureStyles(element, Map.of("background", manualHeaderBg, "background-color", manualHeaderBg, "background-image", "none", "color", preferredTextColorForBackground(manualHeaderBg), "font-weight", "600", "padding", "10px 14px", "text-align", "left", "border", "1px solid " + theme.border()));
            return;
        }
        ensureStyles(element, Map.of("background", "linear-gradient(135deg, " + theme.primary() + " 0%, " + theme.secondary() + " 100%)", "color", "#ffffff", "font-weight", "600", "padding", "10px 14px", "text-align", "left", "border", "1px solid " + theme.border()));
    }

    private String preferredTextColorForBackground(String background) {
        String value = PublishPayloads.valueOrEmpty(background).strip();
        Matcher matcher = Pattern.compile("^#?([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$").matcher(value);
        if (!matcher.find()) {
            return "#1f2d26";
        }
        String hex = matcher.group(1);
        if (hex.length() == 3) {
            hex = "" + hex.charAt(0) + hex.charAt(0) + hex.charAt(1) + hex.charAt(1) + hex.charAt(2) + hex.charAt(2);
        }
        int red = Integer.parseInt(hex.substring(0, 2), 16);
        int green = Integer.parseInt(hex.substring(2, 4), 16);
        int blue = Integer.parseInt(hex.substring(4, 6), 16);
        double brightness = red * 0.299 + green * 0.587 + blue * 0.114;
        return brightness >= 186 ? "#1f2d26" : "#ffffff";
    }

    private ThemeStyle loadThemeStyle(String themeName) {
        String safeName = fileStem(firstNotBlank(themeName, DEFAULT_THEME_NAME));
        ThemeConfigSnapshot theme = templateAssetResourceService == null
                ? ThemeConfigSnapshot.builder().present(false).build()
                : templateAssetResourceService.themeConfig(safeName);
        return new ThemeStyle(
                theme.colorValue("primary", "#2563eb"),
                theme.colorValue("secondary", theme.colorValue("primary", "#2563eb")),
                theme.colorValue("text", "#333333"),
                theme.colorValue("text_light", "#666666"),
                theme.colorValue("quote_border", theme.colorValue("primary", "#2563eb")),
                theme.colorValue("quote_bg", "#eff6ff"),
                "#e5e7eb"
        );
    }

    private String fileStem(String value) {
        String normalized = PublishPayloads.valueOrEmpty(value).strip();
        normalized = normalized.replaceAll("\\.(yaml|yml)$", "");
        normalized = normalized.replaceAll("[^A-Za-z0-9._-]", "");
        return normalized.isBlank() ? DEFAULT_THEME_NAME : normalized;
    }

    private String templateContainersToSemanticHtml(String markdownText) {
        String source = normalizeTemplateContainerMarkers(markdownText);
        if (!TEMPLATE_CONTAINER_OPEN_PATTERN.matcher(source).find()) {
            return PublishPayloads.valueOrEmpty(markdownText).strip();
        }
        String converted = TEMPLATE_CONTAINER_BLOCK_PATTERN.matcher(source).replaceAll(matchResult -> {
            String html = semanticContainerHtml(matchResult.group(1), matchResult.group(2), matchResult.group(3));
            return html.isBlank() ? "\n\n" : "\n\n" + html + "\n\n";
        });
        converted = converted.replaceAll("(?m)^\\s*:::\\s*(?:[a-zA-Z][\\w-]*)?[^\\n]*$", "");
        return markdownLikeToHtml(converted);
    }

    private String semanticContainerHtml(String kind, String suffix, String content) {
        String block = PublishPayloads.valueOrEmpty(kind).toLowerCase(Locale.ROOT);
        String body = PublishPayloads.valueOrEmpty(content).strip();
        if (body.isBlank()) {
            return "";
        }
        if ("lead".equals(block)) {
            return "<section data-template-block=\"lead\">" + containerParagraphHtml(body) + "</section>";
        }
        if ("summary".equals(block)) {
            List<String> items = containerListLines(body);
            return items.isEmpty() ? "" : "<section data-template-block=\"summary\"><ul>" + listItemsHtml(items) + "</ul></section>";
        }
        if ("quote".equals(block)) {
            return "<blockquote data-template-block=\"quote\">" + containerParagraphHtml(body) + "</blockquote>";
        }
        if ("cards".equals(block)) {
            List<String> cards = new ArrayList<>();
            for (String line : containerListLines(body)) {
                String title = line;
                String cardBody = line;
                if (line.contains("::")) {
                    String[] parts = line.split("::", 2);
                    title = parts[0].strip();
                    cardBody = parts[1].strip();
                }
                String titleHtml = title.isBlank() ? "" : "<h3>" + inlineMarkdownToHtml(title) + "</h3>";
                String bodyHtml = cardBody.isBlank() ? "" : "<p>" + inlineMarkdownToHtml(cardBody) + "</p>";
                if (!titleHtml.isBlank() || !bodyHtml.isBlank()) {
                    cards.add("<article>" + titleHtml + bodyHtml + "</article>");
                }
            }
            return cards.isEmpty() ? "" : "<section data-template-block=\"cards\">" + String.join("", cards) + "</section>";
        }
        if ("compare".equals(block)) {
            String table = compareContainerHtml(suffix, body);
            return table.isBlank() ? "<section data-template-block=\"compare\">" + containerParagraphHtml(body) + "</section>" : table;
        }
        if ("cta".equals(block)) {
            return "<section data-template-block=\"cta\">" + containerParagraphHtml(body) + "</section>";
        }
        return "<section data-template-block=\"" + escapeHtml(block) + "\">" + containerParagraphHtml(body) + "</section>";
    }

    private String markdownLikeToHtml(String value) {
        String text = PublishPayloads.valueOrEmpty(value).strip();
        if (text.isBlank()) {
            return "";
        }
        StringBuilder html = new StringBuilder();
        for (String block : text.split("\\n\\s*\\n+")) {
            String current = block.strip();
            if (current.isBlank()) {
                continue;
            }
            if (current.matches("(?is)^<(p|section|article|div|h[1-6]|blockquote|table|ul|ol|li|figure|img)\\b.*")) {
                html.append(current);
                continue;
            }
            Matcher heading = Pattern.compile("(?s)^(#{1,6})\\s+(.+)$").matcher(current);
            if (heading.find()) {
                int level = Math.min(6, heading.group(1).length());
                html.append("<h").append(level).append(">").append(inlineMarkdownToHtml(heading.group(2).strip())).append("</h").append(level).append(">");
            } else if (isMarkdownListBlock(current)) {
                html.append("<ul>").append(listItemsHtml(containerListLines(current))).append("</ul>");
            } else if (current.lines().allMatch(line -> line.strip().startsWith(">"))) {
                String quote = current.replaceAll("(?m)^\\s*>\\s?", "").strip();
                html.append("<blockquote>").append(containerParagraphHtml(quote)).append("</blockquote>");
            } else {
                html.append("<p>").append(inlineMarkdownToHtml(current).replace("\n", "<br/>")).append("</p>");
            }
        }
        return html.toString().strip();
    }

    private boolean isMarkdownListBlock(String value) {
        List<String> lines = PublishPayloads.valueOrEmpty(value).lines()
                .map(String::strip)
                .filter(line -> !line.isBlank())
                .toList();
        return !lines.isEmpty() && lines.stream().allMatch(line -> line.matches("^(?:[-*+]\\s+|\\d+[.)]\\s+).+"));
    }

    private String containerParagraphHtml(String content) {
        List<String> paragraphs = new ArrayList<>();
        for (String paragraph : PublishPayloads.valueOrEmpty(content).strip().split("\\n\\s*\\n+")) {
            String value = paragraph.strip();
            if (!value.isBlank()) {
                paragraphs.add("<p>" + inlineMarkdownToHtml(value).replace("\n", "<br/>") + "</p>");
            }
        }
        return String.join("", paragraphs);
    }

    private String listItemsHtml(List<String> items) {
        List<String> rows = new ArrayList<>();
        for (String item : items) {
            if (!item.isBlank()) {
                rows.add("<li>" + inlineMarkdownToHtml(item) + "</li>");
            }
        }
        return String.join("", rows);
    }

    private List<String> containerListLines(String content) {
        List<String> lines = new ArrayList<>();
        for (String rawLine : PublishPayloads.valueOrEmpty(content).split("\\R")) {
            String line = rawLine.strip();
            if (line.isBlank()) {
                continue;
            }
            line = line.replaceFirst("^(?:[-*+]\\s+|\\d+[.)]\\s+)", "").strip();
            if (!line.isBlank()) {
                lines.add(line);
            }
        }
        return lines;
    }

    private String compareContainerHtml(String suffix, String body) {
        List<String> rawLines = new ArrayList<>();
        for (String line : PublishPayloads.valueOrEmpty(body).split("\\R")) {
            if (!line.strip().isBlank()) {
                rawLines.add(line.strip());
            }
        }
        String header = PublishPayloads.valueOrEmpty(suffix).strip();
        if (header.isBlank() && !rawLines.isEmpty() && rawLines.getFirst().contains("|")) {
            header = rawLines.removeFirst();
        }
        String leftLabel = "左侧";
        String rightLabel = "右侧";
        if (header.contains("|")) {
            String[] parts = header.split("\\|", 2);
            leftLabel = parts[0].strip().isBlank() ? leftLabel : parts[0].strip();
            rightLabel = parts[1].strip().isBlank() ? rightLabel : parts[1].strip();
        }
        List<String> rows = new ArrayList<>();
        for (String line : rawLines) {
            if (line.contains("|")) {
                String[] parts = line.split("\\|", 2);
                rows.add("<tr><td>" + inlineMarkdownToHtml(parts[0].strip()) + "</td><td>" + inlineMarkdownToHtml(parts[1].strip()) + "</td></tr>");
            }
        }
        if (rows.isEmpty()) {
            return "";
        }
        return "<table data-template-block=\"compare\"><thead><tr><th>" + inlineMarkdownToHtml(leftLabel) + "</th><th>" + inlineMarkdownToHtml(rightLabel) + "</th></tr></thead><tbody>" + String.join("", rows) + "</tbody></table>";
    }

    private String inlineMarkdownToHtml(String value) {
        String escaped = escapeHtml(value);
        escaped = Pattern.compile("\\*\\*([^*]+)\\*\\*").matcher(escaped).replaceAll(matchResult -> "<strong>" + matchResult.group(1).strip() + "</strong>");
        return Pattern.compile("`([^`]+)`").matcher(escaped).replaceAll(matchResult -> "<code>" + matchResult.group(1).strip() + "</code>");
    }

    private String normalizeTemplateContainerMarkers(String text) {
        String value = PublishPayloads.valueOrEmpty(text);
        value = TEMPLATE_CONTAINER_OPEN_PATTERN.matcher(value).replaceAll(matchResult -> ":::" + matchResult.group(1).toLowerCase(Locale.ROOT) + (matchResult.group(2) == null ? "" : matchResult.group(2)));
        return value.replaceAll("(?m)^\\s*:::\\s*$", ":::");
    }

    private String escapeHtml(Object value) {
        return HtmlUtils.htmlEscape(PublishPayloads.valueOrEmpty(value));
    }

    private String validateArticleImagesPublishable(String html) {
        String value = PublishPayloads.valueOrEmpty(html);
        int failedCount = 0;
        Matcher failedMatcher = FAILED_INLINE_STATUS_PATTERN.matcher(value);
        while (failedMatcher.find()) {
            failedCount++;
        }
        int pendingCount = 0;
        Matcher slotMatcher = Pattern.compile("(?is)data-ai-inline-image-slot\\s*=").matcher(value);
        while (slotMatcher.find()) {
            pendingCount++;
        }
        if (failedCount > 0) {
            return "正文里有 " + failedCount + " 张配图生成失败，请先重新生成或上传替换后再发送到公众号。";
        }
        if (pendingCount > 0) {
            return "正文里还有 " + pendingCount + " 张配图没有生成完成，请等图片生成完成后再发送到公众号。";
        }
        return "";
    }

    private ArrayList<WechatInlineImage> collectWechatInlineImages(String html) {
        String value = PublishPayloads.valueOrEmpty(html);
        Matcher matcher = IMAGE_TAG_PATTERN.matcher(value);
        ArrayList<WechatInlineImage> images = new ArrayList<>();
        while (matcher.find()) {
            String src = PublishPayloads.valueOrEmpty(matcher.group(2));
            if (isPublishableMediaUrl(src)) {
                images.add(new WechatInlineImage(src, mediaReferenceApplicationService.resolveMediaPath(src)));
            }
        }
        return images;
    }

    private boolean isPublishableMediaUrl(String value) {
        return mediaReferenceApplicationService.isManagedMediaReference(value);
    }

    private String wechatSafeDigestFromHtml(String html) {
        String text = HTML_SCRIPT_STYLE_PATTERN.matcher(PublishPayloads.valueOrEmpty(html)).replaceAll(" ");
        text = HTML_TAG_PATTERN.matcher(text).replaceAll(" ");
        text = HtmlUtils.htmlUnescape(text).replaceAll("\\s+", " ").strip();
        return wechatSafeDigestText(text, 120);
    }

    private String wechatSafeDigestText(String value, int maxBytes) {
        String text = PublishPayloads.valueOrEmpty(value).replaceAll("\\s+", " ").strip();
        if (text.isBlank()) {
            return "";
        }
        if (text.getBytes(StandardCharsets.UTF_8).length <= maxBytes) {
            return text;
        }
        String ellipsis = "...";
        int targetBytes = Math.max(0, maxBytes - ellipsis.getBytes(StandardCharsets.UTF_8).length);
        StringBuilder builder = new StringBuilder();
        int usedBytes = 0;
        for (int offset = 0; offset < text.length(); ) {
            int codePoint = text.codePointAt(offset);
            String character = new String(Character.toChars(codePoint));
            int nextBytes = character.getBytes(StandardCharsets.UTF_8).length;
            if (usedBytes + nextBytes > targetBytes) {
                break;
            }
            builder.append(character);
            usedBytes += nextBytes;
            offset += Character.charCount(codePoint);
        }
        return builder.toString().stripTrailing() + ellipsis;
    }

    private void deleteTemporaryObjectFiles(List<WechatInlineImage> inlineImages) {
        if (inlineImages == null || inlineImages.isEmpty()) {
            return;
        }
        for (WechatInlineImage inlineImage : inlineImages) {
            mediaReferenceApplicationService.deleteTemporaryObjectFile(inlineImage == null ? null : inlineImage.imagePath());
        }
    }

    private Long longValue(JsonNode value) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            return null;
        }
        if (value.isNumber()) {
            return value.asLong();
        }
        try {
            String text = value.asText("").trim();
            return text.isBlank() ? null : Long.valueOf(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private Long longText(String value) {
        try {
            String text = PublishPayloads.text(value);
            return text.isBlank() ? null : Long.valueOf(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String text(JsonNode payload, String key) {
        return payload == null ? "" : text(payload.get(key));
    }

    private String text(JsonNode value) {
        return value == null || value.isMissingNode() || value.isNull() ? "" : value.asText("").trim();
    }

    private String firstNotBlank(Object... values) {
        for (Object value : values) {
            String text = PublishPayloads.valueOrEmpty(value).strip();
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    /**
     * 文章草稿发布结果。
     *
     * @param success 是否成功
     * @param message 结果消息
     * @param output  输出数据
     */
    public record WechatDraftPublishResult(boolean success, boolean externalEffectUnknown, String message,
                                           WechatDraftPublishOutput output) {
        public WechatDraftPublishResult(boolean success, String message, WechatDraftPublishOutput output) {
            this(success, false, message, output);
        }

        public WechatDraftPublishResult {
            output = output == null ? WechatDraftPublishOutput.empty() : output;
        }

        public WechatDraftPublishResult withPublishPackageId(Long publishPackageId) {
            return new WechatDraftPublishResult(success, externalEffectUnknown, message, output.withPublishPackageId(publishPackageId));
        }

        public WechatDraftPublishResult withPublishAttemptId(Long publishAttemptId) {
            return new WechatDraftPublishResult(success, externalEffectUnknown, message, output.withPublishAttemptId(publishAttemptId));
        }

        public WechatDraftPublishResult withCommandId(Long commandId) {
            return new WechatDraftPublishResult(success, externalEffectUnknown, message, output.withCommandId(commandId));
        }
    }

    /**
     * 文章草稿发布输出快照。任务 output JSON 只在 Job 边界显式转换。
     *
     * @param articleId         文章 ID
     * @param publishPackageId  发布包 ID
     * @param publishAttemptId  发布尝试 ID
     * @param mediaId           微信 media_id
     * @param inlineImageCount  正文图片数量
     * @param error             错误消息
     * @param commandId         Command ID
     */
    public record WechatDraftPublishOutput(
            Long articleId,
            Long publishPackageId,
            Long publishAttemptId,
            String mediaId,
            Integer inlineImageCount,
            String error,
            Long commandId
    ) {
        public static WechatDraftPublishOutput empty() {
            return new WechatDraftPublishOutput(null, null, null, "", null, "", null);
        }

        public static WechatDraftPublishOutput article(Long articleId) {
            return new WechatDraftPublishOutput(articleId, null, null, "", null, "", null);
        }

        public WechatDraftPublishOutput withPublishPackageId(Long publishPackageId) {
            return new WechatDraftPublishOutput(articleId, publishPackageId, publishAttemptId, mediaId, inlineImageCount, error, commandId);
        }

        public WechatDraftPublishOutput withPublishAttemptId(Long publishAttemptId) {
            return new WechatDraftPublishOutput(articleId, publishPackageId, publishAttemptId, mediaId, inlineImageCount, error, commandId);
        }

        public WechatDraftPublishOutput withMediaId(String mediaId) {
            return new WechatDraftPublishOutput(articleId, publishPackageId, publishAttemptId, mediaId, inlineImageCount, error, commandId);
        }

        public WechatDraftPublishOutput withInlineImageCount(Integer inlineImageCount) {
            return new WechatDraftPublishOutput(articleId, publishPackageId, publishAttemptId, mediaId, inlineImageCount, error, commandId);
        }

        public WechatDraftPublishOutput withError(String error) {
            return new WechatDraftPublishOutput(articleId, publishPackageId, publishAttemptId, mediaId, inlineImageCount, error, commandId);
        }

        public WechatDraftPublishOutput withCommandId(Long commandId) {
            return new WechatDraftPublishOutput(articleId, publishPackageId, publishAttemptId, mediaId, inlineImageCount, error, commandId);
        }
    }

    private record PublishHtml(String rawHtml, String publishHtml) {
    }

    private record ThemeStyle(String primary, String secondary, String text, String textLight, String quoteBorder, String quoteBg, String border) {
    }
}
