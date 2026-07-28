package com.pip.studio.module.material.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.ai.service.ImageModelRuntimeService;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ArticleMediaContextDTO;
import com.pip.studio.module.content.model.form.ArticleInlineImageGenerateForm;
import com.pip.studio.module.content.model.vo.ArticleImageVO;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.material.model.dto.ArticleContentPlanSnapshot;
import com.pip.studio.module.material.model.dto.InlineImageGenerationResult;
import com.pip.studio.module.material.model.dto.InlineImageGenerationItem;
import com.pip.studio.module.content.service.ArticleEditorService;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.HtmlUtils;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 文章媒体服务，负责正文图片上传、生成和媒体读取适配。
 */
@Service
@RequiredArgsConstructor
public class ArticleMediaService {

    /**
     * 文章媒体动作 payload 转换器。
     */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * 普通媒体文件名时间格式。
     */
    private static final DateTimeFormatter FILE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    /**
     * 正文配图文件名时间格式。
     */
    private static final DateTimeFormatter INLINE_IMAGE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSSSSS");
    /**
     * 正文配图输出宽度。
     */
    private static final int INLINE_IMAGE_OUTPUT_WIDTH = 1536;
    /**
     * 正文配图输出高度。
     */
    private static final int INLINE_IMAGE_OUTPUT_HEIGHT = 864;
    /**
     * 封面输出宽度。
     */
    private static final int COVER_OUTPUT_WIDTH = 900;
    /**
     * 封面输出高度。
     */
    private static final int COVER_OUTPUT_HEIGHT = 383;
    /**
     * 摘要最大字节数。
     */
    private static final int DIGEST_MAX_BYTES = 120;
    /**
     * 文件名安全字符替换规则。
     */
    private static final Pattern SAFE_STEM_PATTERN = Pattern.compile("[^\\w\\u4e00-\\u9fff-]+");
    /**
     * HTML 中脚本和样式块匹配规则。
     */
    private static final Pattern HTML_SCRIPT_STYLE_PATTERN = Pattern.compile("(?is)<(script|style)[^>]*>.*?</\\1>");
    /**
     * HTML 标签清理匹配规则。
     */
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("(?is)<[^>]+>");
    /**
     * HTML 小标题匹配规则。
     */
    private static final Pattern HTML_HEADING_PATTERN = Pattern.compile("(?is)<h[2-4]\\b[^>]*>(.*?)</h[2-4]>");
    /**
     * HTML 文本块匹配规则。
     */
    private static final Pattern HTML_TEXT_BLOCK_PATTERN = Pattern.compile("(?is)<(h[1-6]|p|blockquote|li|td)\\b[^>]*>.*?</\\1>");
    /**
     * HTML 相邻上下文节点匹配规则。
     */
    private static final Pattern HTML_NEARBY_NODE_PATTERN = Pattern.compile("(?is)<(h[1-6]|p|div|section|span|li|figcaption|figure)\\b([^>]*)>(.*?)</\\1>");
    /**
     * HTML 顶层节点清理匹配规则。
     */
    private static final Pattern HTML_TOP_LEVEL_CLEANUP_PATTERN = Pattern.compile("(?is)<(p|div|section|span|li)\\b([^>]*)>(.*?)</\\1>");
    /**
     * HTML 中需要保护的媒体节点匹配规则。
     */
    private static final Pattern HTML_PROTECTED_MEDIA_PATTERN = Pattern.compile("(?is)<(?:img|svg|table|blockquote|ul|ol)\\b");
    /**
     * 正文配图占位文本泄露匹配规则。
     */
    private static final Pattern INLINE_IMAGE_LEAK_TEXT_PATTERN = Pattern.compile("(?is)^\\s*(?:[\\[【]\\s*)?(?:正文\\s*)?(?:(?:插图|配图|图片|image)?\\s*(img[_-]?\\d+)|图片\\s*(\\d+))(?:\\s*(?:placeholder|image[_\\s-]*slot|图片槽位|配图槽位|占位符))?\\s*[：:]\\s*\\S");
    /**
     * 图注中应剔除的提示词细节匹配规则。
     */
    private static final Pattern IMAGE_CAPTION_PROMPT_DETAIL_PATTERN = Pattern.compile("(?is)(?:\\b\\d+\\s*[:：]\\s*\\d+\\b|横版|竖版|尺寸|分辨率|风格|配色|色调|镜头|构图|光影|景深|背景|渐变|高清|超清|水印|二维码|不要文字|无文字|prompt|提示词|海报感|插画风|写实|3d|3D|矢量|像素)");
    /**
     * 图注占位词集合。
     */
    private static final Set<String> IMAGE_CAPTION_PLACEHOLDERS = Set.of("图", "图片", "配图", "插图", "图注", "正文配图", "正文插图", "图片说明");
    /**
     * 正文配图占位元素匹配规则。
     */
    private static final Pattern INLINE_IMAGE_SLOT_ELEMENT_PATTERN = Pattern.compile("(?is)<([a-z0-9]+)\\b(?=[^>]*data-ai-inline-image-slot\\s*=\\s*([\"'])1\\2)([^>]*)>(.*?)</\\1>");
    /**
     * 已生成正文配图元素匹配规则。
     */
    private static final Pattern GENERATED_INLINE_IMAGE_ELEMENT_PATTERN = Pattern.compile("(?is)<([a-z0-9]+)\\b(?=[^>]*data-generated-inline-image\\s*=\\s*([\"'])1\\2)([^>]*)>(.*?)</\\1>");
    /**
     * 已生成正文配图 figure 匹配规则。
     */
    private static final Pattern GENERATED_INLINE_FIGURE_PATTERN = Pattern.compile("(?is)<figure\\b(?=[^>]*data-generated-inline-image\\s*=\\s*([\"'])1\\1)([^>]*)>(.*?)</figure>");
    /**
     * 图注匹配规则。
     */
    private static final Pattern FIGCAPTION_PATTERN = Pattern.compile("(?is)<figcaption\\b([^>]*)>(.*?)</figcaption>");
    /**
     * 正文配图相关元素起始标签匹配规则。
     */
    private static final Pattern INLINE_IMAGE_OPENING_TAG_PATTERN = Pattern.compile("(?is)<([a-z0-9]+)\\b(?=[^>]*data-(?:ai-inline-image-slot|generated-inline-image)\\s*=\\s*([\"'])1\\2)([^>]*)>");
    /**
     * 正文配图服务商错误文案匹配规则。
     */
    private static final Pattern INLINE_IMAGE_PROVIDER_ERROR_PATTERN = Pattern.compile("(?is)All providers failed|Last error|non-JSON|status=\\d+|OpenAI returned|<empty response>|content-type=");
    /**
     * 支持读取的图片文件后缀集合。
     */
    private static final Set<String> IMAGE_SUFFIXES = Set.of(".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp");

    private final PlatformAccountService platformAccountService;
    private final ImageModelRuntimeService imageModelRuntimeService;
    private final ArticleEditorService articleEditorService;
    private final ContentService contentApplicationService;
    private final UserService userApplicationService;
    private final WorkspaceService workspaceApplicationService;
    private final MediaStorageService mediaStorageService;
    private final ThreadPoolTaskExecutor mgrAsyncExecutor;

    /**
     * 上传正文图片并返回 typed VO。
     *
     * @param user      当前登录用户
     * @param articleId 文章 ID
     * @param image     图片文件
     * @return typed 动作响应
     */
    public ArticleMediaResult<ArticleImageVO> uploadInlineImage(UserRefDTO user, Long articleId, MultipartFile image) {
        return toImageResult(uploadInlineImageAction(user, articleId, image));
    }

    /**
     * 上传正文图片并返回 typed VO。
     *
     * @param userId    当前用户 ID
     * @param articleId 文章 ID
     * @param image     图片文件
     * @return typed 动作响应
     */
    public ArticleMediaResult<ArticleImageVO> uploadInlineImage(Long userId, Long articleId, MultipartFile image) {
        UserRefDTO user = requireUser(userId);
        return user == null
                ? toImageResult(failure(Code.USER_NOT_FOUND))
                : uploadInlineImage(user, articleId, image);
    }

    /**
     * 上传正文图片并返回正文编辑器所需的图片地址。
     *
     * @param user      当前登录用户
     * @param articleId 文章 ID
     * @param image     图片文件
     * @return 上传结果
     */
    private OperationResult uploadInlineImageAction(UserRefDTO user, Long articleId, MultipartFile image) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        if (resolved.article() == null) {
            return failure(resolved.code());
        }
        if (image == null || image.isEmpty()) {
            return failure(Code.FILE_UPLOAD_INVALID);
        }
        String suffix = normalizedImageSuffix(image);
        if (suffix.isBlank()) {
            return failure(Code.FILE_UPLOAD_INVALID);
        }
        try {
            StoredArticleMedia stored = storeUploadMedia(
                    user,
                    image,
                    "articleInlineUpload",
                    suffix,
                    MediaPayloads.blankDefault(image.getContentType(), "image/" + suffix.substring(1))
            );
            ObjectNode payload = objectNode();
            payload.put("ok", true);
            payload.put("url", stored.publicUrl());
            payload.put("name", MediaPayloads.blankDefault(image.getOriginalFilename(), stored.fileName()));
            return operationResult(payload);
        } catch (IOException ex) {
            return failure(Code.FILE_UPLOAD_INVALID);
        }
    }

    /**
     * 生成正文 AI 配图并返回正文编辑器所需的图片地址。
     *
     * @param user      当前登录用户
     * @param articleId 文章 ID
     * @param form      图片生成请求
     * @return typed 动作响应
     */
    public ArticleMediaResult<ArticleImageVO> generateInlineImage(UserRefDTO user, Long articleId, ArticleInlineImageGenerateForm form) {
        return toImageResult(generateInlineImageAction(user, articleId, inlineImageGenerateRequest(form)));
    }

    /**
     * 生成正文 AI 配图并返回正文编辑器所需的图片地址。
     *
     * @param userId    当前用户 ID
     * @param articleId 文章 ID
     * @param form      图片生成请求
     * @return typed 动作响应
     */
    public ArticleMediaResult<ArticleImageVO> generateInlineImage(Long userId, Long articleId, ArticleInlineImageGenerateForm form) {
        UserRefDTO user = requireUser(userId);
        return user == null
                ? toImageResult(failure(Code.USER_NOT_FOUND))
                : generateInlineImage(user, articleId, form);
    }

    /**
     * 生成正文 AI 配图并返回正文编辑器所需的图片地址。
     *
     * @param user      当前登录用户
     * @param articleId 文章 ID
     * @param request   图片生成请求
     * @return 图片生成结果
     */
    private OperationResult generateInlineImageAction(UserRefDTO user, Long articleId, InlineImageGenerateRequest request) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        if (resolved.article() == null) {
            return failure(resolved.code());
        }
        InlineImageGenerateRequest inlineRequest = request == null ? InlineImageGenerateRequest.empty() : request;
        String promptHint = MediaPayloads.text(inlineRequest.promptHint());
        if (promptHint.isBlank()) {
            return failure(Code.MEDIA_ASSET_INVALID);
        }
        if (!imageModelRuntimeService.ready(user)) {
            return failure(Code.IMAGE_MODEL_CONFIG_INVALID);
        }
        ArticleMediaContextDTO article = resolved.article();
        PlatformAccountShellDTO account = platformAccount(article.accountId(), user.userId());
        String prompt = inlineImagePrompt(article, account, promptHint);
        try {
            byte[] imageBytes = imageModelRuntimeService.generateArticleImage(user, prompt);
            StoredArticleMedia stored = storeGeneratedImage(user, articleId, imageBytes, "articleInlineGenerated");
            ObjectNode payload = objectNode();
            payload.put("ok", true);
            payload.put("url", stored.publicUrl());
            payload.put("name", stored.fileName());
            return operationResult(payload);
        } catch (IllegalStateException ex) {
            return failure(Code.IMAGE_MODEL_OUTPUT_INVALID);
        } catch (Exception ex) {
            return failure(Code.ARTICLE_INLINE_IMAGE_FAILED);
        }
    }

    /**
     * 为指定文章生成发布封面并回写封面路径。
     *
     * @param articleId     文章 ID
     * @param promptHint    封面补充要求
     * @param titleOverride 发布标题覆盖值
     * @return 封面图片保存路径
     * @throws IOException 图片写入失败时抛出
     */
    public String generateCoverForArticle(Long articleId, String promptHint, String titleOverride) throws IOException {
        ArticleMediaContextDTO article = contentApplicationService.requireArticleMediaContext(articleId);
        UserRefDTO user = article.userId() == null ? null : requireUser(article.userId());
        if (user == null || !imageModelRuntimeService.ready(user)) {
            throw new BusinessException(Code.IMAGE_MODEL_CONFIG_INVALID);
        }
        String effectiveTitle = MediaPayloads.valueOrEmpty(titleOverride).strip();
        if (effectiveTitle.isBlank()) {
            effectiveTitle = MediaPayloads.valueOrEmpty(article.title()).strip();
        }
        if (effectiveTitle.isBlank()) {
            throw new BusinessException(Code.ARTICLE_PUBLISH_PARAM_INVALID);
        }
        PlatformAccountShellDTO account = platformAccount(article.accountId(), article.userId());
        String prompt = coverPrompt(effectiveTitle, account, promptHint);
        byte[] imageBytes = imageModelRuntimeService.generateArticleCoverImage(user, prompt);
        StoredArticleMedia stored = storeGeneratedCover(user, articleId, imageBytes, "articleCoverGenerated");
        contentApplicationService.updateArticleCover(articleId, stored.storageKey());
        return stored.storageKey();
    }

    /**
     * 将媒体模块内容规划快照转换为正文配图内部协议。
     *
     * @param snapshot 内容规划快照
     * @return 内部配图协议 payload
     */
    private ObjectNode contentPlanPayload(ArticleContentPlanSnapshot snapshot) {
        ArticleContentPlanSnapshot safeSnapshot = snapshot == null ? ArticleContentPlanSnapshot.empty() : snapshot;
        ObjectNode payload = objectNode();
        ArrayNode sections = arrayNode();
        for (ArticleContentPlanSnapshot.Section section : safeSnapshot.sections()) {
            ObjectNode item = objectNode();
            item.put("plan_section_id", section.planSectionId());
            item.put("section_id", section.planSectionId());
            item.put("id", section.planSectionId());
            item.put("anchor_id", section.planSectionId());
            item.put("plan_section_index", section.planSectionIndex());
            item.put("heading", section.heading());
            item.put("title", section.title());
            item.put("evidence_anchor", section.evidenceAnchor());
            item.put("goal", section.goal());
            sections.add(item);
        }
        ObjectNode visualPlan = objectNode();
        ArrayNode images = arrayNode();
        for (ArticleContentPlanSnapshot.InlineImage image : safeSnapshot.inlineImages()) {
            ObjectNode item = objectNode();
            item.put("image_id", image.imageId());
            item.put("id", image.imageId());
            item.put("prompt", image.prompt());
            item.put("insert_after_section_index", image.insertAfterSectionIndex());
            item.put("insert_after_paragraph_index", image.insertAfterParagraphIndex());
            item.put("plan_section_id", image.planSectionId());
            item.put("section_id", image.planSectionId());
            item.put("anchor_id", image.planSectionId());
            item.put("caption", image.caption());
            item.put("alt", image.alt());
            item.put("section_heading", image.sectionHeading());
            item.put("heading", image.sectionHeading());
            item.put("section_anchor", image.sectionAnchor());
            item.put("evidence_anchor", image.sectionAnchor());
            images.add(item);
        }
        visualPlan.put("enabled", !images.isEmpty());
        visualPlan.put("count", images.size());
        visualPlan.put("images", images);
        payload.put("sections", sections);
        payload.put("visual_plan", visualPlan);
        return payload;
    }

    /**
     * 将正文配图内部协议转换为 typed 结果快照。
     *
     * @param payload     内部配图 payload
     * @param htmlContent 当前 HTML 正文
     * @return typed 结果快照
     */
    private InlineImageGenerationResult inlineImageGenerationResult(JsonNode payload, String htmlContent) {
        JsonNode source = payload == null || payload.isNull() ? objectNode() : payload;
        String payloadHtml = MediaPayloads.valueOrEmpty(source.get("html_content"));
        return new InlineImageGenerationResult(
                MediaPayloads.valueOrEmpty(source.get("status")),
                intAt(source, "planned"),
                intAt(source, "generated"),
                intAt(source, "failed"),
                inlineImageGenerationItems(arrayAt(source, "items")),
                MediaPayloads.valueOrEmpty(source.get("message")),
                payloadHtml.isBlank() ? MediaPayloads.valueOrEmpty(htmlContent) : payloadHtml
        );
    }

    /**
     * 转换正文配图结果项。
     *
     * @param items 内部结果项数组
     * @return typed 结果项
     */
    private List<InlineImageGenerationItem> inlineImageGenerationItems(ArrayNode items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        List<InlineImageGenerationItem> result = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            JsonNode item = items.get(i);
            if (item == null) {
                continue;
            }
            result.add(new InlineImageGenerationItem(
                    MediaPayloads.valueOrEmpty(item.get("image_id")),
                    MediaPayloads.valueOrEmpty(item.get("status")),
                    MediaPayloads.valueOrEmpty(item.get("url")),
                    MediaPayloads.valueOrEmpty(item.get("alt")),
                    MediaPayloads.valueOrEmpty(item.get("caption")),
                    MediaPayloads.valueOrEmpty(item.get("message"))
            ));
        }
        return result;
    }

    /**
     * 读取正文配图规划概览。
     *
     * @param contentPlan 内容规划快照
     * @return 配图规划概览
     */
    public InlineImageGenerationResult plannedInlineImagesOverview(ArticleContentPlanSnapshot contentPlan) {
        ObjectNode contentPlanPayload = contentPlanPayload(contentPlan);
        ArrayNode images = plannedInlineImages(contentPlanPayload);
        if (images.isEmpty()) {
            ObjectNode skipped = objectNode();
            skipped.put("status", "skipped");
            skipped.put("planned", 0);
            skipped.put("generated", 0);
            skipped.put("failed", 0);
            skipped.set("items", arrayNode());
            skipped.put("message", "未规划正文配图。");
            return inlineImageGenerationResult(skipped, "");
        }
        ObjectNode overview = objectNode();
        overview.put("status", "queued");
        overview.put("planned", images.size());
        overview.put("generated", 0);
        overview.put("failed", 0);
        overview.set("items", arrayNode());
        overview.put("message", "正文配图已进入后台生成，共 " + images.size() + " 张。");
        return inlineImageGenerationResult(overview, "");
    }

    /**
     * 按内容规划给 HTML 正文补充正文配图占位块。
     *
     * @param htmlContent 正文 HTML
     * @param contentPlan 内容规划快照
     * @return 补充占位块后的正文 HTML
     */
    public String applyInlineImagePlaceholders(String htmlContent, ArticleContentPlanSnapshot contentPlan) {
        ObjectNode contentPlanPayload = contentPlanPayload(contentPlan);
        ArrayNode images = plannedInlineImages(contentPlanPayload);
        if (images.isEmpty()) {
            return MediaPayloads.valueOrEmpty(htmlContent).strip();
        }
        return applyInlineImagePlaceholders(htmlContent, contentPlanPayload, images);
    }

    /**
     * 根据内容规划生成正文配图并回写文章 HTML。
     *
     * @param articleId    文章 ID
     * @param contentPlan  内容规划快照
     * @param progressSink 进度回调
     * @return 配图生成结果
     */
    public InlineImageGenerationResult generatePlannedInlineImagesForArticle(Long articleId, ArticleContentPlanSnapshot contentPlan, InlineImageProgressSink progressSink) {
        ObjectNode contentPlanPayload = contentPlanPayload(contentPlan);
        ArrayNode images = plannedInlineImages(contentPlanPayload);
        if (images.isEmpty()) {
            return plannedInlineImagesOverview(contentPlan);
        }
        ArticleMediaContextDTO article = contentApplicationService.findArticleMediaContext(articleId);
        if (article == null) {
            return inlineImageGenerationResult(inlineImagesFailed(images.size(), "文章不存在。"), "");
        }
        UserRefDTO user = article.userId() == null ? null : requireUser(article.userId());
        if (user == null || !imageModelRuntimeService.ready(user)) {
            return inlineImageGenerationResult(
                    failPlannedInlineImages(article, contentPlanPayload, images, "当前用户未配置图片 API Key", progressSink),
                    ""
            );
        }
        PlatformAccountShellDTO account = platformAccount(article.accountId(), article.userId());
        String htmlContent = applyInlineImagePlaceholders(MediaPayloads.valueOrEmpty(article.htmlContent()), contentPlanPayload, images);
        persistArticleHtml(article.articleId(), htmlContent);

        ObjectNode result = objectNode();
        result.put("status", "generating");
        result.put("planned", images.size());
        result.put("generated", 0);
        result.put("failed", 0);
        result.set("items", arrayNode());
        result.put("message", "正在生成正文配图");
        result.put("html_content", htmlContent);
        notifyInlineImageProgress(progressSink, htmlContent, result);

        String baseHtmlContent = htmlContent;
        CompletionService<InlineImageGenerationOutcome> completionService = new ExecutorCompletionService<>(mgrAsyncExecutor);
        int submitted = 0;
        for (int i = 0; i < images.size(); i++) {
            ObjectNode image = objectAt(images, i);
            completionService.submit(() -> generateOnePlannedInlineImage(articleId, article, account, user, contentPlanPayload, baseHtmlContent, image));
            submitted++;
        }
        for (int i = 0; i < submitted; i++) {
            InlineImageGenerationOutcome outcome = takeInlineImageGenerationOutcome(completionService);
            ObjectNode image = objectNode(outcome.image());
            ObjectNode item = objectNode(outcome.item());
            if ("completed".equals(textAt(item, "status"))) {
                htmlContent = replaceInlineImageSlotWithImage(htmlContent, image, textAt(item, "url"));
                appendInlineImageItem(result, item, true);
                result.put("message", "正文配图已生成");
            } else {
                htmlContent = markInlineImageSlotFailed(htmlContent, image, textAt(item, "message"));
                appendInlineImageItem(result, item, false);
                result.put("message", "部分正文配图生成失败");
            }
            result.put("html_content", htmlContent);
            persistArticleHtml(article.articleId(), htmlContent);
            notifyInlineImageProgress(progressSink, htmlContent, result);
        }

        int generated = intAt(result, "generated");
        int failed = intAt(result, "failed");
        String status = generated > 0 && failed == 0 ? "completed" : generated > 0 ? "partial_failed" : "failed";
        result.put("status", status);
        result.put("message", "completed".equals(status) ? "正文配图已生成" : "failed".equals(status) ? "正文配图生成失败" : "部分正文配图生成失败");
        return inlineImageGenerationResult(result, htmlContent);
    }

    /**
     * 生成单张规划正文配图。
     *
     * @param articleId       文章 ID
     * @param article         文章媒体上下文
     * @param account         当前公众号
     * @param user            当前用户
     * @param contentPlan     内容规划
     * @param baseHtmlContent 已插入全部占位符的正文 HTML
     * @param image           配图规划项
     * @return 单张配图生成结果
     */
    private InlineImageGenerationOutcome generateOnePlannedInlineImage(
            Long articleId,
            ArticleMediaContextDTO article,
            PlatformAccountShellDTO account,
            UserRefDTO user,
            ObjectNode contentPlan,
            String baseHtmlContent,
            ObjectNode image
    ) {
        try {
            String promptHint = contextualInlineImagePrompt(article, contentPlan, baseHtmlContent, image);
            byte[] imageBytes = imageModelRuntimeService.generateArticleImage(user, inlineImagePrompt(article, account, promptHint));
            StoredArticleMedia stored = storeGeneratedImage(user, articleId, imageBytes, "articleInlinePlanned");
            return new InlineImageGenerationOutcome(image, completedInlineImageItem(image, stored.publicUrl()));
        } catch (Exception ex) {
            String message = MediaPayloads.valueOrEmpty(ex.getMessage());
            return new InlineImageGenerationOutcome(image, failedInlineImageItem(image, message));
        }
    }

    /**
     * 读取已完成的正文配图任务结果。
     *
     * @param completionService 配图生成完成队列
     * @return 生成结果
     */
    private InlineImageGenerationOutcome takeInlineImageGenerationOutcome(CompletionService<InlineImageGenerationOutcome> completionService) {
        try {
            Future<InlineImageGenerationOutcome> future = completionService.take();
            return future.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessException(Code.ARTICLE_INLINE_IMAGE_FAILED, ex);
        } catch (ExecutionException ex) {
            throw new BusinessException(Code.ARTICLE_INLINE_IMAGE_FAILED, ex.getCause());
        }
    }

    /**
     * 生成正文配图失败结果。
     *
     * @param planned 计划图片数量
     * @param message 失败文案
     * @return 失败结果
     */
    private ObjectNode inlineImagesFailed(int planned, String message) {
        ObjectNode result = objectNode();
        result.put("status", "failed");
        result.put("planned", planned);
        result.put("generated", 0);
        result.put("failed", planned);
        result.set("items", arrayNode());
        result.put("message", MediaPayloads.blankDefault(message, "正文配图生成失败"));
        return result;
    }

    /**
     * 按规划把正文配图全部标记为失败并回写文章正文。
     *
     * @param article      文章媒体上下文
     * @param images       配图规划项
     * @param message      失败文案
     * @param progressSink 进度回调
     * @return 配图失败结果
     */
    private ObjectNode failPlannedInlineImages(ArticleMediaContextDTO article, ObjectNode contentPlan, ArrayNode images, String message, InlineImageProgressSink progressSink) {
        String failureMessage = MediaPayloads.blankDefault(message, "正文配图生成失败");
        String htmlContent = applyInlineImagePlaceholders(MediaPayloads.valueOrEmpty(article.htmlContent()), contentPlan, images);
        ObjectNode result = objectNode();
        result.put("status", "failed");
        result.put("planned", images.size());
        result.put("generated", 0);
        result.put("failed", 0);
        result.set("items", arrayNode());
        result.put("message", "正文配图生成失败");
        for (int i = 0; i < images.size(); i++) {
            ObjectNode image = objectAt(images, i);
            htmlContent = markInlineImageSlotFailed(htmlContent, image, failureMessage);
            appendInlineImageItem(result, failedInlineImageItem(image, failureMessage), false);
        }
        result.put("html_content", htmlContent);
        persistArticleHtml(article.articleId(), htmlContent);
        notifyInlineImageProgress(progressSink, htmlContent, result);
        return result;
    }

    /**
     * 读取有效的正文配图规划项。
     *
     * @param contentPlan 内容规划
     * @return 配图规划项
     */
    private ArrayNode plannedInlineImages(ObjectNode contentPlan) {
        ObjectNode visualPlan = objectAt(contentPlan, "visual_plan");
        if (visualPlan == null) {
            return arrayNode();
        }
        ArrayNode rawImages = arrayAt(visualPlan, "images");
        if (rawImages == null || rawImages.isEmpty()) {
            rawImages = arrayAt(visualPlan, "image_slots");
        }
        if (rawImages == null || rawImages.isEmpty()) {
            return arrayNode();
        }
        Boolean enabledFlag = boolValue(visualPlan.get("enabled"));
        if (Boolean.FALSE.equals(enabledFlag)) {
            return arrayNode();
        }
        int maxSection = Math.max(1, contentPlanSectionCount(contentPlan));
        ArrayNode images = arrayNode();
        for (int i = 0; i < rawImages.size(); i++) {
            ObjectNode normalized = normalizeInlineImage(objectAt(rawImages, i), i + 1, maxSection);
            if (normalized != null) {
                images.add(normalized);
            }
        }
        return images;
    }

    /**
     * 归一化单个正文配图规划项。
     *
     * @param image      原始规划项
     * @param index      默认序号
     * @param maxSection 最大主体小节序号
     * @return 归一化规划项
     */
    private ObjectNode normalizeInlineImage(ObjectNode image, int index, int maxSection) {
        if (image == null) {
            return null;
        }
        String prompt = firstNotBlank(image.get("prompt"), image.get("image_prompt"), image.get("generation_prompt"));
        if (prompt.isBlank()) {
            return null;
        }
        String imageId = safeImageId(firstNotBlank(image.get("image_id"), image.get("id"), "img_" + index), index);
        String caption = cleanImageCaption(firstNotBlank(image.get("caption"), image.get("image_caption"), image.get("figcaption")), 60);
        if (caption.isBlank()) {
            caption = captionFromPrompt(prompt, 60);
        }
        if (caption.isBlank()) {
            caption = cleanImageCaption(firstNotBlank(image.get("title"), image.get("role"), image.get("alt")), 60);
        }
        int sectionIndex = positiveInt(firstNotBlank(image.get("insert_after_section_index"), image.get("section_index"), image.get("after_section_index")), index);
        sectionIndex = Math.max(1, Math.min(sectionIndex, Math.max(1, maxSection)));
        ObjectNode result = objectNode();
        result.put("image_id", imageId);
        result.put("prompt", prompt);
        result.put("insert_after_section_index", sectionIndex);
        result.put("insert_after_paragraph_index", positiveInt(firstNotBlank(image.get("insert_after_paragraph_index"), image.get("after_paragraph_index"), image.get("paragraph_index")), 1));
        result.put("plan_section_id", safePlanAnchorId(firstNotBlank(image.get("plan_section_id"), image.get("section_id"), image.get("anchor_id"))));
        result.put("caption", clipText(caption, 60));
        result.put("alt", clipText(firstNotBlank(cleanImageCaption(image.get("alt"), 80), caption, "正文配图"), 80));
        result.put("section_heading", clipText(firstNotBlank(image.get("section_heading"), image.get("heading")), 80));
        result.put("section_anchor", clipText(firstNotBlank(image.get("section_anchor"), image.get("anchor"), image.get("evidence_anchor")), 260));
        return result;
    }

    /**
     * 给正文补充未生成的配图占位块。
     *
     * @param htmlContent 正文 HTML
     * @param images      配图规划项
     * @return 带占位块的正文 HTML
     */
    private String applyInlineImagePlaceholders(String htmlContent, ObjectNode contentPlan, ArrayNode images) {
        String result = removeLeakedInlineImagePlanNodes(MediaPayloads.valueOrEmpty(htmlContent).strip(), images);
        for (int i = 0; i < images.size(); i++) {
            ObjectNode image = objectAt(images, i);
            String imageId = MediaPayloads.valueOrEmpty(image.get("image_id"));
            if (imageId.isBlank()) {
                continue;
            }
            if (hasInlineImageNode(result, imageId)) {
                result = ensureInlineImageNodePlanAttrs(result, image);
                result = repositionExistingInlineImageNode(result, contentPlan, image);
                result = removeNearbyInlineImageCaptionLeaks(result, image);
                continue;
            }
            result = insertInlineImagePlaceholder(result, contentPlan, image, inlineImagePlaceholder(image));
            result = removeNearbyInlineImageCaptionLeaks(result, image);
        }
        return result;
    }

    /**
     * 清理模型误写成普通正文的配图规划文本。
     *
     * @param htmlContent 正文 HTML
     * @param images      配图规划项
     * @return 清理后的正文 HTML
     */
    private String removeLeakedInlineImagePlanNodes(String htmlContent, ArrayNode images) {
        return removeLeakedInlineImagePlanNodes(htmlContent, images == null ? null : plannedInlineImageIds(images));
    }

    /**
     * 清理正文中不依赖配图规划数组的配图规划泄露文本。
     *
     * @param htmlContent 正文 HTML
     * @return 清理后的正文 HTML
     */
    private String removeLeakedInlineImagePlanNodes(String htmlContent) {
        return removeLeakedInlineImagePlanNodes(htmlContent, (Set<String>) null);
    }

    /**
     * 按可选规划 ID 集合清理正文中的配图规划泄露文本。
     *
     * @param htmlContent 正文 HTML
     * @param plannedIds  允许匹配的配图 ID；为空时清理所有明显泄露项
     * @return 清理后的正文 HTML
     */
    private String removeLeakedInlineImagePlanNodes(String htmlContent, Set<String> plannedIds) {
        String html = MediaPayloads.valueOrEmpty(htmlContent);
        if (html.isBlank()) {
            return html;
        }
        Matcher matcher = HTML_TOP_LEVEL_CLEANUP_PATTERN.matcher(html);
        StringBuilder builder = new StringBuilder();
        while (matcher.find()) {
            String attrs = MediaPayloads.valueOrEmpty(matcher.group(2));
            String innerHtml = MediaPayloads.valueOrEmpty(matcher.group(3));
            String visibleText = htmlToText(innerHtml).replaceAll("\\s+", " ").strip();
            boolean protectedNode = Pattern.compile("(?is)data-(?:ai-inline-image-slot|generated-inline-image|image-id|plan-anchor-role)\\b").matcher(attrs).find()
                    || HTML_PROTECTED_MEDIA_PATTERN.matcher(innerHtml).find()
                    || Pattern.compile("(?is)<(?:p|div|section|article)\\b").matcher(innerHtml).find();
            if (!protectedNode && leakedInlineImagePlanText(visibleText, plannedIds)) {
                matcher.appendReplacement(builder, "");
                continue;
            }
            matcher.appendReplacement(builder, Matcher.quoteReplacement(matcher.group()));
        }
        matcher.appendTail(builder);
        return builder.toString();
    }

    /**
     * 读取规划中的配图 ID 集合。
     *
     * @param images 配图规划项
     * @return 配图 ID 集合
     */
    private Set<String> plannedInlineImageIds(ArrayNode images) {
        Set<String> ids = new java.util.LinkedHashSet<>();
        if (images == null) {
            return ids;
        }
        for (int i = 0; i < images.size(); i++) {
            ObjectNode image = objectAt(images, i);
            String imageId = MediaPayloads.valueOrEmpty(image == null ? "" : image.get("image_id"));
            if (!imageId.isBlank()) {
                ids.add(imageId);
                ids.add(imageId.replace("-", "_"));
            }
        }
        return ids;
    }

    /**
     * 判断文本是否是正文配图规划泄露内容。
     *
     * @param text       可见文本
     * @param plannedIds 规划配图 ID
     * @return 是泄露内容时返回 true
     */
    private boolean leakedInlineImagePlanText(String text, Set<String> plannedIds) {
        String normalized = MediaPayloads.valueOrEmpty(text).replaceAll("\\s+", " ").strip();
        if (normalized.isBlank()) {
            return false;
        }
        Matcher matcher = INLINE_IMAGE_LEAK_TEXT_PATTERN.matcher(normalized);
        if (!matcher.find()) {
            return false;
        }
        String number = MediaPayloads.valueOrEmpty(matcher.group(2));
        String imageId = MediaPayloads.valueOrEmpty(firstNotBlank(matcher.group(1), number.isBlank() ? "" : "img_" + number));
        return plannedIds == null || plannedIds.isEmpty() || plannedIds.contains(imageId) || plannedIds.contains(imageId.replace("-", "_"));
    }

    /**
     * 判断正文中是否已有指定配图节点。
     *
     * @param htmlContent 正文 HTML
     * @param imageId     配图 ID
     * @return 已存在时返回 true
     */
    private boolean hasInlineImageNode(String htmlContent, String imageId) {
        String safeId = MediaPayloads.valueOrEmpty(imageId);
        if (safeId.isBlank()) {
            return false;
        }
        return Pattern.compile("(?is)data-image-id\\s*=\\s*([\"'])" + Pattern.quote(safeId) + "\\1")
                .matcher(MediaPayloads.valueOrEmpty(htmlContent))
                .find();
    }

    /**
     * 将已存在的正文配图节点按规划位置重新放回正文。
     *
     * @param htmlContent 正文 HTML
     * @param contentPlan 内容规划
     * @param image       配图规划项
     * @return 重定位后的正文 HTML；无法定位时返回原正文
     */
    private String repositionExistingInlineImageNode(String htmlContent, ObjectNode contentPlan, ObjectNode image) {
        String html = MediaPayloads.valueOrEmpty(htmlContent);
        String imageId = MediaPayloads.valueOrEmpty(image == null ? "" : image.get("image_id"));
        if (html.isBlank() || imageId.isBlank()) {
            return html;
        }
        HtmlElementRange range = inlineImageElementRange(html, imageId);
        if (range == null) {
            return html;
        }
        String imageNode = html.substring(range.start(), range.end());
        String withoutImageNode = html.substring(0, range.start()) + html.substring(range.end());
        String inserted = insertInlineImagePlaceholder(withoutImageNode, contentPlan, image, imageNode);
        return inserted.equals(withoutImageNode) ? html : inserted;
    }

    /**
     * 查找指定正文配图节点的完整 HTML 范围。
     *
     * @param htmlContent 正文 HTML
     * @param imageId     配图 ID
     * @return 元素范围；不存在时返回 null
     */
    private HtmlElementRange inlineImageElementRange(String htmlContent, String imageId) {
        String html = MediaPayloads.valueOrEmpty(htmlContent);
        String safeId = MediaPayloads.valueOrEmpty(imageId);
        if (html.isBlank() || safeId.isBlank()) {
            return null;
        }
        Pattern tagPattern = Pattern.compile("(?is)<([a-z0-9]+)\\b(?=[^>]*data-image-id\\s*=\\s*([\"'])" + Pattern.quote(safeId) + "\\2)[^>]*>");
        Matcher matcher = tagPattern.matcher(html);
        if (!matcher.find()) {
            return null;
        }
        String tagName = MediaPayloads.valueOrEmpty(matcher.group(1)).toLowerCase(Locale.ROOT);
        String openingTag = matcher.group();
        int end = isVoidHtmlTag(tagName) || openingTag.endsWith("/>") ? matcher.end() : htmlElementEnd(html, matcher.start(), tagName);
        if (end < matcher.end()) {
            end = matcher.end();
        }
        String nodeHtml = html.substring(matcher.start(), Math.min(end, html.length()));
        String innerHtml = nodeHtml.length() > openingTag.length() ? nodeHtml.substring(openingTag.length(), Math.max(openingTag.length(), nodeHtml.length() - ("</" + tagName + ">").length())) : "";
        String visibleText = htmlToText(nodeHtml).replaceAll("\\s+", " ").strip();
        return new HtmlElementRange(tagName, openingTag, innerHtml, visibleText, matcher.start(), Math.min(end, html.length()));
    }

    /**
     * 判断 HTML 标签是否没有闭合标签。
     *
     * @param tagName 标签名
     * @return 无闭合标签时返回 true
     */
    private boolean isVoidHtmlTag(String tagName) {
        return Set.of("area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr")
                .contains(MediaPayloads.valueOrEmpty(tagName).toLowerCase(Locale.ROOT));
    }

    /**
     * 给已存在的正文配图节点补齐规划锚点属性。
     *
     * @param htmlContent 正文 HTML
     * @param image       配图规划项
     * @return 补齐后的正文 HTML
     */
    private String ensureInlineImageNodePlanAttrs(String htmlContent, ObjectNode image) {
        String imageId = MediaPayloads.valueOrEmpty(image == null ? "" : image.get("image_id"));
        if (imageId.isBlank()) {
            return htmlContent;
        }
        Pattern tagPattern = Pattern.compile("(?is)<([a-z0-9]+)\\b(?=[^>]*data-image-id\\s*=\\s*([\"'])" + Pattern.quote(imageId) + "\\2)[^>]*>");
        Matcher matcher = tagPattern.matcher(MediaPayloads.valueOrEmpty(htmlContent));
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            String tag = matcher.group();
            tag = upsertHtmlAttribute(tag, "data-template-block", "image");
            tag = upsertHtmlAttribute(tag, "data-ww-source", "template-asset");
            tag = upsertHtmlAttribute(tag, "data-plan-anchor-role", "image");
            String sectionId = safePlanAnchorId(firstNotBlank(
                    image.get("plan_section_id"),
                    image.get("section_id"),
                    image.get("anchor_id")
            ));
            int sectionIndex = positiveInt(firstNotBlank(image.get("insert_after_section_index"), image.get("section_index")), 0);
            if (!sectionId.isBlank()) {
                tag = upsertHtmlAttribute(tag, "data-plan-section-id", sectionId);
            }
            if (sectionIndex > 0) {
                tag = upsertHtmlAttribute(tag, "data-plan-section-index", String.valueOf(sectionIndex));
            }
            tag = upsertHtmlAttribute(tag, "data-plan-anchor-id", imagePlanAnchorId(imageId, sectionId, sectionIndex));
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(tag));
        }
        matcher.appendTail(buffer);
        return buffer.toString();
    }

    /**
     * 新增或替换 HTML 开始标签属性。
     *
     * @param openingTag 开始标签
     * @param name       属性名
     * @param value      属性值
     * @return 更新后的开始标签
     */
    private String upsertHtmlAttribute(String openingTag, String name, String value) {
        String tag = MediaPayloads.valueOrEmpty(openingTag);
        String attrName = MediaPayloads.valueOrEmpty(name);
        String attrValue = MediaPayloads.valueOrEmpty(value);
        if (tag.isBlank() || attrName.isBlank() || attrValue.isBlank()) {
            return tag;
        }
        String attr = attrName + "=\"" + htmlEscape(attrValue) + "\"";
        Pattern existing = Pattern.compile("(?is)\\s+" + Pattern.quote(attrName) + "\\s*=\\s*([\"']).*?\\1");
        if (existing.matcher(tag).find()) {
            return existing.matcher(tag).replaceFirst(" " + Matcher.quoteReplacement(attr));
        }
        int insertAt = tag.endsWith("/>") ? tag.length() - 2 : tag.length() - 1;
        if (insertAt <= 0) {
            return tag;
        }
        return tag.substring(0, insertAt) + " " + attr + tag.substring(insertAt);
    }

    /**
     * 按规划位置插入正文配图占位块。
     *
     * @param htmlContent 正文 HTML
     * @param image       配图规划项
     * @param block       待插入占位块
     * @return 插入后的 HTML
     */
    private String insertInlineImagePlaceholder(String htmlContent, ObjectNode contentPlan, ObjectNode image, String block) {
        String byPlanAnchor = insertAfterPlanSectionAnchor(htmlContent, contentPlan, image, block);
        if (!byPlanAnchor.equals(htmlContent)) {
            return byPlanAnchor;
        }
        String bySection = insertAfterSectionParagraph(
                htmlContent,
                MediaPayloads.valueOrEmpty(image.get("section_heading")),
                intAt(image, "insert_after_section_index"),
                intAt(image, "insert_after_paragraph_index"),
                block
        );
        if (!bySection.equals(htmlContent)) {
            return bySection;
        }
        if (!allowInlineImageParagraphFallback(htmlContent, contentPlan, image)) {
            return htmlContent;
        }
        return insertAfterParagraph(htmlContent, intAt(image, "insert_after_paragraph_index"), block);
    }

    /**
     * 按规划小节锚点插入正文配图占位块。
     *
     * @param htmlContent 正文 HTML
     * @param contentPlan 内容规划
     * @param image       配图规划项
     * @param block       占位块 HTML
     * @return 插入后的 HTML；无法定位时返回原正文
     */
    private String insertAfterPlanSectionAnchor(String htmlContent, ObjectNode contentPlan, ObjectNode image, String block) {
        String html = MediaPayloads.valueOrEmpty(htmlContent);
        String sectionId = imagePlanSectionId(image, contentPlan);
        if (html.isBlank() || sectionId.isBlank()) {
            return htmlContent;
        }
        Pattern anchorPattern = Pattern.compile("(?is)<([a-z0-9]+)\\b(?=[^>]*data-plan-section-id\\s*=\\s*([\"'])" + Pattern.quote(sectionId) + "\\2)[^>]*>");
        Matcher matcher = anchorPattern.matcher(html);
        while (matcher.find()) {
            String openingTag = matcher.group();
            if (isInlineImageOpeningTag(openingTag)) {
                continue;
            }
            String tagName = MediaPayloads.valueOrEmpty(matcher.group(1)).toLowerCase(Locale.ROOT);
            int insertAt;
            if (tagName.matches("h[1-6]")) {
                insertAt = anchoredHeadingInsertPosition(html, matcher.end(), intAt(image, "insert_after_paragraph_index"));
            } else {
                int elementEnd = htmlElementEnd(html, matcher.start(), tagName);
                if (elementEnd < 0) {
                    elementEnd = matcher.end();
                }
                insertAt = paragraphInsertPosition(html, matcher.end(), elementEnd, intAt(image, "insert_after_paragraph_index"));
                if (insertAt < 0) {
                    insertAt = elementEnd;
                }
            }
            if (insertAt >= 0 && insertAt <= html.length()) {
                return html.substring(0, insertAt) + "\n" + block + html.substring(insertAt);
            }
        }
        return htmlContent;
    }

    /**
     * 判断开始标签是否为正文配图节点。
     *
     * @param openingTag HTML 开始标签
     * @return 是正文配图节点时返回 true
     */
    private boolean isInlineImageOpeningTag(String openingTag) {
        return Pattern.compile("(?is)data-(?:ai-inline-image-slot|generated-inline-image|image-id)\\b")
                .matcher(MediaPayloads.valueOrEmpty(openingTag))
                .find();
    }

    /**
     * 计算标题锚点后的插入位置。
     *
     * @param html           正文 HTML
     * @param headingEnd     标题结束位置
     * @param paragraphIndex 小节内段落序号
     * @return 插入位置
     */
    private int anchoredHeadingInsertPosition(String html, int headingEnd, int paragraphIndex) {
        int sectionEnd = nextSectionBoundary(html, headingEnd);
        int insertAt = paragraphInsertPosition(html, headingEnd, sectionEnd, paragraphIndex);
        return insertAt >= 0 ? insertAt : headingEnd;
    }

    /**
     * 查找下一小节边界。
     *
     * @param html  正文 HTML
     * @param start 搜索起点
     * @return 边界位置；没有边界时返回正文末尾
     */
    private int nextSectionBoundary(String html, int start) {
        Matcher matcher = Pattern.compile("(?is)<h[2-4]\\b|<[^>]+data-plan-anchor-role\\s*=\\s*([\"'])body\\1").matcher(html);
        if (matcher.find(Math.max(0, start))) {
            return matcher.start();
        }
        return html.length();
    }

    /**
     * 在指定范围内定位第 N 个段落结束位置。
     *
     * @param html           正文 HTML
     * @param start          范围起点
     * @param end            范围终点
     * @param paragraphIndex 段落序号
     * @return 插入位置；未找到时返回 -1
     */
    private int paragraphInsertPosition(String html, int start, int end, int paragraphIndex) {
        int safeStart = Math.max(0, Math.min(start, html.length()));
        int safeEnd = Math.max(safeStart, Math.min(end, html.length()));
        Matcher paragraphMatcher = Pattern.compile("(?is)</p\\s*>").matcher(html.substring(safeStart, safeEnd));
        int targetIndex = Math.max(1, paragraphIndex);
        int count = 0;
        while (paragraphMatcher.find()) {
            count++;
            if (count >= targetIndex) {
                return safeStart + paragraphMatcher.end();
            }
        }
        return -1;
    }

    /**
     * 计算 HTML 元素结束位置。
     *
     * @param html    正文 HTML
     * @param start   元素开始位置
     * @param tagName 标签名
     * @return 元素结束位置；无法解析时返回 -1
     */
    private int htmlElementEnd(String html, int start, String tagName) {
        String tag = MediaPayloads.valueOrEmpty(tagName).toLowerCase(Locale.ROOT);
        if (tag.isBlank()) {
            return -1;
        }
        Pattern tagPattern = Pattern.compile("(?is)</?" + Pattern.quote(tag) + "\\b[^>]*>");
        Matcher matcher = tagPattern.matcher(html);
        matcher.region(Math.max(0, start), html.length());
        int depth = 0;
        while (matcher.find()) {
            String token = matcher.group();
            if (token.startsWith("</")) {
                depth--;
                if (depth <= 0) {
                    return matcher.end();
                }
            } else if (!token.endsWith("/>")) {
                depth++;
            }
        }
        return -1;
    }

    /**
     * 判断是否允许退回到全文段落位置插入。
     *
     * @param htmlContent 正文 HTML
     * @param contentPlan 内容规划
     * @param image       配图规划项
     * @return 允许兜底时返回 true
     */
    private boolean allowInlineImageParagraphFallback(String htmlContent, ObjectNode contentPlan, ObjectNode image) {
        String sectionId = imagePlanSectionId(image, contentPlan);
        if (sectionId.isBlank()) {
            return true;
        }
        return !hasIncompleteSectionHeadingCoverage(htmlContent, contentPlan) || hasPlanSectionAnchor(htmlContent, sectionId);
    }

    /**
     * 判断正文标题覆盖是否不足。
     *
     * @param htmlContent 正文 HTML
     * @param contentPlan 内容规划
     * @return 标题数量不足时返回 true
     */
    private boolean hasIncompleteSectionHeadingCoverage(String htmlContent, ObjectNode contentPlan) {
        int sectionCount = contentPlanSectionCount(contentPlan);
        if (sectionCount < 2) {
            return false;
        }
        return htmlHeadings(MediaPayloads.valueOrEmpty(htmlContent)).size() < sectionCount;
    }

    /**
     * 判断正文中是否存在指定规划小节锚点。
     *
     * @param htmlContent 正文 HTML
     * @param sectionId   小节锚点 ID
     * @return 存在时返回 true
     */
    private boolean hasPlanSectionAnchor(String htmlContent, String sectionId) {
        String safeId = MediaPayloads.valueOrEmpty(sectionId);
        if (safeId.isBlank()) {
            return false;
        }
        return Pattern.compile("(?is)data-plan-section-id\\s*=\\s*([\"'])" + Pattern.quote(safeId) + "\\1")
                .matcher(MediaPayloads.valueOrEmpty(htmlContent))
                .find();
    }

    /**
     * 读取内容规划小节数量。
     *
     * @param contentPlan 内容规划
     * @return 小节数量
     */
    private int contentPlanSectionCount(ObjectNode contentPlan) {
        ArrayNode sections = arrayAt(contentPlan, "sections");
        return sections == null ? 0 : sections.size();
    }

    /**
     * 读取配图绑定的小节锚点 ID。
     *
     * @param image       配图规划项
     * @param contentPlan 内容规划
     * @return 小节锚点 ID
     */
    private String imagePlanSectionId(ObjectNode image, ObjectNode contentPlan) {
        String direct = safePlanAnchorId(firstNotBlank(
                image == null ? "" : image.get("plan_section_id"),
                image == null ? "" : image.get("section_id"),
                image == null ? "" : image.get("anchor_id")
        ));
        if (!direct.isBlank()) {
            return direct;
        }
        int sectionIndex = positiveInt(firstNotBlank(
                image == null ? "" : image.get("insert_after_section_index"),
                image == null ? "" : image.get("section_index")
        ), 0);
        ArrayNode sections = arrayAt(contentPlan, "sections");
        if (sections == null || sectionIndex <= 0 || sectionIndex > sections.size()) {
            return "";
        }
        ObjectNode section = objectAt(sections, sectionIndex - 1);
        return safePlanAnchorId(firstNotBlank(
                section == null ? "" : section.get("plan_section_id"),
                section == null ? "" : section.get("section_id"),
                section == null ? "" : section.get("id"),
                section == null ? "" : section.get("anchor_id")
        ));
    }

    /**
     * 在指定小节内的段落后插入 HTML 片段。
     *
     * @param htmlContent    正文 HTML
     * @param sectionHeading 小节标题
     * @param sectionIndex   小节序号
     * @param paragraphIndex 小节内段落序号
     * @param block          待插入片段
     * @return 插入后的 HTML；无法定位小节时返回原正文
     */
    private String insertAfterSectionParagraph(String htmlContent, String sectionHeading, int sectionIndex, int paragraphIndex, String block) {
        String html = MediaPayloads.valueOrEmpty(htmlContent);
        List<HtmlHeading> headings = htmlHeadings(html);
        if (headings.isEmpty()) {
            return htmlContent;
        }
        HtmlHeading heading = findTargetHeading(headings, sectionHeading, sectionIndex);
        if (heading == null) {
            return htmlContent;
        }
        int headingOrder = headings.indexOf(heading);
        int sectionStart = heading.end();
        int sectionEnd = headingOrder + 1 < headings.size() ? headings.get(headingOrder + 1).start() : html.length();
        String sectionHtml = html.substring(sectionStart, Math.max(sectionStart, sectionEnd));
        Matcher paragraphMatcher = Pattern.compile("(?is)</p\\s*>").matcher(sectionHtml);
        int targetIndex = Math.max(1, paragraphIndex);
        int count = 0;
        int insertAt = -1;
        while (paragraphMatcher.find()) {
            count++;
            if (count >= targetIndex) {
                insertAt = sectionStart + paragraphMatcher.end();
                break;
            }
        }
        if (insertAt < 0) {
            insertAt = heading.end();
        }
        return html.substring(0, insertAt) + "\n" + block + html.substring(insertAt);
    }

    /**
     * 解析 HTML 正文中的小节标题。
     *
     * @param html 正文 HTML
     * @return 小节标题列表
     */
    private List<HtmlHeading> htmlHeadings(String html) {
        List<HtmlHeading> headings = new ArrayList<>();
        Matcher matcher = HTML_HEADING_PATTERN.matcher(MediaPayloads.valueOrEmpty(html));
        while (matcher.find()) {
            String text = htmlToText(matcher.group(1)).replaceAll("\\s+", " ").strip();
            if (!text.isBlank()) {
                headings.add(new HtmlHeading(text, matcher.start(), matcher.end()));
            }
        }
        return headings;
    }

    /**
     * 查找正文配图目标小节标题。
     *
     * @param headings       小节标题列表
     * @param sectionHeading 规划小节标题
     * @param sectionIndex   规划小节序号
     * @return 目标小节标题
     */
    private HtmlHeading findTargetHeading(List<HtmlHeading> headings, String sectionHeading, int sectionIndex) {
        String target = MediaPayloads.valueOrEmpty(sectionHeading).replaceAll("\\s+", "").strip();
        if (!target.isBlank()) {
            for (HtmlHeading heading : headings) {
                String candidate = heading.heading().replaceAll("\\s+", "");
                if (candidate.equals(target) || candidate.contains(target) || target.contains(candidate)) {
                    return heading;
                }
            }
        }
        int index = Math.max(1, Math.min(sectionIndex, headings.size())) - 1;
        return headings.get(index);
    }

    /**
     * 在指定段落后插入 HTML 片段。
     *
     * @param htmlContent    正文 HTML
     * @param paragraphIndex 段落序号
     * @param block          待插入片段
     * @return 插入后的 HTML
     */
    private String insertAfterParagraph(String htmlContent, int paragraphIndex, String block) {
        Matcher matcher = Pattern.compile("(?is)</p\\s*>").matcher(MediaPayloads.valueOrEmpty(htmlContent));
        int targetIndex = Math.max(1, paragraphIndex);
        int count = 0;
        int insertAt = -1;
        while (matcher.find()) {
            count++;
            if (count >= targetIndex) {
                insertAt = matcher.end();
                break;
            }
        }
        if (insertAt < 0) {
            return htmlContent + "\n" + block;
        }
        return htmlContent.substring(0, insertAt) + "\n" + block + htmlContent.substring(insertAt);
    }

    /**
     * 构造正文配图占位块。
     *
     * @param image 配图规划项
     * @return 占位块 HTML
     */
    private String inlineImagePlaceholder(ObjectNode image) {
        String rawAlt = textAt(image, "alt");
        String rawCaption = textAt(image, "caption");
        String rawPrompt = textAt(image, "prompt");
        String imageId = htmlEscape(textAt(image, "image_id"));
        String alt = htmlEscape(rawAlt);
        String caption = htmlEscape(rawCaption);
        String prompt = htmlEscape(rawPrompt);
        String subline = htmlEscape("正在生成：" + firstNotBlank(rawCaption, textAt(image, "role"), rawAlt, clipText(rawPrompt, 80), "正文配图"));
        String anchorAttrs = inlineImagePlanAnchorAttributes(image);
        return "<p data-template-block=\"image\" data-ww-source=\"template-asset\" data-ai-inline-image-slot=\"1\" data-image-status=\"generating\" data-image-id=\"" + imageId + "\""
                + " data-image-alt=\"" + alt + "\" data-image-caption=\"" + caption + "\" data-image-prompt=\"" + prompt + "\""
                + anchorAttrs
                + " style=\"margin:18px 0;padding:18px;border:1px dashed #d7e4ff;border-radius:12px;background:#f7faff;text-align:center;color:#334155;line-height:1.7;\">"
                + "<span class=\"ai-inline-image-spinner\" aria-hidden=\"true\" style=\"display:block;width:28px;height:28px;margin:0 auto 8px;border:3px solid rgba(37,99,235,.18);border-top-color:#2563eb;border-radius:999px;animation:pipInlineImageSpin .9s linear infinite;\"></span>"
                + "<strong style=\"display:block;color:#2563eb;font-size:15px;\">配图生成中</strong>"
                + "<span style=\"display:block;margin-top:4px;font-size:13px;color:#64748b;\">" + subline + "</span>"
                + "</p>";
    }

    /**
     * 用生成图片替换占位块。
     *
     * @param htmlContent 正文 HTML
     * @param image       配图规划项
     * @param imageUrl    图片地址
     * @return 替换后的正文 HTML
     */
    private String replaceInlineImageSlotWithImage(String htmlContent, ObjectNode image, String imageUrl) {
        String block = generatedInlineImageBlock(image, imageUrl);
        Pattern slotPattern = inlineImageSlotPattern(MediaPayloads.valueOrEmpty(image.get("image_id")));
        Matcher matcher = slotPattern.matcher(MediaPayloads.valueOrEmpty(htmlContent));
        if (matcher.find()) {
            String replaced = matcher.replaceFirst(Matcher.quoteReplacement(block));
            return removeNearbyInlineImageCaptionLeaks(replaced, image);
        }
        return MediaPayloads.valueOrEmpty(htmlContent);
    }

    /**
     * 标记正文配图占位块生成失败。
     *
     * @param htmlContent 正文 HTML
     * @param image       配图规划项
     * @param message     失败原因
     * @return 更新后的正文 HTML
     */
    private String markInlineImageSlotFailed(String htmlContent, ObjectNode image, String message) {
        String imageId = MediaPayloads.valueOrEmpty(image.get("image_id"));
        String failed = inlineImageFailedBlock(image, message);
        Pattern slotPattern = inlineImageSlotPattern(imageId);
        Matcher matcher = slotPattern.matcher(MediaPayloads.valueOrEmpty(htmlContent));
        if (matcher.find()) {
            String replaced = matcher.replaceFirst(Matcher.quoteReplacement(failed));
            return removeNearbyInlineImageCaptionLeaks(replaced, image);
        }
        return MediaPayloads.valueOrEmpty(htmlContent);
    }

    /**
     * 移除正文配图节点前后邻近的孤立图注文案。
     *
     * @param htmlContent 正文 HTML
     * @param image       配图规划项
     * @return 清理后的正文 HTML
     */
    private String removeNearbyInlineImageCaptionLeaks(String htmlContent, ObjectNode image) {
        String html = MediaPayloads.valueOrEmpty(htmlContent);
        String imageId = MediaPayloads.valueOrEmpty(image == null ? "" : image.get("image_id"));
        if (html.isBlank() || imageId.isBlank()) {
            return html;
        }
        List<HtmlElementRange> ranges = htmlNearbyElementRanges(html);
        if (ranges.isEmpty()) {
            return html;
        }
        boolean[] removeFlags = new boolean[ranges.size()];
        for (int i = 0; i < ranges.size(); i++) {
            HtmlElementRange anchor = ranges.get(i);
            if (!matchesInlineImageId(anchor, imageId)) {
                continue;
            }
            markNearbyInlineImageCaptionLeaks(ranges, removeFlags, image, i, -1);
            markNearbyInlineImageCaptionLeaks(ranges, removeFlags, image, i, 1);
        }
        boolean changed = false;
        for (boolean removeFlag : removeFlags) {
            if (removeFlag) {
                changed = true;
                break;
            }
        }
        if (!changed) {
            return html;
        }
        StringBuilder result = new StringBuilder();
        int cursor = 0;
        for (int i = 0; i < ranges.size(); i++) {
            HtmlElementRange range = ranges.get(i);
            result.append(html, cursor, range.start());
            if (!removeFlags[i]) {
                result.append(html, range.start(), range.end());
            }
            cursor = range.end();
        }
        result.append(html.substring(cursor));
        return result.toString().strip();
    }

    /**
     * 标记指定方向上疑似孤立图注的邻近节点。
     *
     * @param ranges      HTML 节点范围
     * @param removeFlags 删除标记数组
     * @param image       配图规划项
     * @param anchorIndex 配图节点索引
     * @param direction   搜索方向
     */
    private void markNearbyInlineImageCaptionLeaks(List<HtmlElementRange> ranges, boolean[] removeFlags, ObjectNode image, int anchorIndex, int direction) {
        int checked = 0;
        int index = anchorIndex;
        while (checked < 4) {
            index += direction;
            if (index < 0 || index >= ranges.size()) {
                return;
            }
            HtmlElementRange range = ranges.get(index);
            checked++;
            if (isInlineImageRange(range)) {
                return;
            }
            if (probableStandaloneInlineImageCaptionNode(range, image)) {
                removeFlags[index] = true;
                continue;
            }
            if (range.tagName().matches("h[1-6]")) {
                return;
            }
        }
    }

    /**
     * 解析正文 HTML 中可按邻近关系处理的元素范围。
     *
     * @param html 正文 HTML
     * @return 元素范围列表
     */
    private List<HtmlElementRange> htmlNearbyElementRanges(String html) {
        List<HtmlElementRange> ranges = new ArrayList<>();
        Matcher matcher = HTML_NEARBY_NODE_PATTERN.matcher(MediaPayloads.valueOrEmpty(html));
        while (matcher.find()) {
            String tagName = MediaPayloads.valueOrEmpty(matcher.group(1)).toLowerCase(Locale.ROOT);
            String openingTag = "<" + matcher.group(1) + matcher.group(2) + ">";
            String innerHtml = MediaPayloads.valueOrEmpty(matcher.group(3));
            String visibleText = htmlToText(innerHtml).replaceAll("\\s+", " ").strip();
            ranges.add(new HtmlElementRange(tagName, openingTag, innerHtml, visibleText, matcher.start(), matcher.end()));
        }
        return ranges;
    }

    /**
     * 判断元素是否绑定指定配图 ID。
     *
     * @param range   元素范围
     * @param imageId 配图 ID
     * @return 匹配时返回 true
     */
    private boolean matchesInlineImageId(HtmlElementRange range, String imageId) {
        String safeId = MediaPayloads.valueOrEmpty(imageId);
        if (range == null || safeId.isBlank()) {
            return false;
        }
        return Pattern.compile("(?is)data-image-id\\s*=\\s*([\"'])" + Pattern.quote(safeId) + "\\1")
                .matcher(range.openingTag())
                .find();
    }

    /**
     * 判断元素是否为正文配图节点。
     *
     * @param range 元素范围
     * @return 是正文配图节点时返回 true
     */
    private boolean isInlineImageRange(HtmlElementRange range) {
        if (range == null) {
            return false;
        }
        String opening = MediaPayloads.valueOrEmpty(range.openingTag());
        String role = htmlAttributeValue(opening, "data-plan-anchor-role").toLowerCase(Locale.ROOT);
        return "image".equals(role)
                || "video".equals(role)
                || Pattern.compile("(?is)data-(?:image-id|ai-inline-image-slot|generated-inline-image)\\b").matcher(opening).find();
    }

    /**
     * 判断元素是否可能是配图附近的孤立图注文案。
     *
     * @param range 元素范围
     * @param image 配图规划项
     * @return 是孤立图注时返回 true
     */
    private boolean probableStandaloneInlineImageCaptionNode(HtmlElementRange range, ObjectNode image) {
        if (range == null || range.tagName().matches("h[1-6]") || isInlineImageRange(range)) {
            return false;
        }
        if (HTML_PROTECTED_MEDIA_PATTERN.matcher(range.innerHtml()).find()) {
            return false;
        }
        if (!looksLikeInlineImageCaptionText(range.visibleText(), image)) {
            return false;
        }
        String style = htmlAttributeValue(range.openingTag(), "style").replace(" ", "").toLowerCase(Locale.ROOT);
        if (style.contains("text-align:center") || style.contains("font-size:0.9")
                || style.contains("color:#666") || style.contains("color:#64748b")) {
            return true;
        }
        return descriptorKey(range.visibleText()).length() <= 42;
    }

    /**
     * 判断文本是否接近当前配图的图注或锚点。
     *
     * @param text  可见文本
     * @param image 配图规划项
     * @return 接近时返回 true
     */
    private boolean looksLikeInlineImageCaptionText(String text, ObjectNode image) {
        String cleanText = descriptorKey(text);
        if (cleanText.length() < 6 || cleanText.length() > 90) {
            return false;
        }
        Set<String> textBigrams = descriptorBigrams(cleanText);
        if (textBigrams.isEmpty()) {
            return false;
        }
        Object[] candidates = new Object[]{
                image == null ? "" : image.get("caption"),
                image == null ? "" : image.get("title"),
                image == null ? "" : image.get("role"),
                image == null ? "" : image.get("alt"),
                image == null ? "" : image.get("section_anchor"),
                image == null ? "" : image.get("paragraph_anchor"),
                image == null ? "" : image.get("evidence_anchor")
        };
        for (Object candidate : candidates) {
            String cleanCandidate = descriptorKey(candidate);
            if (cleanCandidate.length() < 4) {
                continue;
            }
            if (cleanCandidate.contains(cleanText) || cleanText.contains(cleanCandidate)) {
                return true;
            }
            Set<String> candidateBigrams = descriptorBigrams(cleanCandidate);
            if (candidateBigrams.isEmpty()) {
                continue;
            }
            int overlap = 0;
            for (String item : textBigrams) {
                if (candidateBigrams.contains(item)) {
                    overlap++;
                }
            }
            double ratio = overlap / (double) Math.max(1, Math.min(textBigrams.size(), candidateBigrams.size()));
            if (overlap >= 8 && ratio >= 0.48) {
                return true;
            }
        }
        return false;
    }

    /**
     * 构造正文配图槽位匹配表达式，兼容段落、区块和编辑器节点。
     *
     * @param imageId 配图 ID
     * @return 槽位匹配表达式
     */
    private Pattern inlineImageSlotPattern(String imageId) {
        String safeId = Pattern.quote(MediaPayloads.valueOrEmpty(imageId));
        return Pattern.compile("(?is)<([a-z0-9]+)\\b(?=[^>]*data-ai-inline-image-slot\\s*=\\s*([\"'])1\\2)(?=[^>]*data-image-id\\s*=\\s*([\"'])" + safeId + "\\3)[^>]*>.*?</\\1>");
    }

    /**
     * 构造生成后的正文配图块。
     *
     * @param image    配图规划项
     * @param imageUrl 图片地址
     * @return 图片块 HTML
     */
    private String generatedInlineImageBlock(ObjectNode image, String imageUrl) {
        String imageId = htmlEscape(textAt(image, "image_id"));
        String alt = htmlEscape(textAt(image, "alt"));
        String caption = htmlEscape(textAt(image, "caption"));
        String prompt = htmlEscape(textAt(image, "prompt"));
        String anchorAttrs = inlineImagePlanAnchorAttributes(image);
        return "<p data-template-block=\"image\" data-generated-inline-image=\"1\" data-ww-source=\"template-asset\""
                + " data-image-id=\"" + imageId + "\""
                + anchorAttrs
                + " data-image-alt=\"" + alt + "\" data-image-caption=\"" + caption + "\" data-image-width=\"100\" data-image-prompt=\"" + prompt + "\""
                + " style=\"margin:18px 0;text-align:center;\">"
                + "<img src=\"" + htmlEscape(imageUrl) + "\" alt=\"" + alt + "\" style=\"width:100%;max-width:100%;height:auto;border-radius:10px;display:block;margin:0 auto;\" />"
                + (caption.isBlank() ? "" : "<span style=\"display:block;margin-top:6px;color:#64748b;font-size:12px;line-height:1.6;\">" + caption + "</span>")
                + "</p>";
    }

    /**
     * 构造正文配图失败占位块。
     *
     * @param image   配图规划项
     * @param message 失败原因
     * @return 失败占位块 HTML
     */
    private String inlineImageFailedBlock(ObjectNode image, String message) {
        String imageId = htmlEscape(textAt(image, "image_id"));
        String alt = htmlEscape(textAt(image, "alt"));
        String caption = htmlEscape(textAt(image, "caption"));
        String prompt = htmlEscape(textAt(image, "prompt"));
        String anchorAttrs = inlineImagePlanAnchorAttributes(image);
        return "<p data-template-block=\"image\" data-ww-source=\"template-asset\" data-ai-inline-image-slot=\"1\" data-image-status=\"failed\" data-image-id=\"" + imageId + "\""
                + " data-image-alt=\"" + alt + "\" data-image-caption=\"" + caption + "\" data-image-prompt=\"" + prompt + "\""
                + anchorAttrs
                + " style=\"margin:18px 0;padding:18px;border:1px dashed #ffd6d6;border-radius:12px;background:#fff7f7;text-align:center;color:#334155;line-height:1.7;\">"
                + "<strong style=\"display:block;color:#b42318;font-size:15px;\">配图生成失败</strong>"
                + "<span style=\"display:block;margin-top:4px;font-size:13px;color:#64748b;\">配图暂时没有生成成功，可以点击下方按钮重新生成。</span>"
                + "</p>";
    }

    /**
     * 构造正文配图规划锚点属性。
     *
     * @param image 配图规划项
     * @return HTML 属性片段
     */
    private String inlineImagePlanAnchorAttributes(ObjectNode image) {
        String imageId = safeImageId(MediaPayloads.valueOrEmpty(image == null ? "" : image.get("image_id")), 1);
        String sectionId = safePlanAnchorId(firstNotBlank(
                image == null ? "" : image.get("plan_section_id"),
                image == null ? "" : image.get("section_id"),
                image == null ? "" : image.get("anchor_id")
        ));
        int sectionIndex = positiveInt(firstNotBlank(
                image == null ? "" : image.get("insert_after_section_index"),
                image == null ? "" : image.get("section_index")
        ), 0);
        StringBuilder attrs = new StringBuilder();
        if (!sectionId.isBlank()) {
            attrs.append(" data-plan-section-id=\"").append(htmlEscape(sectionId)).append("\"");
        }
        if (sectionIndex > 0) {
            attrs.append(" data-plan-section-index=\"").append(sectionIndex).append("\"");
        }
        attrs.append(" data-plan-anchor-role=\"image\"");
        attrs.append(" data-plan-anchor-id=\"").append(htmlEscape(imagePlanAnchorId(imageId, sectionId, sectionIndex))).append("\"");
        return attrs.toString();
    }

    /**
     * 构造配图规划锚点 ID。
     *
     * @param imageId      配图 ID
     * @param sectionId    小节 ID
     * @param sectionIndex 小节序号
     * @return 锚点 ID
     */
    private String imagePlanAnchorId(String imageId, String sectionId, int sectionIndex) {
        String safeImageId = safePlanAnchorId(MediaPayloads.blankDefault(imageId, "img"));
        String safeSectionId = safePlanAnchorId(MediaPayloads.blankDefault(sectionId, "section"));
        if (sectionIndex > 0) {
            return "image-" + String.format("%02d", sectionIndex) + "-" + safeSectionId + "-" + safeImageId;
        }
        return "image-" + safeSectionId + "-" + safeImageId;
    }

    /**
     * 构造单张配图的上下文提示。
     *
     * @param article     文章媒体上下文
     * @param contentPlan 内容规划
     * @param htmlContent 当前正文 HTML
     * @param image       配图规划项
     * @return 图片提示补充
     */
    private String contextualInlineImagePrompt(ArticleMediaContextDTO article, ObjectNode contentPlan, String htmlContent, ObjectNode image) {
        ObjectNode context = inlineImageContextForSlot(htmlContent, MediaPayloads.valueOrEmpty(image.get("image_id")));
        ArrayNode beforeBlocks = arrayAt(context, "before");
        ArrayNode afterBlocks = arrayAt(context, "after");
        String sectionTitle = firstNotBlank(context.get("heading"), imagePlanSectionHeading(contentPlan, image));
        List<String> parts = new ArrayList<>();
        parts.add("这是微信公众号正文内插图，不是封面图。请优先服务插入位置附近的段落论点，而不是泛泛解释文章标题。");
        parts.add("文章标题：" + clipText(MediaPayloads.valueOrEmpty(article.title()), 80));
        parts.add("计划位置：第 " + positiveInt(image.get("insert_after_section_index"), 1) + " 节第 " + positiveInt(image.get("insert_after_paragraph_index"), 1) + " 段后");
        if (!sectionTitle.isBlank()) {
            parts.add("当前位置章节：" + clipText(sectionTitle, 120));
        }
        String beforeText = inlineImageContextLine(beforeBlocks, 180);
        if (!beforeText.isBlank()) {
            parts.add("占位符前正文：" + beforeText);
        }
        String afterText = inlineImageContextLine(afterBlocks, 180);
        if (!afterText.isBlank()) {
            parts.add("占位符后正文：" + afterText);
        }
        String prompt = MediaPayloads.valueOrEmpty(image.get("prompt"));
        if (!prompt.isBlank()) {
            parts.add("生图提示词：" + prompt);
        }
        parts.add("最终画面要求：优先服从生图提示词里的对象、数值、排序和关系；必须贴近段落内容，提供信息增量；不要生成只有氛围感的抽象科技背景、概念海报、无实际内容的光影矩阵、文字、水印、二维码或界面截图。");
        return String.join("\n", parts);
    }

    /**
     * 读取正文配图占位符附近的文本上下文。
     *
     * @param htmlContent 正文 HTML
     * @param imageId     配图 ID
     * @return 上下文对象
     */
    private ObjectNode inlineImageContextForSlot(String htmlContent, String imageId) {
        ObjectNode result = objectNode();
        result.put("heading", "");
        result.set("before", arrayNode());
        result.set("after", arrayNode());
        if (MediaPayloads.valueOrEmpty(imageId).isBlank()) {
            return result;
        }
        List<HtmlContextBlock> blocks = htmlContextBlocks(htmlContent);
        int slotIndex = -1;
        for (int i = 0; i < blocks.size(); i++) {
            HtmlContextBlock block = blocks.get(i);
            if (block.openingTag().matches("(?is).*data-image-id\\s*=\\s*([\"'])" + Pattern.quote(imageId) + "\\1.*")) {
                slotIndex = i;
                break;
            }
        }
        if (slotIndex < 0) {
            return result;
        }
        ArrayNode before = arrayNode();
        for (int i = slotIndex - 1; i >= 0 && before.size() < 3; i--) {
            HtmlContextBlock block = blocks.get(i);
            if (block.inlineImage() || block.visibleText().isBlank() || arrayContainsText(before, block.visibleText())) {
                continue;
            }
            before.insert(0, block.visibleText());
            if (textAt(result, "heading").isBlank() && block.tagName().matches("h[1-4]")) {
                result.put("heading", block.visibleText());
            }
        }
        ArrayNode after = arrayNode();
        for (int i = slotIndex + 1; i < blocks.size() && after.size() < 2; i++) {
            HtmlContextBlock block = blocks.get(i);
            if (block.inlineImage() || block.visibleText().isBlank() || arrayContainsText(after, block.visibleText())) {
                continue;
            }
            after.add(block.visibleText());
        }
        result.set("before", before);
        result.set("after", after);
        result.put("nearby_text", clipText(inlineImageContextLine(before, 260) + " " + inlineImageContextLine(after, 260), 900));
        return result;
    }

    /**
     * 解析用于配图提示词的正文文本块。
     *
     * @param htmlContent 正文 HTML
     * @return 文本块列表
     */
    private List<HtmlContextBlock> htmlContextBlocks(String htmlContent) {
        List<HtmlContextBlock> blocks = new ArrayList<>();
        Matcher matcher = HTML_TEXT_BLOCK_PATTERN.matcher(MediaPayloads.valueOrEmpty(htmlContent));
        while (matcher.find()) {
            String blockHtml = matcher.group();
            String openingTag = firstRegexGroup(blockHtml, "(?is)^(<[^>]+>)");
            String visible = clipText(htmlToText(blockHtml).replaceAll("\\s+", " ").strip(), 260);
            boolean inlineImage = isInlineImageOpeningTag(openingTag);
            blocks.add(new HtmlContextBlock(MediaPayloads.valueOrEmpty(matcher.group(1)).toLowerCase(Locale.ROOT), openingTag, visible, inlineImage));
        }
        return blocks;
    }

    /**
     * 拼接配图上下文文本行。
     *
     * @param values 单行文本数组
     * @param limit  单项最大长度
     * @return 拼接后的上下文
     */
    private String inlineImageContextLine(ArrayNode values, int limit) {
        if (values == null || values.isEmpty()) {
            return "";
        }
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            String text = clipText(values.get(i), limit);
            if (!text.isBlank()) {
                lines.add(text);
            }
        }
        return String.join(" / ", lines);
    }

    /**
     * 从内容规划读取配图所在小节标题。
     *
     * @param contentPlan 内容规划
     * @param image       配图规划项
     * @return 小节标题
     */
    private String imagePlanSectionHeading(ObjectNode contentPlan, ObjectNode image) {
        ArrayNode sections = arrayAt(contentPlan, "sections");
        if (sections == null || sections.isEmpty()) {
            return "";
        }
        String sectionId = imagePlanSectionId(image, contentPlan);
        for (int i = 0; i < sections.size(); i++) {
            ObjectNode section = objectAt(sections, i);
            if (section == null) {
                continue;
            }
            String candidateId = safePlanAnchorId(firstNotBlank(section.get("plan_section_id"), section.get("section_id"), section.get("id"), section.get("anchor_id")));
            if (!sectionId.isBlank() && sectionId.equals(candidateId)) {
                return MediaPayloads.valueOrEmpty(firstNotBlank(section.get("heading"), section.get("title")));
            }
        }
        int sectionIndex = positiveInt(image == null ? "" : image.get("insert_after_section_index"), 0);
        if (sectionIndex > 0 && sectionIndex <= sections.size()) {
            ObjectNode section = objectAt(sections, sectionIndex - 1);
            return MediaPayloads.valueOrEmpty(firstNotBlank(section == null ? "" : section.get("heading"), section == null ? "" : section.get("title")));
        }
        return "";
    }

    /**
     * 构造成功配图结果项。
     *
     * @param image 配图规划项
     * @param url   图片地址
     * @return 结果项
     */
    private ObjectNode completedInlineImageItem(ObjectNode image, String url) {
        ObjectNode item = objectNode();
        item.put("image_id", textAt(image, "image_id"));
        item.put("status", "completed");
        item.put("url", url);
        item.put("alt", textAt(image, "alt"));
        item.put("caption", textAt(image, "caption"));
        return item;
    }

    /**
     * 构造失败配图结果项。
     *
     * @param image   配图规划项
     * @param message 失败原因
     * @return 结果项
     */
    private ObjectNode failedInlineImageItem(ObjectNode image, String message) {
        ObjectNode item = objectNode();
        item.put("image_id", textAt(image, "image_id"));
        item.put("status", "failed");
        item.put("message", clipText(MediaPayloads.blankDefault(message, "图片生成失败"), 180));
        return item;
    }

    /**
     * 追加配图结果项并更新计数。
     *
     * @param result    配图结果
     * @param item      配图项
     * @param completed 是否成功
     */
    private void appendInlineImageItem(ObjectNode result, ObjectNode item, boolean completed) {
        ArrayNode items = arrayAt(result, "items");
        if (items == null) {
            items = arrayNode();
            result.set("items", items);
        }
        items.add(item);
        String key = completed ? "generated" : "failed";
        result.put(key, intAt(result, key) + 1);
    }

    /**
     * 保存正文前规范化正文配图相关节点。
     *
     * @param htmlContent 正文 HTML
     * @return 规范化后的正文 HTML
     */
    private String normalizeGeneratedInlineImageBlocks(String htmlContent) {
        String result = MediaPayloads.valueOrEmpty(htmlContent).strip();
        if (result.isBlank()) {
            return result;
        }
        result = removeLeakedInlineImagePlanNodes(result);
        result = normalizeInlineImageSlotElements(result);
        result = normalizeGeneratedInlineFigures(result);
        result = normalizeGeneratedInlineImageElements(result);
        result = cleanAllInlineImageCaptionLeaks(result);
        return result.strip();
    }

    /**
     * 规范化正文配图占位节点。
     *
     * @param htmlContent 正文 HTML
     * @return 规范化后的正文 HTML
     */
    private String normalizeInlineImageSlotElements(String htmlContent) {
        Matcher matcher = INLINE_IMAGE_SLOT_ELEMENT_PATTERN.matcher(MediaPayloads.valueOrEmpty(htmlContent));
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            String tagName = MediaPayloads.valueOrEmpty(matcher.group(1)).toLowerCase(Locale.ROOT);
            String openingTag = "<" + matcher.group(1) + matcher.group(3) + ">";
            ObjectNode image = inlineImageFromOpeningTag(openingTag);
            String status = htmlAttributeValue(openingTag, "data-image-status").strip().toLowerCase(Locale.ROOT);
            String visibleText = htmlToText(matcher.group());
            String replacement;
            if ("failed".equals(status) || looksLikeProviderErrorText(visibleText)) {
                replacement = inlineImageFailedBlock(image, visibleText);
            } else {
                String outputTag = "section".equals(tagName) ? "p" : tagName;
                String normalizedOpening = normalizeInlineImageSlotOpeningTag(openingTag, image);
                normalizedOpening = renameHtmlOpeningTag(normalizedOpening, outputTag);
                replacement = normalizedOpening + matcher.group(4) + "</" + outputTag + ">";
            }
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(buffer);
        return buffer.toString();
    }

    /**
     * 规范化 figure 形态的已生成正文配图。
     *
     * @param htmlContent 正文 HTML
     * @return 规范化后的正文 HTML
     */
    private String normalizeGeneratedInlineFigures(String htmlContent) {
        Matcher matcher = GENERATED_INLINE_FIGURE_PATTERN.matcher(MediaPayloads.valueOrEmpty(htmlContent));
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            String openingTag = "<figure" + matcher.group(2) + ">";
            ObjectNode image = inlineImageFromOpeningTag(openingTag);
            String innerHtml = normalizeFigcaptionElements(matcher.group(3));
            String normalizedOpening = "<p" + matcher.group(2) + ">";
            normalizedOpening = normalizeGeneratedInlineImageOpeningTag(normalizedOpening, image);
            normalizedOpening = ensureHtmlAttributeDefault(normalizedOpening, "style", "margin:18px 0;text-align:center;");
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(normalizedOpening + innerHtml + "</p>"));
        }
        matcher.appendTail(buffer);
        return buffer.toString();
    }

    /**
     * 把 figure 内的 figcaption 归一成编辑器可识别的图注 span。
     *
     * @param htmlContent 正文 HTML
     * @return 规范化后的正文 HTML
     */
    private String normalizeFigcaptionElements(String htmlContent) {
        Matcher matcher = FIGCAPTION_PATTERN.matcher(MediaPayloads.valueOrEmpty(htmlContent));
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            String openingTag = "<span" + matcher.group(1) + ">";
            openingTag = ensureHtmlAttributeDefault(openingTag, "style", "display:block;margin-top:6px;color:#64748b;font-size:12px;line-height:1.6;");
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(openingTag + matcher.group(2) + "</span>"));
        }
        matcher.appendTail(buffer);
        return buffer.toString();
    }

    /**
     * 规范化已生成正文配图节点的系统属性。
     *
     * @param htmlContent 正文 HTML
     * @return 规范化后的正文 HTML
     */
    private String normalizeGeneratedInlineImageElements(String htmlContent) {
        Matcher matcher = GENERATED_INLINE_IMAGE_ELEMENT_PATTERN.matcher(MediaPayloads.valueOrEmpty(htmlContent));
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            String tagName = MediaPayloads.valueOrEmpty(matcher.group(1)).toLowerCase(Locale.ROOT);
            if ("figure".equals(tagName)) {
                matcher.appendReplacement(buffer, Matcher.quoteReplacement(matcher.group()));
                continue;
            }
            String openingTag = "<" + matcher.group(1) + matcher.group(3) + ">";
            ObjectNode image = inlineImageFromOpeningTag(openingTag);
            String normalizedOpening = normalizeGeneratedInlineImageOpeningTag(openingTag, image);
            normalizedOpening = renameHtmlOpeningTag(normalizedOpening, tagName);
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(normalizedOpening + matcher.group(4) + "</" + tagName + ">"));
        }
        matcher.appendTail(buffer);
        return buffer.toString();
    }

    /**
     * 给正文配图占位开始标签补齐系统属性。
     *
     * @param openingTag 开始标签
     * @param image      配图上下文
     * @return 补齐后的开始标签
     */
    private String normalizeInlineImageSlotOpeningTag(String openingTag, ObjectNode image) {
        String tag = upsertHtmlAttribute(openingTag, "data-template-block", "image");
        tag = upsertHtmlAttribute(tag, "data-ww-source", "template-asset");
        return ensureImagePlanAnchorAttrsOnOpeningTag(tag, image);
    }

    /**
     * 给已生成正文配图开始标签补齐系统属性。
     *
     * @param openingTag 开始标签
     * @param image      配图上下文
     * @return 补齐后的开始标签
     */
    private String normalizeGeneratedInlineImageOpeningTag(String openingTag, ObjectNode image) {
        String tag = upsertHtmlAttribute(openingTag, "data-template-block", "image");
        tag = upsertHtmlAttribute(tag, "data-ww-source", "template-asset");
        return ensureImagePlanAnchorAttrsOnOpeningTag(tag, image);
    }

    /**
     * 给图片节点开始标签补齐规划锚点属性。
     *
     * @param openingTag 开始标签
     * @param image      配图上下文
     * @return 补齐后的开始标签
     */
    private String ensureImagePlanAnchorAttrsOnOpeningTag(String openingTag, ObjectNode image) {
        String imageId = safeImageId(MediaPayloads.valueOrEmpty(image == null ? "" : image.get("image_id")), 1);
        String sectionId = safePlanAnchorId(firstNotBlank(
                image == null ? "" : image.get("plan_section_id"),
                image == null ? "" : image.get("section_id"),
                image == null ? "" : image.get("anchor_id")
        ));
        int sectionIndex = positiveInt(firstNotBlank(
                image == null ? "" : image.get("insert_after_section_index"),
                image == null ? "" : image.get("section_index")
        ), 0);
        String tag = MediaPayloads.valueOrEmpty(openingTag);
        if (!sectionId.isBlank()) {
            tag = upsertHtmlAttribute(tag, "data-plan-section-id", sectionId);
        }
        if (sectionIndex > 0) {
            tag = upsertHtmlAttribute(tag, "data-plan-section-index", String.valueOf(sectionIndex));
        }
        tag = upsertHtmlAttribute(tag, "data-plan-anchor-role", "image");
        tag = upsertHtmlAttribute(tag, "data-plan-anchor-id", imagePlanAnchorId(imageId, sectionId, sectionIndex));
        return tag;
    }

    /**
     * 从图片节点开始标签还原配图上下文。
     *
     * @param openingTag 开始标签
     * @return 配图上下文
     */
    private ObjectNode inlineImageFromOpeningTag(String openingTag) {
        ObjectNode image = objectNode();
        image.put("image_id", safeImageId(firstNotBlank(htmlAttributeValue(openingTag, "data-image-id"), "img_1"), 1));
        image.put("caption", htmlAttributeValue(openingTag, "data-image-caption"));
        image.put("alt", htmlAttributeValue(openingTag, "data-image-alt"));
        image.put("prompt", htmlAttributeValue(openingTag, "data-image-prompt"));
        image.put("role", htmlAttributeValue(openingTag, "data-image-role"));
        image.put("plan_section_id", safePlanAnchorId(htmlAttributeValue(openingTag, "data-plan-section-id")));
        String sectionIndex = htmlAttributeValue(openingTag, "data-plan-section-index");
        image.put("section_index", sectionIndex);
        image.put("insert_after_section_index", sectionIndex);
        return image;
    }

    /**
     * 修改 HTML 开始标签名称。
     *
     * @param openingTag 开始标签
     * @param tagName    新标签名
     * @return 修改后的开始标签
     */
    private String renameHtmlOpeningTag(String openingTag, String tagName) {
        String safeTagName = MediaPayloads.valueOrEmpty(tagName).toLowerCase(Locale.ROOT);
        if (safeTagName.isBlank()) {
            return openingTag;
        }
        return MediaPayloads.valueOrEmpty(openingTag).replaceFirst("(?is)^<\\s*[a-z0-9]+", "<" + safeTagName);
    }

    /**
     * 在属性为空时写入默认属性值。
     *
     * @param openingTag 开始标签
     * @param name       属性名
     * @param value      默认值
     * @return 处理后的开始标签
     */
    private String ensureHtmlAttributeDefault(String openingTag, String name, String value) {
        if (!htmlAttributeValue(openingTag, name).isBlank()) {
            return openingTag;
        }
        return upsertHtmlAttribute(openingTag, name, value);
    }

    /**
     * 清理正文所有配图节点附近的孤立短图注。
     *
     * @param htmlContent 正文 HTML
     * @return 清理后的正文 HTML
     */
    private String cleanAllInlineImageCaptionLeaks(String htmlContent) {
        String result = MediaPayloads.valueOrEmpty(htmlContent);
        java.util.LinkedHashSet<String> handled = new java.util.LinkedHashSet<>();
        for (ObjectNode image : inlineImageNodesFromHtml(result)) {
            String imageId = MediaPayloads.valueOrEmpty(image.get("image_id"));
            if (imageId.isBlank() || !handled.add(imageId)) {
                continue;
            }
            result = removeNearbyInlineImageCaptionLeaks(result, image);
        }
        return result;
    }

    /**
     * 读取正文中已有的配图节点上下文。
     *
     * @param htmlContent 正文 HTML
     * @return 配图上下文列表
     */
    private List<ObjectNode> inlineImageNodesFromHtml(String htmlContent) {
        List<ObjectNode> images = new ArrayList<>();
        Matcher matcher = INLINE_IMAGE_OPENING_TAG_PATTERN.matcher(MediaPayloads.valueOrEmpty(htmlContent));
        while (matcher.find()) {
            ObjectNode image = inlineImageFromOpeningTag(matcher.group());
            if (!MediaPayloads.valueOrEmpty(image.get("image_id")).isBlank()) {
                images.add(image);
            }
        }
        return images;
    }

    /**
     * 判断文本是否像图片服务错误内容。
     *
     * @param value 原始文本
     * @return 像服务错误时返回 true
     */
    private boolean looksLikeProviderErrorText(String value) {
        return INLINE_IMAGE_PROVIDER_ERROR_PATTERN.matcher(MediaPayloads.valueOrEmpty(value)).find();
    }

    /**
     * 持久化文章 HTML 正文。
     *
     * @param articleId   文章 ID
     * @param htmlContent HTML 正文
     */
    private void persistArticleHtml(Long articleId, String htmlContent) {
        String normalizedHtml = normalizeGeneratedInlineImageBlocks(htmlContent);
        String visibleText = htmlToText(normalizedHtml);
        contentApplicationService.updateArticleHtml(
                articleId,
                normalizedHtml,
                articleEditorService.htmlToMarkdown(normalizedHtml),
                safeDigest(visibleText)
        );
    }

    /**
     * 通知正文配图进度。
     *
     * @param progressSink 进度回调
     * @param htmlContent  当前正文 HTML
     * @param result       当前结果
     */
    private void notifyInlineImageProgress(InlineImageProgressSink progressSink, String htmlContent, ObjectNode result) {
        if (progressSink != null) {
            progressSink.onUpdate(htmlContent, inlineImageGenerationResult(result, htmlContent));
        }
    }

    /**
     * 把对象解析为布尔值。
     *
     * @param value 原始值
     * @return 布尔值；无法判断时返回 null
     */
    private Boolean boolValue(Object value) {
        String text = MediaPayloads.text(value).toLowerCase(Locale.ROOT);
        if (text.isBlank()) {
            return null;
        }
        if (Set.of("1", "true", "yes", "on", "启用").contains(text)) {
            return true;
        }
        if (Set.of("0", "false", "no", "off", "关闭").contains(text)) {
            return false;
        }
        return null;
    }

    /**
     * 返回第一个非空文本。
     *
     * @param values 候选值
     * @return 非空文本
     */
    private String firstNotBlank(Object... values) {
        for (Object value : values) {
            String text = MediaPayloads.text(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private String text(Object value) {
        return MediaPayloads.text(value);
    }

    /**
     * 生成安全图片规划 ID。
     *
     * @param value 原始 ID
     * @param index 默认序号
     * @return 安全 ID
     */
    private String safeImageId(String value, int index) {
        String normalized = MediaPayloads.blankDefault(value, "img_" + index)
                .replaceAll("[^A-Za-z0-9_-]+", "_")
                .replaceAll("^_+", "")
                .replaceAll("_+$", "");
        return normalized.isBlank() ? "img_" + index : normalized;
    }

    /**
     * 生成安全的规划锚点 ID。
     *
     * @param value 原始 ID
     * @return 安全锚点 ID
     */
    private String safePlanAnchorId(Object value) {
        String normalized = MediaPayloads.valueOrEmpty(value)
                .replaceAll("[^A-Za-z0-9_-]+", "_")
                .replaceAll("^_+", "")
                .replaceAll("_+$", "");
        return clipText(normalized, 64);
    }

    /**
     * 将文本解析为正整数。
     *
     * @param value        原始值
     * @param defaultValue 默认值
     * @return 正整数
     */
    private int positiveInt(Object value, int defaultValue) {
        try {
            int parsed = Integer.parseInt(MediaPayloads.text(value));
            return parsed > 0 ? parsed : defaultValue;
        } catch (Exception ignored) {
            return defaultValue;
        }
    }

    /**
     * 从提示词提取可展示的图注。
     *
     * @param prompt 图片提示词
     * @param limit  最大长度
     * @return 图注
     */
    private String captionFromPrompt(String prompt, int limit) {
        String text = clipText(MediaPayloads.valueOrEmpty(prompt).replaceAll("\\s+", " ").strip(), 220);
        if (text.isBlank()) {
            return "";
        }
        for (String regex : List.of(
                "(?:这张图|图片|插图)?\\s*(?:帮助读者理解|用于说明|用于展示|展示|说明|呈现)\\s*([^，,。；;：:\\n]{4,60})",
                "段落关键点[：:]\\s*([^，,。；;\\n]{4,60})"
        )) {
            Matcher matcher = Pattern.compile(regex).matcher(text);
            if (matcher.find()) {
                String caption = cleanImageCaption(matcher.group(1), limit);
                if (!caption.isBlank()) {
                    return caption;
                }
            }
        }
        for (String chunk : text.split("[，,。；;\\n]")) {
            String part = MediaPayloads.valueOrEmpty(chunk).strip();
            if (part.isBlank() || IMAGE_CAPTION_PROMPT_DETAIL_PATTERN.matcher(part).find()) {
                continue;
            }
            String caption = cleanImageCaption(part, limit);
            if (!caption.isBlank()) {
                return caption;
            }
        }
        return "";
    }

    /**
     * 清理图注中的占位词和提示词细节。
     *
     * @param value 原始图注
     * @param limit 最大长度
     * @return 清理后的图注
     */
    private String cleanImageCaption(Object value, int limit) {
        String text = clipText(MediaPayloads.valueOrEmpty(value).replaceAll("\\s+", " ").strip(), Math.max(0, limit));
        if (text.isBlank() || imageCaptionPlaceholder(text)) {
            return "";
        }
        text = text.replaceFirst("^[\\[【]?\\s*(?:正文\\s*)?(?:插图|配图|图片)\\s*\\d*\\s*[：:]\\s*", "").strip();
        if (text.isBlank() || imageCaptionPlaceholder(text)) {
            return "";
        }
        List<String> kept = new ArrayList<>();
        for (String chunk : text.split("[，,；;。]\\s*")) {
            String part = MediaPayloads.valueOrEmpty(chunk).strip();
            if (!part.isBlank() && !IMAGE_CAPTION_PROMPT_DETAIL_PATTERN.matcher(part).find()) {
                kept.add(part);
            }
        }
        if (!kept.isEmpty()) {
            text = String.join("，", kept);
        }
        text = text.replaceFirst("^(?:用于|用来|主要)?(?:展示|说明|呈现|解释|表达)(?:这张图|本文|本段)?[：:，,]?\\s*", "").strip();
        text = text.replaceAll("^[ ，,；;。]+|[ ，,；;。]+$", "");
        return imageCaptionPlaceholder(text) ? "" : clipText(text, limit);
    }

    /**
     * 判断图注是否只是占位词。
     *
     * @param value 图注
     * @return 是占位词时返回 true
     */
    private boolean imageCaptionPlaceholder(String value) {
        String key = MediaPayloads.valueOrEmpty(value)
                .replaceAll("[\\s，,。；;：:、！!？?（）()《》“”\"'·\\-—_]+", "")
                .toLowerCase(Locale.ROOT);
        return IMAGE_CAPTION_PLACEHOLDERS.contains(key);
    }

    /**
     * 提取 HTML 可见文本。
     *
     * @param html HTML 片段
     * @return 可见文本
     */
    private String htmlToText(String html) {
        String withoutScript = HTML_SCRIPT_STYLE_PATTERN.matcher(MediaPayloads.valueOrEmpty(html)).replaceAll(" ");
        String withBreaks = withoutScript
                .replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)</p\\s*>", "\n")
                .replaceAll("(?i)</h[1-6]\\s*>", "\n")
                .replaceAll("(?i)</li\\s*>", "\n");
        String stripped = HTML_TAG_PATTERN.matcher(withBreaks).replaceAll(" ");
        return stripped.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replaceAll("[ \\t\\x0B\\f\\r]+", " ")
                .replaceAll("\\n\\s+", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .strip();
    }

    /**
     * 读取正则第一个捕获分组。
     *
     * @param value   原始文本
     * @param pattern 正则表达式
     * @return 捕获分组文本
     */
    private String firstRegexGroup(String value, String pattern) {
        Matcher matcher = Pattern.compile(pattern).matcher(MediaPayloads.valueOrEmpty(value));
        return matcher.find() && matcher.groupCount() >= 1 ? MediaPayloads.valueOrEmpty(matcher.group(1)) : "";
    }

    /**
     * 读取 HTML 开始标签中的指定属性值。
     *
     * @param openingTag HTML 开始标签
     * @param name       属性名
     * @return 属性值
     */
    private String htmlAttributeValue(String openingTag, String name) {
        String attrName = MediaPayloads.valueOrEmpty(name);
        if (attrName.isBlank()) {
            return "";
        }
        Matcher matcher = Pattern.compile("(?is)\\s+" + Pattern.quote(attrName) + "\\s*=\\s*([\"'])(.*?)\\1")
                .matcher(MediaPayloads.valueOrEmpty(openingTag));
        return matcher.find() ? MediaPayloads.valueOrEmpty(matcher.group(2)) : "";
    }

    /**
     * 生成用于图注相似度判断的紧凑文本键。
     *
     * @param value 原始文本
     * @return 归一化文本键
     */
    private String descriptorKey(Object value) {
        return MediaPayloads.valueOrEmpty(value)
                .replaceAll("[\\s，,。；;：:、！!？?（）()《》“”\"'·\\-—_]+", "")
                .strip()
                .toLowerCase(Locale.ROOT);
    }

    /**
     * 生成文本二元片段集合。
     *
     * @param value 原始文本
     * @return 二元片段集合
     */
    private Set<String> descriptorBigrams(String value) {
        String text = descriptorKey(value);
        Set<String> result = new java.util.LinkedHashSet<>();
        if (text.length() < 2) {
            return result;
        }
        for (int i = 0; i < text.length() - 1; i++) {
            result.add(text.substring(i, i + 2));
        }
        return result;
    }

    /**
     * 截断文本。
     *
     * @param value 原始文本
     * @param limit 最大长度
     * @return 截断后的文本
     */
    private String clipText(Object value, int limit) {
        String text = MediaPayloads.valueOrEmpty(value).strip();
        return text.length() <= limit ? text : text.substring(0, Math.max(0, limit));
    }

    /**
     * 转义 HTML 属性和值。
     *
     * @param value 原始文本
     * @return 转义文本
     */
    private String htmlEscape(Object value) {
        return HtmlUtils.htmlEscape(MediaPayloads.valueOrEmpty(value));
    }

    /**
     * 按字节上限生成文章摘要。
     *
     * @param text 原始文本
     * @return 摘要文本
     */
    private String safeDigest(String text) {
        String normalized = MediaPayloads.valueOrEmpty(text).replaceAll("\\s+", " ").strip();
        if (normalized.isBlank()) {
            return "";
        }
        byte[] bytes = normalized.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (bytes.length <= DIGEST_MAX_BYTES) {
            return normalized;
        }
        String ellipsis = "...";
        int limit = Math.max(0, DIGEST_MAX_BYTES - ellipsis.getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
        StringBuilder builder = new StringBuilder();
        int used = 0;
        for (int i = 0; i < normalized.length(); i++) {
            String ch = String.valueOf(normalized.charAt(i));
            int size = ch.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            if (used + size > limit) {
                break;
            }
            builder.append(ch);
            used += size;
        }
        return builder.toString().strip() + ellipsis;
    }

    /**
     * 保存发布封面文件。
     *
     * @param user      当前用户引用
     * @param article   文章媒体上下文
     * @param coverFile 封面文件
     * @return 保存后的对象存储 Key；未上传时返回空字符串
     * @throws IOException 文件写入失败时抛出
     */
    public String saveCoverUpload(UserRefDTO user, ArticleMediaContextDTO article, MultipartFile coverFile) throws IOException {
        if (coverFile == null || coverFile.isEmpty()) {
            return "";
        }
        String suffix = normalizedImageSuffix(coverFile);
        if (suffix.isBlank()) {
            suffix = ".jpg";
        }
        String category = article == null || article.articleId() == null ? "articleCoverUpload" : "articleCoverUpload-" + article.articleId();
        return storeUploadMedia(
                user,
                coverFile,
                category,
                suffix,
                MediaPayloads.blankDefault(coverFile.getContentType(), "image/" + suffix.substring(1))
        ).storageKey();
    }

    /**
     * 存储上传媒体，不在 API 本地磁盘长期落盘。
     *
     * @param user         当前用户引用
     * @param image        上传图片
     * @param category     媒体分类
     * @param suffix       文件后缀
     * @param contentType  内容类型
     * @return 已存储媒体
     * @throws IOException 上传文件读取失败时抛出
     */
    private StoredArticleMedia storeUploadMedia(UserRefDTO user, MultipartFile image, String category, String suffix, String contentType) throws IOException {
        byte[] bytes = image.getBytes();
        String stem = safeFileStem(image.getOriginalFilename());
        String fileName = FILE_TIME_FORMATTER.format(LocalDateTime.now()) + "-" + stem + "-" + UUID.randomUUID().toString().substring(0, 8) + suffix;
        return storeMediaBytes(user, category, fileName, bytes, contentType);
    }

    /**
     * 存储模型生成的正文图片，不在 API 本地磁盘长期落盘。
     *
     * @param user       当前用户引用
     * @param articleId  文章 ID
     * @param imageBytes 图片二进制
     * @param category   媒体分类
     * @return 已存储媒体
     * @throws IOException 图片解析或编码失败时抛出
     */
    private StoredArticleMedia storeGeneratedImage(UserRefDTO user, Long articleId, byte[] imageBytes, String category) throws IOException {
        String fileName = "article-" + articleId + "-inline-" + INLINE_IMAGE_TIME_FORMATTER.format(LocalDateTime.now()) + "-" + UUID.randomUUID().toString().substring(0, 8) + ".png";
        byte[] normalizedBytes = exactImagePng(imageBytes, INLINE_IMAGE_OUTPUT_WIDTH, INLINE_IMAGE_OUTPUT_HEIGHT);
        return storeMediaBytes(user, category, fileName, normalizedBytes, "image/png");
    }

    /**
     * 存储模型生成的封面图片，不在 API 本地磁盘长期落盘。
     *
     * @param user       当前用户引用
     * @param articleId  文章 ID
     * @param imageBytes 图片二进制
     * @param category   媒体分类
     * @return 已存储媒体
     * @throws IOException 图片解析或编码失败时抛出
     */
    private StoredArticleMedia storeGeneratedCover(UserRefDTO user, Long articleId, byte[] imageBytes, String category) throws IOException {
        LocalDateTime utcNow = LocalDateTime.ofInstant(Instant.now(), ZoneOffset.UTC);
        String fileName = "article-" + articleId + "-" + FILE_TIME_FORMATTER.format(utcNow) + ".png";
        byte[] normalizedBytes = exactImagePng(imageBytes, COVER_OUTPUT_WIDTH, COVER_OUTPUT_HEIGHT);
        return storeMediaBytes(user, category, fileName, normalizedBytes, "image/png");
    }

    /**
     * 返回文章媒体的对象存储地址。
     *
     * @param user        当前用户引用
     * @param category    媒体分类
     * @param fileName    文件名
     * @param bytes       媒体字节
     * @param contentType 内容类型
     * @return 已存储媒体
     */
    private StoredArticleMedia storeMediaBytes(UserRefDTO user, String category, String fileName, byte[] bytes, String contentType) {
        Long workspaceId = null;
        if (user != null && user.userId() != null) {
            workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name());
        }
        MediaStorageService.StoredMedia stored = mediaStorageService.storeMediaBytes(workspaceId, category, fileName, bytes, contentType);
        return new StoredArticleMedia(fileName, stored.storageKey(), stored.publicUrl());
    }

    /**
     * 将模型返回图片按目标比例居中裁剪并缩放为固定尺寸。
     *
     * @param imageBytes 原始图片二进制
     * @param targetWidth 目标宽度
     * @param targetHeight 目标高度
     * @return 固定尺寸 PNG 二进制
     * @throws IOException 图片解析或编码失败时抛出
     */
    private byte[] exactImagePng(byte[] imageBytes, int targetWidth, int targetHeight) throws IOException {
        if (imageBytes == null || imageBytes.length == 0) {
            throw new IOException("图片服务没有返回图片内容");
        }
        BufferedImage source = ImageIO.read(new ByteArrayInputStream(imageBytes));
        if (source == null) {
            throw new IOException("图片服务没有返回可读取的图片内容");
        }
        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();
        if (sourceWidth <= 0 || sourceHeight <= 0) {
            throw new IOException("图片服务返回的图片尺寸不合法");
        }
        double targetRatio = (double) targetWidth / targetHeight;
        double sourceRatio = (double) sourceWidth / sourceHeight;
        int cropX = 0;
        int cropY = 0;
        int cropWidth = sourceWidth;
        int cropHeight = sourceHeight;
        if (sourceRatio > targetRatio) {
            cropWidth = (int) Math.round(sourceHeight * targetRatio);
            cropX = Math.max(0, (sourceWidth - cropWidth) / 2);
        } else if (sourceRatio < targetRatio) {
            cropHeight = (int) Math.round(sourceWidth / targetRatio);
            cropY = Math.max(0, (sourceHeight - cropHeight) / 2);
        }
        int targetType = source.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage target = new BufferedImage(targetWidth, targetHeight, targetType);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.drawImage(
                    source,
                    0,
                    0,
                    targetWidth,
                    targetHeight,
                    cropX,
                    cropY,
                    cropX + Math.min(cropWidth, sourceWidth - cropX),
                    cropY + Math.min(cropHeight, sourceHeight - cropY),
                    null
            );
        } finally {
            graphics.dispose();
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(target, "png", output);
        return output.toByteArray();
    }

    /**
     * 构造正文插图图片提示词。
     *
     * @param article    文章媒体上下文
     * @param account    公众号账号
     * @param promptHint 用户图片要求
     * @return 图片提示词
     */
    private String inlineImagePrompt(ArticleMediaContextDTO article, PlatformAccountShellDTO account, String promptHint) {
        return "微信公众号正文内插图，16:9 横版。文章标题《" + MediaPayloads.valueOrEmpty(article.title()) + "》只作为背景，不要只按标题发散。"
                + " 账号主题：" + accountTopics(account) + "。"
                + " 风格：" + (account == null ? "" : MediaPayloads.valueOrEmpty(account.getStyleProfile())) + "。"
                + " 图片要求：" + promptHint + "。"
                + " 画面必须贴合正文插入位置的上下文和段落论点，优先表现具体事实、对象、关系、场景或对比；"
                + " 必须让读者获得文章内容相关的信息增量；不要生成抽象科技背景、泛泛概念海报、空洞光影矩阵、无关人物、文字、水印、二维码或界面截图。";
    }

    /**
     * 构造文章封面图片提示词。
     *
     * @param effectiveTitle 发布标题
     * @param account        公众号账号
     * @param promptHint     用户补充要求
     * @return 图片提示词
     */
    private String coverPrompt(String effectiveTitle, PlatformAccountShellDTO account, String promptHint) {
        String extra = MediaPayloads.valueOrEmpty(promptHint);
        if (extra.isBlank()) {
            extra = "默认围绕标题本身生成，适合中文科技/商业公众号封面，干净、醒目、可读，不要人物，不要文字堆砌。";
        }
        return "微信公众号封面图，固定尺寸 900x383，严格按 900:383 横向画布构图，画面必须铺满整个画布，不要左右补边、不要模糊边带、不要外框，适合标题《" + effectiveTitle + "》。"
                + " 所有中文标题、图表、主体物必须完整可见，距离画布上下左右边缘至少 8%，不要贴边、不要出血、不要被裁切。"
                + " 账号主题：" + accountTopics(account) + "。"
                + " 风格：" + (account == null ? "" : MediaPayloads.valueOrEmpty(account.getStyleProfile())) + "。"
                + " 额外要求：" + extra;
    }

    /**
     * 返回账号主题方向文本。
     *
     * @param account 公众号账号
     * @return 主题方向
     */
    private String accountTopics(PlatformAccountShellDTO account) {
        if (account == null) {
            return "";
        }
        List<String> rows = new ArrayList<>();
        for (String text : account.getTopics() == null ? List.<String>of() : account.getTopics()) {
            if (!text.isBlank()) {
                rows.add(text);
            }
            if (rows.size() >= 4) {
                break;
            }
        }
        return String.join("、", rows);
    }

    /**
     * 解析并校验图片文件后缀。
     *
     * @param image 图片文件
     * @return 图片后缀
     */
    private String normalizedImageSuffix(MultipartFile image) {
        String suffix = suffixFromName(image.getOriginalFilename());
        if (suffix.isBlank()) {
            suffix = suffixFromContentType(image.getContentType());
        }
        return IMAGE_SUFFIXES.contains(suffix) ? suffix : "";
    }

    /**
     * 从文件名解析后缀。
     *
     * @param fileName 文件名
     * @return 文件后缀
     */
    private String suffixFromName(String fileName) {
        String text = MediaPayloads.valueOrEmpty(fileName).trim();
        int dot = text.lastIndexOf('.');
        if (dot < 0 || dot == text.length() - 1) {
            return "";
        }
        String suffix = text.substring(dot).toLowerCase(Locale.ROOT);
        return suffix.matches("\\.[a-z0-9]{1,8}") ? normalizeJpegSuffix(suffix) : "";
    }

    /**
     * 从 Content-Type 解析图片后缀。
     *
     * @param contentType Content-Type
     * @return 文件后缀
     */
    private String suffixFromContentType(String contentType) {
        return switch (MediaPayloads.valueOrEmpty(contentType).toLowerCase(Locale.ROOT)) {
            case "image/jpeg", "image/jpg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/gif" -> ".gif";
            case "image/webp" -> ".webp";
            case "image/bmp" -> ".bmp";
            default -> "";
        };
    }

    /**
     * 归一化 JPEG 后缀。
     *
     * @param suffix 原后缀
     * @return 归一化后缀
     */
    private String normalizeJpegSuffix(String suffix) {
        return ".jpe".equals(suffix) || ".jpeg".equals(suffix) ? ".jpg" : suffix;
    }

    /**
     * 构造安全文件名主干。
     *
     * @param originalFilename 原始文件名
     * @return 文件名主干
     */
    private String safeFileStem(String originalFilename) {
        String fileName = MediaPayloads.blankDefault(originalFilename, "upload");
        int dot = fileName.lastIndexOf('.');
        String stem = dot > 0 ? fileName.substring(0, dot) : fileName;
        String safe = SAFE_STEM_PATTERN.matcher(stem.trim().toLowerCase(Locale.ROOT)).replaceAll("-");
        safe = safe.replaceAll("-{2,}", "-").replaceAll("^-+", "").replaceAll("-+$", "");
        return safe.isBlank() ? "upload" : safe;
    }

    /**
     * 校验文章是否属于当前工作区。
     *
     * @param userId     用户 ID
     * @param articleId  文章 ID
     * @return 工作区校验结果
     */
    private WorkspaceArticleResult resolveWorkspaceArticle(Long userId, Long articleId) {
        ArticleMediaContextDTO article = contentApplicationService.findOwnedArticleMediaContext(userId, articleId);
        if (article == null) {
            return new WorkspaceArticleResult(null, Code.ARTICLE_NOT_FOUND);
        }
        PlatformAccountShellDTO activeAccount = platformAccountService.activeShell(userId);
        if (activeAccount == null) {
            return new WorkspaceArticleResult(null, Code.ACCOUNT_NOT_BOUND);
        }
        if (!Objects.equals(article.accountId(), activeAccount.getId())) {
            return new WorkspaceArticleResult(null, Code.NOT_OPERATE_OTHERS);
        }
        return new WorkspaceArticleResult(article, Code.SUCCESS);
    }

    private PlatformAccountShellDTO platformAccount(Long platformAccountId, Long userId) {
        if (platformAccountId == null) {
            return null;
        }
        try {
            return platformAccountService.shellById(userId, platformAccountId);
        } catch (BusinessException ignored) {
            return null;
        }
    }

    /**
     * 构造错误动作响应。
     *
     * @return 动作响应
     */
    private OperationResult failure(Code code) {
        Code resolved = code == null ? Code.PARAM_VERIFY_FAILED : code;
        return new OperationResult(resolved, OBJECT_MAPPER.createObjectNode(), resolved.getMessage());
    }

    /**
     * 将内部 JSON payload 收敛为 typed 动作结果。
     *
     * @param payload    内部动作 payload
     * @return typed 动作结果
     */
    OperationResult operationResult(JsonNode payload) {
        return new OperationResult(Code.SUCCESS, payload);
    }

    OperationResult operationResult(Code code, JsonNode payload, String message) {
        return new OperationResult(code, payload, message);
    }

    private JsonNode actionPayload(OperationResult result) {
        return result == null ? OBJECT_MAPPER.createObjectNode() : result.payload();
    }

    private ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    private ObjectNode objectNode(JsonNode node) {
        return node != null && node.isObject() ? (ObjectNode) node : objectNode();
    }

    private ArrayNode arrayNode() {
        return OBJECT_MAPPER.createArrayNode();
    }

    private ObjectNode objectAt(JsonNode root, String key) {
        if (root == null || root.isNull() || key == null) {
            return null;
        }
        JsonNode value = root.get(key);
        return value != null && value.isObject() ? (ObjectNode) value : null;
    }

    private ObjectNode objectAt(ArrayNode array, int index) {
        if (array == null || index < 0 || index >= array.size()) {
            return objectNode();
        }
        JsonNode value = array.get(index);
        return value != null && value.isObject() ? (ObjectNode) value : objectNode();
    }

    private ArrayNode arrayAt(JsonNode root, String key) {
        if (root == null || root.isNull() || key == null) {
            return null;
        }
        JsonNode value = root.get(key);
        return value != null && value.isArray() ? (ArrayNode) value : null;
    }

    private int intAt(JsonNode root, String key) {
        if (root == null || root.isNull() || key == null) {
            return 0;
        }
        JsonNode value = root.get(key);
        if (value == null || value.isNull()) {
            return 0;
        }
        if (value.isNumber()) {
            return value.asInt();
        }
        try {
            return Integer.parseInt(value.asText(""));
        } catch (Exception ignored) {
            return 0;
        }
    }

    private String textAt(JsonNode root, String key) {
        if (root == null || root.isNull() || key == null) {
            return "";
        }
        return MediaPayloads.valueOrEmpty(root.get(key));
    }

    private boolean arrayContainsText(ArrayNode values, String text) {
        if (values == null) {
            return false;
        }
        for (JsonNode value : values) {
            if (Objects.equals(MediaPayloads.valueOrEmpty(value), text)) {
                return true;
            }
        }
        return false;
    }

    private String nodeText(JsonNode root, String key) {
        if (root == null || root.isNull() || key == null) {
            return "";
        }
        JsonNode value = root.get(key);
        if (value == null || value.isNull()) {
            return "";
        }
        return value.isTextual() ? value.asText() : value.asText("");
    }

    private Boolean nodeBoolean(JsonNode root, String key) {
        if (root == null || root.isNull() || key == null) {
            return null;
        }
        JsonNode value = root.get(key);
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        return boolValue(value.asText(""));
    }

    private UserRefDTO requireUser(Long userId) {
        return userId == null ? null : userApplicationService.userRef(userId);
    }

    /**
     * 将正文配图生成表单转换为当前服务内部请求。
     *
     * @param form 正文配图生成表单
     * @return 内部请求
     */
    InlineImageGenerateRequest inlineImageGenerateRequest(ArticleInlineImageGenerateForm form) {
        return form == null ? InlineImageGenerateRequest.empty() : new InlineImageGenerateRequest(form.getPromptHint());
    }

    /**
     * 转换正文图片响应。
     *
     * @param result 服务动作结果
     * @return typed 正文图片响应
     */
    ArticleImageVO toImage(OperationResult result) {
        JsonNode payload = actionPayload(result);
        return ArticleImageVO.builder()
                .ok(Boolean.TRUE.equals(nodeBoolean(payload, "ok")))
                .url(nodeText(payload, "url"))
                .name(nodeText(payload, "name"))
                .message(nodeText(payload, "message"))
                .build();
    }

    /**
     * 读取媒体动作提示文案。
     *
     * @param result 服务动作结果
     * @return 提示文案
     */
    String actionMessage(OperationResult result) {
        if (result == null) {
            return "";
        }
        String message = MediaPayloads.valueOrEmpty(result.message());
        return message.isBlank() ? nodeText(actionPayload(result), "message") : message;
    }

    private ArticleMediaResult<ArticleImageVO> toImageResult(OperationResult result) {
        Code code = result == null ? Code.PARAM_VERIFY_FAILED : result.code();
        return new ArticleMediaResult<>(
                code,
                toImage(result),
                Code.SUCCESS.equals(code) ? actionMessage(result) : code.getMessage()
        );
    }

    /**
     * 动作接口响应结果。
     *
     * @param payload    lowerCamel 业务响应数据
     */
    record OperationResult(Code code, JsonNode payload, String message) {
        OperationResult {
            code = code == null ? Code.SUCCESS : code;
            payload = payload == null ? OBJECT_MAPPER.createObjectNode() : payload;
            message = MediaPayloads.valueOrEmpty(message);
        }

        OperationResult(Code code, JsonNode payload) {
            this(code, payload, "");
        }
    }

    /**
     * 正文配图生成内部请求。
     *
     * @param promptHint 图片生成补充要求
     */
    record InlineImageGenerateRequest(String promptHint) {

        static InlineImageGenerateRequest empty() {
            return new InlineImageGenerateRequest("");
        }
    }

    /**
     * 文章媒体 typed 动作响应。
     *
     * @param code         业务错误码
     * @param payload      typed 业务响应
     * @param message      提示文案
     * @param <T>          VO 类型
     */
    public record ArticleMediaResult<T>(
            Code code,
            T payload,
            String message
    ) {
        public ArticleMediaResult {
            code = code == null ? Code.SUCCESS : code;
            message = MediaPayloads.valueOrEmpty(message);
        }

        public boolean success() {
            return Code.SUCCESS.equals(code);
        }
    }

    /**
     * 工作区文章校验结果。
     *
     * @param article    文章媒体上下文
     * @param code       校验结果错误码
     */
    private record WorkspaceArticleResult(ArticleMediaContextDTO article, Code code) {
    }

    /**
     * 已存储文章媒体。
     *
     * @param fileName   文件名
     * @param storageKey 稳定对象 Key
     * @param publicUrl  客户端访问地址
     */
    private record StoredArticleMedia(String fileName, String storageKey, String publicUrl) {
    }

    /**
     * HTML 标题定位信息。
     *
     * @param heading 标题文本
     * @param start   起始位置
     * @param end     结束位置
     */
    private record HtmlHeading(String heading, int start, int end) {
    }

    /**
     * 正文配图上下文文本块。
     *
     * @param tagName    标签名
     * @param openingTag 开始标签
     * @param visibleText 可见文本
     * @param inlineImage 是否为正文配图节点
     */
    private record HtmlContextBlock(String tagName, String openingTag, String visibleText, boolean inlineImage) {
    }

    /**
     * HTML 元素在正文中的范围。
     *
     * @param tagName     标签名
     * @param openingTag  开始标签
     * @param innerHtml   内部 HTML
     * @param visibleText 可见文本
     * @param start       开始位置
     * @param end         结束位置
     */
    private record HtmlElementRange(String tagName, String openingTag, String innerHtml, String visibleText, int start, int end) {
    }

    /**
     * 单张正文配图生成结果。
     *
     * @param image 配图规划项
     * @param item  结果项
     */
    private record InlineImageGenerationOutcome(JsonNode image, JsonNode item) {
        InlineImageGenerationOutcome {
            image = image == null ? OBJECT_MAPPER.createObjectNode() : image;
            item = item == null ? OBJECT_MAPPER.createObjectNode() : item;
        }
    }

    /**
     * 正文配图进度回调。
     */
    public interface InlineImageProgressSink {

        /**
         * 接收正文配图进度。
         *
         * @param htmlContent 当前 HTML 正文
         * @param result      当前配图结果
         */
        void onUpdate(String htmlContent, InlineImageGenerationResult result);
    }
}
