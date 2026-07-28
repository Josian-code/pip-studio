package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.ai.service.TextModelRuntimeService;
import com.pip.studio.module.content.model.dto.ArticlePublishConfirmationSnapshotDTO;
import com.pip.studio.module.content.model.dto.ArticlePublishSnapshotDTO;
import com.pip.studio.module.content.model.form.ArticleCoverGenerateForm;
import com.pip.studio.module.publish.model.vo.PublishCoverClearVO;
import com.pip.studio.module.publish.model.vo.PublishConfirmationVO;
import com.pip.studio.module.publish.model.vo.PublishSuggestionVO;
import com.pip.studio.module.publish.model.vo.PublishJobSubmitVO;
import com.pip.studio.module.account.model.dto.PlatformAccountPublishCredentialDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.content.service.ArticleEditorService;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.publish.entity.TbPublishPackage;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * 发布确认服务，负责发布页数据、发布条件和封面状态维护。
 */
@Service
@RequiredArgsConstructor
public class PublishConfirmationService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * 已发布文章状态。
     */
    private static final String STATUS_PUBLISHED = "published";
    /**
     * 文章标题最小字符数。
     */
    private static final int ARTICLE_TITLE_MIN_CHARS = 20;
    /**
     * 文章标题最大字符数。
     */
    private static final int ARTICLE_TITLE_MAX_CHARS = 28;
    /**
     * 微信标题最大字符数。
     */
    private static final int WECHAT_TITLE_MAX_CHARS = 64;
    /**
     * 发布摘要最大字符数。
     */
    private static final int PUBLISH_SUMMARY_MAX_CHARS = 160;
    /**
     * 微信摘要最大字节数。
     */
    private static final int WECHAT_DIGEST_MAX_BYTES = 120;
    /**
     * 标题模型调用超时时间。
     */
    private static final int TITLE_MODEL_TIMEOUT_SECONDS = 90;
    /**
     * 摘要模型调用超时时间。
     */
    private static final int SUMMARY_MODEL_TIMEOUT_SECONDS = 60;
    /**
     * 发布确认页时间展示格式。
     */
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /**
     * HTML 中脚本和样式块匹配规则。
     */
    private static final Pattern HTML_SCRIPT_STYLE_PATTERN = Pattern.compile("(?is)<(script|style)[^>]*>.*?</\\1>");
    /**
     * HTML 标签清理匹配规则。
     */
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("(?is)<[^>]+>");
    /**
     * 标题开头包裹符号清理规则。
     */
    private static final Pattern LEADING_TITLE_WRAP_PATTERN = Pattern.compile("^[《“\"'「【]+");
    /**
     * 标题结尾包裹符号清理规则。
     */
    private static final Pattern TRAILING_TITLE_WRAP_PATTERN = Pattern.compile("[》”\"'」】]+$");

    private final UserService userService;
    private final PlatformAccountService platformAccountService;
    private final ArticleEditorService articleEditorService;
    private final ContentService contentApplicationService;
    private final TextModelRuntimeService textModelRuntimeService;
    private final PublishService publishApplicationService;
    private final WorkspaceService workspaceApplicationService;
    private final CommandService commandApplicationService;
    private final JobService jobApplicationService;
    private final ObjectStorageService objectStorageService;

    /**
     * 查询发布确认页 typed 响应。
     *
     * @param user      当前登录用户引用
     * @param articleId 文章 ID
     * @return typed 发布确认页动作结果
     */
    public PublishResult<PublishConfirmationVO> publishPage(UserRefDTO user, Long articleId) {
        return typedPublishResult(publishPayload(user, articleId), this::toPublishPage);
    }

    /**
     * 查询发布确认页 typed 响应。
     *
     * @param userId    当前登录用户 ID
     * @param articleId 文章 ID
     * @return typed 发布确认页动作结果
     */
    public PublishResult<PublishConfirmationVO> publishPage(Long userId, Long articleId) {
        UserRefDTO user = findUserRef(userId);
        return user == null
                ? typedPublishResult(failure(Code.USER_NOT_FOUND), this::toPublishPage)
                : publishPage(user, articleId);
    }

    /**
     * 查询文章标题候选 typed 响应。
     *
     * @param user      当前登录用户引用
     * @param articleId 文章 ID
     * @param force     是否强制重新生成
     * @return typed 发布建议动作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public PublishResult<PublishSuggestionVO> articleTitleCandidates(UserRefDTO user, Long articleId, boolean force) {
        return typedPublishResult(titleCandidates(user, articleId, force), this::toSuggestion);
    }

    /**
     * 查询文章标题候选 typed 响应。
     *
     * @param userId    当前登录用户 ID
     * @param articleId 文章 ID
     * @param force     是否强制重新生成
     * @return typed 发布建议动作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public PublishResult<PublishSuggestionVO> articleTitleCandidates(Long userId, Long articleId, boolean force) {
        UserRefDTO user = findUserRef(userId);
        return user == null
                ? typedPublishResult(failure(Code.USER_NOT_FOUND), this::toSuggestion)
                : articleTitleCandidates(user, articleId, force);
    }

    /**
     * 查询发布建议 typed 响应。
     *
     * @param user      当前登录用户引用
     * @param articleId 文章 ID
     * @param force     是否强制重新生成
     * @return typed 发布建议动作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public PublishResult<PublishSuggestionVO> articlePublishSuggestions(UserRefDTO user, Long articleId, boolean force) {
        return typedPublishResult(publishSuggestions(user, articleId, force), this::toSuggestion);
    }

    /**
     * 查询发布建议 typed 响应。
     *
     * @param userId    当前登录用户 ID
     * @param articleId 文章 ID
     * @param force     是否强制重新生成
     * @return typed 发布建议动作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public PublishResult<PublishSuggestionVO> articlePublishSuggestions(Long userId, Long articleId, boolean force) {
        UserRefDTO user = findUserRef(userId);
        return user == null
                ? typedPublishResult(failure(Code.USER_NOT_FOUND), this::toSuggestion)
                : articlePublishSuggestions(user, articleId, force);
    }

    /**
     * 清空封面 typed 响应。
     *
     * @param user      当前登录用户引用
     * @param articleId 文章 ID
     * @return typed 封面清空动作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public PublishResult<PublishCoverClearVO> clearArticleCover(UserRefDTO user, Long articleId) {
        return typedPublishResult(clearCover(user, articleId), this::toCoverClear);
    }

    /**
     * 清空封面 typed 响应。
     *
     * @param userId    当前登录用户 ID
     * @param articleId 文章 ID
     * @return typed 封面清空动作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public PublishResult<PublishCoverClearVO> clearArticleCover(Long userId, Long articleId) {
        UserRefDTO user = findUserRef(userId);
        return user == null
                ? typedPublishResult(failure(Code.USER_NOT_FOUND), this::toCoverClear)
                : clearArticleCover(user, articleId);
    }

    /**
     * 提交封面生成 typed 响应。
     *
     * @param user      当前登录用户引用
     * @param articleId 文章 ID
     * @param form      封面生成表单
     * @return typed 任务提交动作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public PublishResult<PublishJobSubmitVO> submitCoverGenerateTask(UserRefDTO user, Long articleId, ArticleCoverGenerateForm form) {
        return typedPublishResult(submitCoverGenerate(user, articleId, coverGenerateRequest(form)), this::toTaskSubmit);
    }

    /**
     * 提交封面生成 typed 响应。
     *
     * @param userId    当前登录用户 ID
     * @param articleId 文章 ID
     * @param form      封面生成表单
     * @return typed 任务提交动作结果
     */
    @Transactional(rollbackFor = Exception.class)
    public PublishResult<PublishJobSubmitVO> submitCoverGenerateTask(Long userId, Long articleId, ArticleCoverGenerateForm form) {
        UserRefDTO user = findUserRef(userId);
        return user == null
                ? typedPublishResult(failure(Code.USER_NOT_FOUND), this::toTaskSubmit)
                : submitCoverGenerateTask(user, articleId, form);
    }

    /**
     * 构造发布确认页业务数据。
     *
     * @param user      当前登录用户引用
     * @param articleId 文章 ID
     * @return 发布确认页响应结果
     */
    private OperationResult publishPayload(UserRefDTO user, Long articleId) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        if (resolved.article() == null) {
            return failure(resolved.code());
        }
        ArticlePublishConfirmationSnapshotDTO article = resolved.article();
        PlatformAccountShellDTO account = activePlatformAccount(user);
        PlatformAccountPublishCredentialDTO credential = platformAccountService.wechatPublishCredential(user.userId(), account);
        ObjectNode sourcePayload = parseSourcePayload(article.sourcePayloadJson());
        ObjectNode articlePayload = publishArticlePayload(article, sourcePayload);

        ObjectNode result = objectNode();
        result.put("ok", true);
        setValue(result, "session", userService.buildSession(user.userId()));
        setValue(result, "account", account);
        result.set("article", articlePayload);
        result.set("publish_requirements", buildPublishRequirements(account, credential));
        result.put("preview_doc", PublishPayloads.valueOrEmpty(article.previewDocument()));
        result.put("cover_url", coverUrl(article.workspaceId(), article.coverImagePath()));
        result.set("title_candidates", cachedTitleCandidates(sourcePayload));
        setValue(result, "publishPackage", publishPackagePayload(publishApplicationService.findLatestArticleDraftPackage(user, toPublishSnapshot(article))));
        return operationResult(result);
    }

    private ArticlePublishSnapshotDTO toPublishSnapshot(ArticlePublishConfirmationSnapshotDTO article) {
        if (article == null || article.articleId() == null) {
            return null;
        }
        return new ArticlePublishSnapshotDTO(
                article.articleId(),
                article.workspaceId(),
                article.userId(),
                article.accountId(),
                article.title(),
                article.status(),
                article.sourceType(),
                article.sourcePayloadJson(),
                article.themeName(),
                article.markdownContent(),
                article.htmlContent(),
                article.summary(),
                article.coverImagePath(),
                article.publishedMediaId()
        );
    }

    /**
     * 生成或读取文章标题候选。
     *
     * @param user      当前登录用户引用
     * @param articleId 文章 ID
     * @param force     是否强制重新生成
     * @return 标题候选响应结果
     */
    private OperationResult titleCandidates(UserRefDTO user, Long articleId, boolean force) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        if (resolved.article() == null) {
            return failure(resolved.code());
        }
        try {
            List<String> candidates = ensureArticleTitleCandidates(user, resolved.article(), force);
            ObjectNode payload = objectNode();
            payload.put("ok", true);
            payload.set("title_candidates", stringArray(candidates));
            return operationResult(payload);
        } catch (Exception ex) {
            return failure(Code.ARTICLE_GENERATION_FAILED);
        }
    }

    /**
     * 生成或读取发布页标题和摘要建议。
     *
     * @param user      当前登录用户引用
     * @param articleId 文章 ID
     * @param force     是否强制重新生成
     * @return 发布建议响应结果
     */
    private OperationResult publishSuggestions(UserRefDTO user, Long articleId, boolean force) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        if (resolved.article() == null) {
            return failure(resolved.code());
        }
        try {
            ArticlePublishConfirmationSnapshotDTO article = resolved.article();
            List<String> candidates = ensureArticleTitleCandidates(user, article, force);
            String summary = ensureArticlePublishSummary(user, article, force);
            ObjectNode payload = objectNode();
            payload.put("ok", true);
            payload.set("title_candidates", stringArray(candidates));
            payload.put("summary", summary);
            return operationResult(payload);
        } catch (Exception ex) {
            return failure(Code.ARTICLE_GENERATION_FAILED);
        }
    }

    /**
     * 为后台任务生成或读取文章标题候选。
     *
     * @param user      当前用户引用
     * @param articleId 文章 ID
     * @param force     是否强制重新生成
     * @return 标题候选列表
     */
    @Transactional(rollbackFor = Exception.class)
    public List<String> ensureTaskTitleCandidates(UserRefDTO user, Long articleId, boolean force) {
        ArticlePublishConfirmationSnapshotDTO article = user == null ? null : contentApplicationService.findOwnedArticlePublishConfirmationSnapshot(user.userId(), articleId);
        if (article == null) {
            return List.of();
        }
        return ensureArticleTitleCandidates(user, article, force);
    }

    /**
     * 为后台任务生成或读取文章标题候选。
     *
     * @param userId    当前用户 ID
     * @param articleId 文章 ID
     * @param force     是否强制重新生成
     * @return 标题候选列表
     */
    @Transactional(rollbackFor = Exception.class)
    public List<String> ensureTaskTitleCandidates(Long userId, Long articleId, boolean force) {
        UserRefDTO user = findUserRef(userId);
        return user == null ? List.of() : ensureTaskTitleCandidates(user, articleId, force);
    }

    /**
     * 清空文章封面路径。
     *
     * @param user      当前登录用户引用
     * @param articleId 文章 ID
     * @return 清空封面响应结果
     */
    private OperationResult clearCover(UserRefDTO user, Long articleId) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        if (resolved.article() == null) {
            return failure(resolved.code());
        }
        ArticlePublishConfirmationSnapshotDTO article = resolved.article();
        if (STATUS_PUBLISHED.equals(PublishPayloads.text(article.status()))) {
            return failure(Code.STATUS_ERROR);
        }
        contentApplicationService.clearArticleCover(user.userId(), article.articleId());

        ObjectNode payload = objectNode();
        payload.put("ok", true);
        payload.put("message", "封面已删除");
        payload.put("cover_url", "");
        return operationResult(payload);
    }

    /**
     * 提交封面生成任务。
     *
     * @param user      当前登录用户引用
     * @param articleId 文章 ID
     * @param request   生成封面请求
     * @return 任务提交响应
     */
    private OperationResult submitCoverGenerate(UserRefDTO user, Long articleId, CoverGenerateRequest request) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        if (resolved.article() == null) {
            return failure(resolved.code());
        }
        ArticlePublishConfirmationSnapshotDTO article = resolved.article();
        if (STATUS_PUBLISHED.equals(PublishPayloads.text(article.status()))) {
            return failure(Code.STATUS_ERROR);
        }
        CoverGenerateRequest payload = request == null ? CoverGenerateRequest.empty() : request;
        ObjectNode input = objectNode();
        input.put("article_id", article.articleId());
        input.put("prompt_hint", PublishPayloads.valueOrEmpty(payload.promptHint()).strip());
        input.put("title_override", PublishPayloads.valueOrEmpty(payload.title()).strip());
        PlatformAccountShellDTO account = activePlatformAccount(user);
        if (account != null && account.getId() != null) {
            input.put("platformAccountId", account.getId());
        }
        Long commandId = createCoverGenerateCommandId(user, account, article, input);
        if (commandId != null) {
            input.put("commandId", commandId);
        }
        JobRefDTO task = createQueuedTask(user.userId(), article.accountId(), article.articleId(), "cover_generate", input, "正在准备生成封面图", 180, 2, commandId);
        return taskSubmitted("封面生成任务已提交。", task == null ? null : task.jobId());
    }

    private <T> PublishResult<T> typedPublishResult(OperationResult result, Function<OperationResult, T> converter) {
        if (result.success()) {
            return new PublishResult<>(converter.apply(result), Code.SUCCESS, "");
        }
        Code code = result.code() == null ? Code.PARAM_VERIFY_FAILED : result.code();
        return new PublishResult<>(null, code, code.getMessage());
    }

    CoverGenerateRequest coverGenerateRequest(ArticleCoverGenerateForm form) {
        if (form == null) {
            return CoverGenerateRequest.empty();
        }
        return new CoverGenerateRequest(form.getTitle(), form.getPromptHint());
    }

    PublishConfirmationVO toPublishPage(OperationResult result) {
        JsonNode root = actionPayload(result);
        return PublishConfirmationVO.builder()
                .ok(voBooleanValue(root.get("ok")))
                .session(voField(root, "session"))
                .account(voField(root, "account"))
                .article(voField(root, "article"))
                .publishRequirements(voField(root, "publishRequirements"))
                .previewDoc(voText(root.get("previewDoc")))
                .coverUrl(voText(root.get("coverUrl")))
                .titleCandidates(voTextList(root.get("titleCandidates")))
                .publishPackage(voNullableField(root, "publishPackage"))
                .message(voText(root.get("message")))
                .build();
    }

    PublishSuggestionVO toSuggestion(OperationResult result) {
        JsonNode root = actionPayload(result);
        return PublishSuggestionVO.builder()
                .ok(voBooleanValue(root.get("ok")))
                .titleCandidates(voTextList(root.get("titleCandidates")))
                .summary(voText(root.get("summary")))
                .message(voText(root.get("message")))
                .build();
    }

    PublishCoverClearVO toCoverClear(OperationResult result) {
        JsonNode root = actionPayload(result);
        return PublishCoverClearVO.builder()
                .ok(voBooleanValue(root.get("ok")))
                .message(voText(root.get("message")))
                .coverUrl(voText(root.get("coverUrl")))
                .build();
    }

    PublishJobSubmitVO toTaskSubmit(OperationResult result) {
        JsonNode root = actionPayload(result);
        return PublishJobSubmitVO.builder()
                .ok(voBooleanValue(root.get("ok")))
                .message(voText(root.get("message")))
                .taskId(voLongValue(root.get("taskId")))
                .publishPackageId(voLongValue(root.get("publishPackageId")))
                .build();
    }

    String actionMessage(OperationResult result) {
        JsonNode root = actionPayload(result);
        return voText(root.get("message"));
    }

    OperationResult operationResult(JsonNode payload) {
        return new OperationResult(Code.SUCCESS, camelize(payload == null ? objectNode() : payload), "");
    }

    private JsonNode actionPayload(OperationResult result) {
        return result == null ? OBJECT_MAPPER.createObjectNode() : result.payload();
    }

    private ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    private ArrayNode arrayNode() {
        return OBJECT_MAPPER.createArrayNode();
    }

    private void setValue(ObjectNode target, String key, Object value) {
        if (target == null || key == null) {
            return;
        }
        if (value instanceof LocalDateTime time) {
            target.put(key, time.toString());
            return;
        }
        target.set(key, value == null ? NullNode.getInstance() : OBJECT_MAPPER.valueToTree(value));
    }

    private PlatformAccountShellDTO activePlatformAccount(UserRefDTO user) {
        if (user == null || user.userId() == null) {
            return null;
        }
        return platformAccountService.activeShell(user.userId());
    }

    private String nodeText(JsonNode node) {
        if (node == null || node.isNull()) {
            return "";
        }
        return node.isValueNode() ? node.asText("").trim() : node.toString().trim();
    }

    private boolean booleanValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return false;
        }
        if (node.isBoolean()) {
            return node.asBoolean();
        }
        String value = nodeText(node).toLowerCase();
        return "1".equals(value) || "true".equals(value) || "yes".equals(value) || "on".equals(value);
    }

    private boolean containsText(ArrayNode array, String text) {
        if (array == null) {
            return false;
        }
        for (JsonNode item : array) {
            if (nodeText(item).equals(text)) {
                return true;
            }
        }
        return false;
    }

    private JsonNode camelize(JsonNode node) {
        if (node == null || node.isNull()) {
            return node;
        }
        if (node.isArray()) {
            ArrayNode result = OBJECT_MAPPER.createArrayNode();
            node.forEach(item -> result.add(camelize(item)));
            return result;
        }
        if (node.isObject()) {
            ObjectNode result = OBJECT_MAPPER.createObjectNode();
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                result.set(camelKey(entry.getKey()), camelize(entry.getValue()));
            }
            return result;
        }
        return node;
    }

    private String camelKey(String key) {
        if (key == null || !key.contains("_")) {
            return key;
        }
        StringBuilder result = new StringBuilder();
        boolean upperNext = false;
        for (int index = 0; index < key.length(); index++) {
            char current = key.charAt(index);
            if (current == '_') {
                upperNext = true;
                continue;
            }
            if (upperNext) {
                result.append(Character.toUpperCase(current));
                upperNext = false;
            } else {
                result.append(current);
            }
        }
        return result.toString();
    }

    private JsonNode voField(JsonNode root, String key) {
        JsonNode value = voNullableField(root, key);
        return value == null ? OBJECT_MAPPER.createObjectNode() : value;
    }

    private JsonNode voNullableField(JsonNode root, String key) {
        if (root == null || root.isNull()) {
            return null;
        }
        JsonNode value = root.get(key);
        return value == null || value.isNull() ? null : value;
    }

    private String voText(JsonNode node) {
        if (node == null || node.isNull()) {
            return "";
        }
        return node.isTextual() ? node.asText() : node.asText("");
    }

    private Long voLongValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.asLong();
        }
        String value = node.asText("");
        if (value.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private Boolean voBooleanValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isBoolean()) {
            return node.asBoolean();
        }
        String value = node.asText("").trim().toLowerCase();
        if (value.isBlank()) {
            return null;
        }
        return "1".equals(value) || "true".equals(value) || "yes".equals(value) || "on".equals(value);
    }

    private List<String> voTextList(JsonNode node) {
        List<String> result = new ArrayList<>();
        if (node == null || !node.isArray()) {
            return result;
        }
        for (JsonNode item : node) {
            String value = voText(item);
            if (!value.isBlank()) {
                result.add(value);
            }
        }
        return result;
    }

    /**
     * 确保文章存在可用标题候选，优先使用缓存，必要时调用策略模型或 fallback。
     *
     * @param user    当前用户引用
     * @param article 文章实体
     * @param force   是否强制重新生成
     * @return 标题候选列表
     */
    private List<String> ensureArticleTitleCandidates(UserRefDTO user, ArticlePublishConfirmationSnapshotDTO article, boolean force) {
        ObjectNode sourcePayload = parseSourcePayload(article.sourcePayloadJson());
        List<String> cached = cachedNormalizedTitleCandidates(sourcePayload);
        if (cached.size() >= 5 && !force) {
            return new ArrayList<>(cached.subList(0, 5));
        }

        PlatformAccountShellDTO account = activePlatformAccount(user);
        String baseTitle = firstText(
                sourcePayload.get("generated_title"),
                article.title(),
                seedArticleTitle(PublishPayloads.blankDefault(article.sourceType(), "title"), sourcePayload)
        );
        String digest = wechatSafeDigestText(article.summary(), WECHAT_DIGEST_MAX_BYTES);
        String sourceExcerpt = buildSourceBrief(PublishPayloads.blankDefault(article.sourceType(), "title"), sourcePayload);
        String contentText = articleSourceValue(article, sourcePayload);
        List<String> fallbackCandidates = fallbackTitleCandidates(baseTitle);

        if (!textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_STRATEGY)) {
            sourcePayload.put("title_candidates", stringArray(fallbackCandidates));
            updateArticleSourcePayload(article, sourcePayload);
            return fallbackCandidates;
        }

        List<String> nextCandidates;
        String prompt = titleCandidatePrompt(account, baseTitle, digest, sourceExcerpt, contentText);
        try {
            String raw = textModelRuntimeService.invokeText(
                    user,
                    TextModelRuntimeService.ROLE_STRATEGY,
                    "你是微信公众号标题编辑。只返回 JSON。",
                    prompt,
                    0.6,
                    1200,
                    TITLE_MODEL_TIMEOUT_SECONDS
            );
            JsonNode data = parseModelJsonObject(raw);
            nextCandidates = normalizeModelTitleCandidates(data == null ? null : data.get("titles"));
            if (nextCandidates.size() < 5) {
                appendMissingFallbackTitles(nextCandidates, fallbackCandidates);
            }
            if (nextCandidates.size() > 5) {
                nextCandidates = new ArrayList<>(nextCandidates.subList(0, 5));
            }
        } catch (Exception ignored) {
            nextCandidates = fallbackCandidates;
        }

        ArrayNode result = stringArray(nextCandidates);
        sourcePayload.set("title_candidates", result);
        updateArticleSourcePayload(article, sourcePayload);
        return nextCandidates;
    }

    /**
     * 确保文章存在发布摘要，优先使用模型生成缓存，必要时调用策略模型或 fallback。
     *
     * @param user    当前用户引用
     * @param article 文章实体
     * @param force   是否强制重新生成
     * @return 发布摘要
     */
    private String ensureArticlePublishSummary(UserRefDTO user, ArticlePublishConfirmationSnapshotDTO article, boolean force) {
        ObjectNode sourcePayload = parseSourcePayload(article.sourcePayloadJson());
        String currentSummary = normalizePublishSummary(article.summary(), PUBLISH_SUMMARY_MAX_CHARS);
        if (!currentSummary.isBlank() && booleanValue(sourcePayload.get("publish_summary_model_generated")) && !force) {
            return currentSummary;
        }

        PlatformAccountShellDTO account = activePlatformAccount(user);
        String baseTitle = PublishPayloads.text(article.title());
        String sourceExcerpt = buildSourceBrief(PublishPayloads.blankDefault(article.sourceType(), "title"), sourcePayload);
        String contentText = articleSourceValue(article, sourcePayload);
        String fallbackSummary = fallbackPublishSummary(article, sourcePayload);
        String nextSummary = fallbackSummary;
        boolean modelGenerated = false;

        if (textModelRuntimeService.ready(user, TextModelRuntimeService.ROLE_STRATEGY)) {
            String prompt = publishSummaryPrompt(account, baseTitle, sourceExcerpt, contentText);
            try {
                String raw = textModelRuntimeService.invokeText(
                        user,
                        TextModelRuntimeService.ROLE_STRATEGY,
                        "你是微信公众号发布前的摘要编辑。只返回 JSON。",
                        prompt,
                        0.35,
                        500,
                        SUMMARY_MODEL_TIMEOUT_SECONDS
                );
                JsonNode data = parseModelJsonObject(raw);
                String normalized = normalizePublishSummary(data == null ? "" : nodeText(data.get("summary")), PUBLISH_SUMMARY_MAX_CHARS);
                if (!normalized.isBlank()) {
                    nextSummary = normalized;
                    modelGenerated = true;
                }
            } catch (Exception ignored) {
                nextSummary = fallbackSummary;
            }
        }

        sourcePayload.put("publish_summary_model_generated", modelGenerated);
        updateArticleSummaryAndSourcePayload(article, nextSummary, sourcePayload);
        return nextSummary;
    }

    /**
     * 构造标题候选模型提示词。
     *
     * @param account       平台账号快照
     * @param baseTitle     当前标题
     * @param digest        文章摘要
     * @param sourceExcerpt 素材摘要
     * @param contentText   正文节选来源
     * @return 用户提示词
     */
    private String titleCandidatePrompt(PlatformAccountShellDTO account, String baseTitle, String digest, String sourceExcerpt, String contentText) {
        return """
                请基于这篇微信公众号文章的真实正文内容，生成 5 个不同角度、具备爆款潜力但不标题党的中文标题，供最终发草稿前选择。

                硬要求：
                - 只返回 JSON，格式：{"titles":["标题1","标题2","标题3","标题4","标题5"]}
                - 必须严格返回 5 个标题
                - 每个标题都要控制在 %d-%d 个中文字优先，总长度不要超过 %d 个字符
                - 标题要像成熟公众号编辑会用的爆款标题：有判断、有钩子、有信息差，但不要低俗夸张，不要标题党过头
                - 5 个标题角度要拉开：可以分别偏判断、偏冲突、偏影响、偏读者利益、偏反常识
                - 必须围绕正文里的关键事实、人物、公司、数据或冲突写，不要生成脱离文章内容的泛标题
                - 不要重复原标题，不要只是同义词替换
                - 不要使用“震惊”“必看”“太炸裂了”这种低质词

                当前账号：%s
                目标读者：%s
                主题方向：%s
                原标题/当前标题：%s
                文章摘要：%s
                素材摘要：
                %s

                正文节选：
                %s
                """.formatted(
                ARTICLE_TITLE_MIN_CHARS,
                ARTICLE_TITLE_MAX_CHARS,
                WECHAT_TITLE_MAX_CHARS,
                accountName(account),
                account == null ? "" : PublishPayloads.text(account.getAudience()),
                accountTopics(account),
                baseTitle,
                digest,
                sourceExcerpt.isBlank() ? "无" : truncate(sourceExcerpt, 2600),
                truncate(contentText, 3600)
        ).strip();
    }

    /**
     * 构造发布摘要模型提示词。
     *
     * @param account       平台账号快照
     * @param baseTitle     当前标题
     * @param sourceExcerpt 素材摘要
     * @param contentText   正文节选来源
     * @return 用户提示词
     */
    private String publishSummaryPrompt(PlatformAccountShellDTO account, String baseTitle, String sourceExcerpt, String contentText) {
        return """
                请基于这篇微信公众号文章正文，生成一条发布确认页使用的中文摘要。

                硬要求：
                - 只返回 JSON，格式：{"summary":"摘要内容"}
                - 摘要必须忠实概括正文，不要编造正文没有的信息
                - 控制在 %d 个中文字符以内
                - 必须以中文句号“。”结尾
                - 写成 1 句或 2 句自然中文，不要列表，不要标题，不要营销口号
                - 不要重复标题，不要使用“本文”“文章”“小编”等表述

                当前账号：%s
                原标题/当前标题：%s
                素材摘要：
                %s

                正文节选：
                %s
                """.formatted(
                PUBLISH_SUMMARY_MAX_CHARS,
                accountName(account),
                baseTitle,
                sourceExcerpt.isBlank() ? "无" : truncate(sourceExcerpt, 2600),
                truncate(contentText, 4200)
        ).strip();
    }

    /**
     * 读取缓存标题并按标题规则归一化。
     *
     * @param sourcePayload 文章来源负载
     * @return 缓存标题列表
     */
    private List<String> cachedNormalizedTitleCandidates(JsonNode sourcePayload) {
        JsonNode source = sourcePayload == null ? null : sourcePayload.get("title_candidates");
        List<String> result = new ArrayList<>();
        if (source == null || !source.isArray()) {
            return result;
        }
        for (JsonNode item : source) {
            String normalized = normalizeWechatTitleCandidate(nodeText(item));
            if (!normalized.isBlank()) {
                result.add(normalized);
            }
        }
        return result;
    }

    /**
     * 归一化模型返回的标题列表。
     *
     * @param titles 模型返回标题数组
     * @return 去重后的标题列表
     */
    private List<String> normalizeModelTitleCandidates(JsonNode titles) {
        List<String> result = new ArrayList<>();
        if (titles == null || !titles.isArray()) {
            return result;
        }
        for (JsonNode item : titles) {
            String normalized = normalizeWechatTitleCandidate(nodeText(item));
            if (!normalized.isBlank() && !result.contains(normalized)) {
                result.add(normalized);
            }
        }
        return result;
    }

    /**
     * 使用 fallback 标题补齐不足的标题候选。
     *
     * @param candidates 当前标题候选
     * @param fallback   fallback 标题候选
     */
    private void appendMissingFallbackTitles(List<String> candidates, List<String> fallback) {
        for (String item : fallback) {
            if (!candidates.contains(item)) {
                candidates.add(item);
            }
            if (candidates.size() >= 5) {
                break;
            }
        }
    }

    /**
     * 根据当前标题构造 fallback 标题候选。
     *
     * @param baseTitle 当前标题
     * @return fallback 标题列表
     */
    private List<String> fallbackTitleCandidates(String baseTitle) {
        String base = PublishPayloads.blankDefault(normalizeWechatTitleCandidate(baseTitle), "这件事，可能比表面看起来更重要");
        List<String> seeds = List.of(
                base,
                base + "，后面这层变化更要盯",
                base + "背后，很多人还没看见那条暗线",
                base + "这件事，为什么值得行业里的人再想一层",
                "别只把" + truncate(base, 16) + "当新闻看，影响可能才刚开始"
        );
        List<String> result = new ArrayList<>();
        for (String item : seeds) {
            String normalized = normalizeWechatTitleCandidate(item);
            if (!normalized.isBlank() && !result.contains(normalized)) {
                result.add(normalized);
            }
            if (result.size() >= 5) {
                break;
            }
        }
        return result;
    }

    /**
     * 归一化微信标题候选。
     *
     * @param title 原始标题
     * @return 归一化后的标题
     */
    private String normalizeWechatTitleCandidate(String title) {
        String text = PublishPayloads.valueOrEmpty(title).replaceAll("\\s+", " ").strip();
        text = LEADING_TITLE_WRAP_PATTERN.matcher(text).replaceFirst("");
        text = TRAILING_TITLE_WRAP_PATTERN.matcher(text).replaceFirst("");
        if (text.length() > WECHAT_TITLE_MAX_CHARS) {
            text = stripTrailingChars(text.substring(0, WECHAT_TITLE_MAX_CHARS), "，,、；;。.!? ");
        }
        return text;
    }

    /**
     * 根据来源类型和负载构造种子标题。
     *
     * @param sourceType    来源类型
     * @param sourcePayload 来源负载
     * @return 种子标题
     */
    private String seedArticleTitle(String sourceType, JsonNode sourcePayload) {
        JsonNode payload = sourcePayload == null ? objectNode() : sourcePayload;
        if ("link".equals(sourceType) && !nodeText(payload.get("source_url")).isBlank()) {
            return firstText(
                    payload.get("custom_title"),
                    payload.get("title"),
                    "从这条链接延展出来的一篇深度稿：" + nodeText(payload.get("source_url"))
            );
        }
        if ("file".equals(sourceType) && !nodeText(payload.get("file_name")).isBlank()) {
            return firstText(
                    payload.get("custom_title"),
                    payload.get("title"),
                    "基于《" + nodeText(payload.get("file_name")) + "》整理出的公众号稿件"
            );
        }
        return firstText(payload.get("custom_title"), payload.get("title"), payload.get("hotspot_title"), "未命名文章");
    }

    /**
     * 构造发布摘要 fallback。
     *
     * @param article       文章实体
     * @param sourcePayload 文章来源负载
     * @return 发布摘要
     */
    private String fallbackPublishSummary(ArticlePublishConfirmationSnapshotDTO article, JsonNode sourcePayload) {
        String source = firstText(articleSourceValue(article, sourcePayload), article.htmlContent(), article.markdownContent());
        return normalizePublishSummary(htmlFragmentDigest(source, PUBLISH_SUMMARY_MAX_CHARS), PUBLISH_SUMMARY_MAX_CHARS);
    }

    /**
     * 归一化发布摘要，确保长度和句号收尾。
     *
     * @param summary  原始摘要
     * @param maxChars 最大字符数
     * @return 归一化后的摘要
     */
    private String normalizePublishSummary(String summary, int maxChars) {
        String text = PublishPayloads.valueOrEmpty(summary).replaceAll("\\s+", " ").strip();
        if (text.isBlank()) {
            return "";
        }
        if (text.length() <= maxChars) {
            return finishPublishSummary(text, maxChars);
        }
        String window = truncate(text, maxChars);
        int sentenceEnd = lastIndexOfAny(window, "。！？!?");
        if (sentenceEnd >= 0) {
            int end = sentenceEnd + 1;
            while (end < text.length() && end < maxChars && isOneOf(text.charAt(end), "”’\"')]}）】》")) {
                end++;
            }
            return finishPublishSummary(text.substring(0, end), maxChars);
        }
        return finishPublishSummary(window, maxChars);
    }

    /**
     * 收尾发布摘要文本。
     *
     * @param value    原始文本
     * @param maxChars 最大字符数
     * @return 句号收尾的摘要
     */
    private String finishPublishSummary(String value, int maxChars) {
        String result = stripTrailingChars(PublishPayloads.valueOrEmpty(value).strip(), "”’\"')]}）】》");
        result = stripTrailingChars(result, "。！？!?….,，;；:：、 -—");
        if (result.length() >= maxChars) {
            result = truncate(result, Math.max(maxChars - 1, 0));
            result = stripTrailingChars(result, "”’\"')]}）】》");
            result = stripTrailingChars(result, "。！？!?….,，;；:：、 -—");
        }
        return result.isBlank() ? "" : result + "。";
    }

    /**
     * 从 HTML 片段中提取摘要文本。
     *
     * @param htmlFragment HTML 片段或纯文本
     * @param limit        最大字符数
     * @return 摘要文本
     */
    private String htmlFragmentDigest(String htmlFragment, int limit) {
        String text = htmlText(htmlFragment);
        if (limit <= 0 || text.length() <= limit) {
            return text;
        }
        String sentenceWindow = truncate(text, limit);
        int sentenceEnd = lastIndexOfAny(sentenceWindow, "。！？!?");
        if (sentenceEnd >= 0) {
            int end = sentenceEnd + 1;
            while (end < text.length() && end < limit && isOneOf(text.charAt(end), "”’\"')]}）】》")) {
                end++;
            }
            return text.substring(0, end).strip();
        }
        String ellipsis = "...";
        int target = Math.max(0, limit - ellipsis.length());
        String clipped = truncate(text, target).stripTrailing();
        String originalClipped = clipped;
        while (!clipped.isBlank() && isAsciiAlnum(clipped.charAt(clipped.length() - 1))) {
            clipped = clipped.substring(0, clipped.length() - 1).stripTrailing();
        }
        clipped = stripTrailingChars(clipped, "“\"'`([{（");
        if (clipped.isBlank()) {
            clipped = originalClipped;
        }
        return stripTrailingChars(clipped, "，,。；;：:、—- ") + ellipsis;
    }

    /**
     * 提取 HTML 文本并合并空白。
     *
     * @param html HTML 或纯文本
     * @return 可读文本
     */
    private String htmlText(String html) {
        String withoutScript = HTML_SCRIPT_STYLE_PATTERN.matcher(PublishPayloads.valueOrEmpty(html)).replaceAll(" ");
        String withoutTags = HTML_TAG_PATTERN.matcher(withoutScript).replaceAll(" ");
        return HtmlUtils.htmlUnescape(withoutTags).replaceAll("\\s+", " ").strip();
    }

    /**
     * 根据文章来源负载选择正文内容。
     *
     * @param article       文章实体
     * @param sourcePayload 文章来源负载
     * @return 正文内容
     */
    private String articleSourceValue(ArticlePublishConfirmationSnapshotDTO article, JsonNode sourcePayload) {
        String contentFormat = sourcePayload == null ? "" : nodeText(sourcePayload.get("content_format")).toLowerCase();
        if ("html".equals(contentFormat)) {
            return PublishPayloads.valueOrEmpty(article.htmlContent());
        }
        return PublishPayloads.valueOrEmpty(article.markdownContent());
    }

    /**
     * 构造素材摘要文本。
     *
     * @param sourceType    来源类型
     * @param sourcePayload 来源负载
     * @return 素材摘要
     */
    private String buildSourceBrief(String sourceType, JsonNode sourcePayload) {
        JsonNode payload = sourcePayload == null ? objectNode() : sourcePayload;
        List<String> segments = new ArrayList<>();
        String referenceStatus = sourceReferenceStatusLabel(payload);
        if (!referenceStatus.isBlank()) {
            segments.add("素材状态：" + referenceStatus);
        }
        addBriefSegment(segments, payload, "word_count_range", "目标字数：", -1);
        if (!nodeText(payload.get("custom_title")).isBlank()) {
            addBriefSegment(segments, payload, "custom_title", "指定标题：", -1);
        } else if (!nodeText(payload.get("title")).isBlank() && List.of("title", "file", "link").contains(sourceType)) {
            addBriefSegment(segments, payload, "title", "标题：", -1);
        }
        addBriefSegment(segments, payload, "hotspot_title", "热点标题：", -1);
        addBriefSegment(segments, payload, "hotspot_source", "热点来源：", -1);
        addBriefSegment(segments, payload, "hotspot_url", "热点原文链接：", -1);
        addBriefSegment(segments, payload, "hotspot_published_at", "发布时间：", -1);
        addBriefListSegment(segments, "热点标签：", hotspotTags(payload.get("hotspot_tags")));
        addBriefSegment(segments, payload, "hotspot_summary", "热点摘要：\n", 1200);
        addBriefSegment(segments, payload, "source_url", "参考链接：", -1);
        addFileBriefSegment(segments, payload);
        String sourceExcerpt = nodeText(payload.get("source_excerpt"));
        if (!sourceExcerpt.isBlank()) {
            String label = "file".equals(sourceType) ? "上传文件摘录" : "参考内容摘录";
            segments.add(label + "：\n" + clipReferencePreserveEdges(sourceExcerpt, 9000));
        }
        addBriefListSegment(segments, "关键词：", textList(payload.get("keywords"), 100));
        return String.join("\n\n", segments);
    }

    /**
     * 构造素材状态文案。
     *
     * @param payload 来源负载
     * @return 素材状态文案
     */
    private String sourceReferenceStatusLabel(JsonNode payload) {
        String mode = nodeText(payload.get("source_reference_mode"));
        String status = nodeText(payload.get("source_reference_status"));
        String note = nodeText(payload.get("source_reference_note"));
        if (mode.isBlank() && status.isBlank()) {
            return "";
        }
        Map<String, String> modeLabels = new LinkedHashMap<>();
        modeLabels.put("hotspot_url", "热点原文");
        modeLabels.put("link_url", "参考链接");
        modeLabels.put("uploaded_file", "上传文件");
        modeLabels.put("manual_excerpt", "手动摘录");
        modeLabels.put("title_only", "纯标题");
        Map<String, String> statusLabels = new LinkedHashMap<>();
        statusLabels.put("fetched_original", "已抓取原文");
        statusLabels.put("file_loaded", "已读取文件内容");
        statusLabels.put("manual_loaded", "已读取手动摘录");
        statusLabels.put("summary_fallback", "原文抓取失败，使用热点摘要");
        statusLabels.put("manual_fallback", "链接抓取失败，使用手动摘录");
        statusLabels.put("title_only", "没有外部参考，需要基于标题和账号定位写");
        statusLabels.put("missing", "没有拿到可用正文素材");
        String prefix = modeLabels.getOrDefault(mode, mode.isBlank() ? "素材" : mode);
        String body = statusLabels.getOrDefault(status, status.isBlank() ? "状态未知" : status);
        return prefix + "：" + body + (note.isBlank() ? "" : "（" + note + "）");
    }

    /**
     * 添加普通素材摘要片段。
     *
     * @param segments 摘要片段
     * @param payload  来源负载
     * @param key      字段名
     * @param prefix   文案前缀
     * @param limit    最大长度，小于零表示不截断
     */
    private void addBriefSegment(List<String> segments, JsonNode payload, String key, String prefix, int limit) {
        String value = nodeText(payload.get(key));
        if (!value.isBlank()) {
            segments.add(prefix + (limit >= 0 ? truncate(value, limit) : value));
        }
    }

    /**
     * 添加列表素材摘要片段。
     *
     * @param segments 摘要片段
     * @param prefix   文案前缀
     * @param values   文案列表
     */
    private void addBriefListSegment(List<String> segments, String prefix, List<String> values) {
        if (!values.isEmpty()) {
            segments.add(prefix + String.join("、", values));
        }
    }

    /**
     * 添加上传文件素材摘要片段。
     *
     * @param segments 摘要片段
     * @param payload  来源负载
     */
    private void addFileBriefSegment(List<String> segments, JsonNode payload) {
        String fileName = nodeText(payload.get("file_name"));
        if (fileName.isBlank()) {
            return;
        }
        segments.add("上传文件名：" + fileName);
    }

    /**
     * 保留长素材首尾内容。
     *
     * @param value 原始文本
     * @param limit 最大字符数
     * @return 截断后的文本
     */
    private String clipReferencePreserveEdges(String value, int limit) {
        String text = PublishPayloads.valueOrEmpty(value).strip();
        if (limit <= 0 || text.length() <= limit) {
            return text;
        }
        String marker = "\n\n【中间素材因长度限制略去；第一阶段未覆盖的内容不等于禁止写，正文仍以已给原文、事实卡和禁止推断边界为准。】\n\n";
        int budget = Math.max(limit - marker.length(), 0);
        int headLen = (int) (budget * 0.7);
        int tailLen = budget - headLen;
        String head = stripTrailingChars(truncate(text, headLen), "，,、；;。.!? \n");
        String tail = tailLen == 0 ? "" : stripLeadingChars(text.substring(Math.max(0, text.length() - tailLen)), "，,、；;。.!? \n");
        return (head + marker + tail).strip();
    }

    /**
     * 解析热点标签列表。
     *
     * @param value 原始标签值
     * @return 标签列表
     */
    private List<String> hotspotTags(JsonNode value) {
        if (value != null && value.isTextual()) {
            String text = value.asText("");
            return textList(text.split("[,，/|]"), 6);
        }
        return textList(value, 6);
    }

    /**
     * 解析账号主题方向。
     *
     * @param account 平台账号快照
     * @return 主题方向文案
     */
    private String accountTopics(PlatformAccountShellDTO account) {
        if (account == null || account.getTopics() == null) {
            return "";
        }
        return String.join("、", textList(account.getTopics(), 5));
    }

    private String accountName(PlatformAccountShellDTO account) {
        return account == null ? "" : PublishPayloads.text(account.getName());
    }

    /**
     * 将对象转换为文本列表。
     *
     * @param value 原始对象
     * @param limit 最大数量
     * @return 文本列表
     */
    private List<String> textList(Object value, int limit) {
        List<String> result = new ArrayList<>();
        if (value instanceof JsonNode node && node.isArray()) {
            for (JsonNode item : node) {
                addTextItem(result, item, limit);
            }
        } else if (value instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                addTextItem(result, item, limit);
            }
        } else if (value instanceof String[] array) {
            for (String item : array) {
                addTextItem(result, item, limit);
            }
        } else {
            addTextItem(result, value, limit);
        }
        return result;
    }

    /**
     * 添加非空文本项。
     *
     * @param result 文本列表
     * @param value  原始值
     * @param limit  最大数量
     */
    private void addTextItem(List<String> result, Object value, int limit) {
        if (limit >= 0 && result.size() >= limit) {
            return;
        }
        String text = value instanceof JsonNode node ? nodeText(node) : PublishPayloads.text(value);
        if (!text.isBlank()) {
            result.add(text);
        }
    }

    /**
     * 解析模型返回的 JSON 对象。
     *
     * @param text 模型回复
     * @return JSON 对象，解析失败时返回 null
     */
    private JsonNode parseModelJsonObject(String text) {
        String cleaned = PublishPayloads.valueOrEmpty(text).strip();
        if (cleaned.isBlank()) {
            return null;
        }
        cleaned = cleaned.replaceFirst("^```(?:json)?\\s*", "");
        cleaned = cleaned.replaceFirst("\\s*```$", "");
        List<String> candidates = new ArrayList<>();
        candidates.add(cleaned);
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        if (start >= 0 && end >= 0 && start < end) {
            String clipped = cleaned.substring(start, end + 1);
            if (!candidates.contains(clipped)) {
                candidates.add(clipped);
            }
        }
        for (String candidate : candidates) {
            try {
                JsonNode node = OBJECT_MAPPER.readTree(candidate);
                return node == null || !node.isObject() ? null : node;
            } catch (Exception ignored) {
                // 继续尝试下一个候选 JSON 文本。
            }
        }
        return null;
    }

    private ObjectNode parseSourcePayload(String value) {
        try {
            JsonNode node = OBJECT_MAPPER.readTree(PublishPayloads.blankDefault(value, "{}"));
            return node != null && node.isObject() ? (ObjectNode) node : objectNode();
        } catch (Exception ignored) {
            return objectNode();
        }
    }

    /**
     * 按微信摘要字节限制截断文本。
     *
     * @param value    原始文本
     * @param maxBytes 最大字节数
     * @return 截断后的文本
     */
    private String wechatSafeDigestText(String value, int maxBytes) {
        String text = PublishPayloads.valueOrEmpty(value).replaceAll("\\s+", " ").strip();
        if (text.isBlank()) {
            return "";
        }
        byte[] encoded = text.getBytes(StandardCharsets.UTF_8);
        if (encoded.length <= maxBytes) {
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

    /**
     * 更新文章来源负载。
     *
     * @param article       文章实体
     * @param sourcePayload 来源负载
     */
    private ArticlePublishConfirmationSnapshotDTO updateArticleSourcePayload(ArticlePublishConfirmationSnapshotDTO article, ObjectNode sourcePayload) {
        return contentApplicationService.mergeArticleSourcePayload(article.userId(), article.articleId(), PublishPayloads.toJsonString(sourcePayload));
    }

    /**
     * 更新文章摘要和来源负载。
     *
     * @param article       文章实体
     * @param summary       发布摘要
     * @param sourcePayload 来源负载
     */
    private ArticlePublishConfirmationSnapshotDTO updateArticleSummaryAndSourcePayload(ArticlePublishConfirmationSnapshotDTO article, String summary, ObjectNode sourcePayload) {
        return contentApplicationService.updateArticleSummaryAndMergeSourcePayload(article.userId(), article.articleId(), summary, PublishPayloads.toJsonString(sourcePayload));
    }

    /**
     * 构造 JSON 字符串数组。
     *
     * @param values 文本列表
     * @return JSON 数组
     */
    private ArrayNode stringArray(List<String> values) {
        ArrayNode result = arrayNode();
        if (values != null) {
            values.forEach(result::add);
        }
        return result;
    }

    /**
     * 返回第一个非空文本。
     *
     * @param values 候选值
     * @return 非空文本
     */
    private String firstText(Object... values) {
        for (Object value : values) {
            String text = value instanceof JsonNode node ? nodeText(node) : PublishPayloads.text(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    /**
     * 按字符长度截断文本。
     *
     * @param value 原始文本
     * @param limit 最大字符数
     * @return 截断后的文本
     */
    private String truncate(String value, int limit) {
        String text = PublishPayloads.valueOrEmpty(value);
        if (limit < 0 || text.length() <= limit) {
            return text;
        }
        return text.substring(0, limit);
    }

    /**
     * 查找任意字符最后出现的位置。
     *
     * @param value      原始文本
     * @param characters 候选字符集
     * @return 最后出现位置，找不到时返回 -1
     */
    private int lastIndexOfAny(String value, String characters) {
        int result = -1;
        String text = PublishPayloads.valueOrEmpty(value);
        for (int i = 0; i < characters.length(); i++) {
            result = Math.max(result, text.lastIndexOf(characters.charAt(i)));
        }
        return result;
    }

    /**
     * 判断字符是否在指定字符集中。
     *
     * @param value      待判断字符
     * @param characters 字符集
     * @return 在字符集中返回 true
     */
    private boolean isOneOf(char value, String characters) {
        return characters.indexOf(value) >= 0;
    }

    /**
     * 移除文本右侧指定字符。
     *
     * @param value      原始文本
     * @param characters 待移除字符集
     * @return 处理后的文本
     */
    private String stripTrailingChars(String value, String characters) {
        String result = PublishPayloads.valueOrEmpty(value);
        while (!result.isEmpty() && characters.indexOf(result.charAt(result.length() - 1)) >= 0) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    /**
     * 移除文本左侧指定字符。
     *
     * @param value      原始文本
     * @param characters 待移除字符集
     * @return 处理后的文本
     */
    private String stripLeadingChars(String value, String characters) {
        String result = PublishPayloads.valueOrEmpty(value);
        while (!result.isEmpty() && characters.indexOf(result.charAt(0)) >= 0) {
            result = result.substring(1);
        }
        return result;
    }

    /**
     * 判断字符是否为 ASCII 字母或数字。
     *
     * @param value 待判断字符
     * @return 是 ASCII 字母或数字时返回 true
     */
    private boolean isAsciiAlnum(char value) {
        return value < 128 && Character.isLetterOrDigit(value);
    }

    /**
     * 构造发布页文章对象。
     *
     * @param article       文章实体
     * @param sourcePayload 文章来源负载
     * @return 发布页文章对象
     */
    private ObjectNode publishArticlePayload(ArticlePublishConfirmationSnapshotDTO article, JsonNode sourcePayload) {
        ObjectNode result = articleRowPayload(article);
        result.put("markdown_content", PublishPayloads.valueOrEmpty(article.markdownContent()));
        result.put("html_content", PublishPayloads.valueOrEmpty(article.htmlContent()));
        result.set("source_payload", sourcePayload == null ? objectNode() : sourcePayload);
        if (article.contentItemId() != null) {
            result.put("contentItemId", article.contentItemId());
            result.put("content_item_id", article.contentItemId());
        }
        return result;
    }

    private ObjectNode articleRowPayload(ArticlePublishConfirmationSnapshotDTO article) {
        ObjectNode result = objectNode();
        result.put("id", article.articleId());
        result.put("article_id", article.articleId());
        result.put("title", PublishPayloads.blankDefault(article.title(), "未命名文章"));
        result.put("status", PublishPayloads.valueOrEmpty(article.status()));
        result.put("status_label", localizeArticleStatus(article.status()));
        result.put("updated_at", article.updateTime() == null ? "" : DATE_TIME_FORMATTER.format(article.updateTime()));
        result.put("summary", PublishPayloads.valueOrEmpty(article.summary()));
        result.put("source_type", PublishPayloads.valueOrEmpty(article.sourceType()));
        result.put("source_type_label", localizeSourceType(article.sourceType()));
        result.put("theme_name", PublishPayloads.valueOrEmpty(article.themeName()));
        result.put("last_task_id", article.lastTaskId());
        result.put("published_media_id", PublishPayloads.valueOrEmpty(article.publishedMediaId()));
        String coverUrl = coverUrl(article.workspaceId(), article.coverImagePath());
        result.put("cover_image_path", coverUrl);
        result.put("cover_url", coverUrl);
        JsonNode quality = parseJsonNode(article.qualityJson());
        JsonNode humanizer = quality == null ? null : quality.get("humanizer");
        result.put("quality_label", nodeText(quality == null ? null : quality.get("label")));
        JsonNode compositeScore = quality == null ? null : quality.get("composite_score");
        if (compositeScore != null && compositeScore.isNumber()) {
            result.put("composite_score", compositeScore.asInt());
        }
        result.put("quality_humanizer_summary", nodeText(humanizer == null ? null : humanizer.get("summary")));
        result.set("quality_humanizer_labels", stringArray(textList(humanizer == null ? null : humanizer.get("labels"), -1)));
        return result;
    }

    private String localizeArticleStatus(String status) {
        return switch (PublishPayloads.text(status)) {
            case "draft" -> "草稿";
            case "generating" -> "生成中";
            case "ready" -> "待确认";
            case "ready_to_publish" -> "待发送到草稿箱";
            case "published" -> "已发布";
            case "failed" -> "失败";
            case "canceled" -> "已取消";
            default -> PublishPayloads.valueOrEmpty(status);
        };
    }

    private String localizeSourceType(String sourceType) {
        return switch (PublishPayloads.text(sourceType)) {
            case "hotspot" -> "热点写作";
            case "title" -> "标题生成";
            case "link" -> "链接改写";
            case "file" -> "文件生成";
            case "draft" -> "手动草稿";
            default -> PublishPayloads.valueOrEmpty(sourceType);
        };
    }

    private JsonNode parseJsonNode(String value) {
        try {
            return OBJECT_MAPPER.readTree(PublishPayloads.blankDefault(value, "{}"));
        } catch (Exception ignored) {
            return objectNode();
        }
    }

    /**
     * 构造微信发布条件。
     *
     * @param account    平台账号快照
     * @param credential 微信发布凭据
     * @return 发布条件对象
     */
    private ObjectNode buildPublishRequirements(PlatformAccountShellDTO account, PlatformAccountPublishCredentialDTO credential) {
        ArrayNode blockers = arrayNode();
        if (account == null) {
            blockers.add("当前 Workspace 还没有选择平台账号");
        } else {
            if (credential == null || PublishPayloads.valueOrEmpty(credential.getWechatAppId()).isBlank()) {
                blockers.add("当前平台账号缺少 AppID");
            }
            if (credential == null || PublishPayloads.valueOrEmpty(credential.getWechatSecret()).isBlank()) {
                blockers.add("当前平台账号缺少 Secret");
            }
        }

        String accountName = account == null ? "未选择平台账号" : PublishPayloads.blankDefault(account.getName(), "未选择平台账号");
        List<String> blockerTexts = textList(blockers, -1);
        String message = blockers.isEmpty()
                ? "当前平台账号已经具备草稿箱发布条件。"
                : "《" + accountName + "》还没补全微信发布配置，先去完成 " + String.join("、", blockerTexts) + "。";

        ObjectNode result = objectNode();
        result.put("ready", blockers.isEmpty());
        result.set("blockers", blockers);
        result.put("message", message);
        result.put("account_name", accountName);
        if (account != null && account.getId() != null) {
            result.put("account_id", account.getId());
            result.put("platformAccountId", account.getId());
        }
        if (account != null) {
            result.put("platformKey", PublishPayloads.valueOrEmpty(account.getPlatformKey()));
        }
        return result;
    }

    /**
     * 读取缓存标题候选。
     *
     * @param sourcePayload 文章来源负载
     * @return 标题候选列表
     */
    private ArrayNode cachedTitleCandidates(JsonNode sourcePayload) {
        JsonNode source = sourcePayload == null ? null : sourcePayload.get("title_candidates");
        ArrayNode result = arrayNode();
        if (source == null || !source.isArray()) {
            return result;
        }
        for (JsonNode item : source) {
            String value = nodeText(item);
            if (!value.isBlank() && !containsText(result, value)) {
                result.add(value);
            }
            if (result.size() >= 5) {
                break;
            }
        }
        return result;
    }

    /**
     * 创建排队任务。
     *
     * @param userId         用户 ID
     * @param accountId      账号 ID
     * @param articleId      文章 ID
     * @param taskType       任务类型
     * @param input          任务输入
     * @param message        任务消息
     * @param timeoutSeconds 超时时间秒数
     * @param maxAttempts    最大尝试次数
     * @return 已创建任务
     */
    private JobRefDTO createQueuedTask(Long userId, Long accountId, Long articleId, String taskType, JsonNode input, String message, int timeoutSeconds, int maxAttempts, Long commandId) {
        Long workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(userId, "");
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(userId)
                .memberRole(WorkspaceService.ROLE_OWNER)
                .requestSource("web")
                .activePlatformAccountId(accountId)
                .traceId(UUID.randomUUID().toString())
                .build();
        JobCreateForm request = new JobCreateForm();
        request.setWorkspaceId(workspaceId);
        request.setCommandId(commandId);
        request.setAccountId(accountId);
        request.setArticleId(articleId);
        request.setJobType(taskType);
        request.setInputJson(PublishPayloads.toJsonString(input));
        request.setMessage(message);
        request.setTimeoutSeconds(timeoutSeconds);
        request.setMaxAttempts(maxAttempts);
        return jobApplicationService.createJobRef(context, request);
    }

    /**
     * 为文章封面生成创建平台 Command，保持接口契约。
     *
     * @param user    当前用户引用
     * @param account 平台账号快照
     * @param article 文章实体
     * @param input   任务输入
     * @return Command 记录
     */
    private Long createCoverGenerateCommandId(UserRefDTO user, PlatformAccountShellDTO account, ArticlePublishConfirmationSnapshotDTO article, JsonNode input) {
        if (user == null || user.userId() == null || article == null || article.articleId() == null) {
            return null;
        }
        Long workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name());
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(user.userId())
                .memberRole(WorkspaceService.ROLE_OWNER)
                .requestSource("web")
                .activePlatformAccountId(account == null ? null : account.getId())
                .traceId(UUID.randomUUID().toString())
                .build();
        CommandCreateForm request = new CommandCreateForm();
        request.setWorkspaceId(workspaceId);
        request.setActivePlatformAccountId(account == null ? null : account.getId());
        request.setCommandType("content.generate_media");
        request.setCommandSource("web");
        request.setIdempotencyKey("");
        request.setRiskLevel("normal");
        request.setRequiresConfirmation(false);
        request.setRequestJson(coverGenerateCommandRequestJson(article, input));
        request.setPolicySnapshotJson("{}");
        request.setMetaJson(coverGenerateCommandMetaJson());
        return commandApplicationService.createCommandId(context, request);
    }

    /**
     * 构造封面生成 Command 请求摘要。
     *
     * @param article 文章实体
     * @param input   任务输入
     * @return 请求 JSON
     */
    private String coverGenerateCommandRequestJson(ArticlePublishConfirmationSnapshotDTO article, JsonNode input) {
        ObjectNode request = objectNode();
        request.put("articleId", article.articleId());
        request.put("accountId", article.accountId());
        request.put("mediaType", "articleCover");
        request.put("titleOverride", nodeText(input == null ? null : input.get("title_override")));
        request.put("promptHint", nodeText(input == null ? null : input.get("prompt_hint")));
        return PublishPayloads.toJsonString(request);
    }

    /**
     * 构造封面生成 Command 元数据。
     *
     * @return 元数据 JSON
     */
    private String coverGenerateCommandMetaJson() {
        ObjectNode meta = objectNode();
        meta.put("commandEntry", "/publish/package/coverGenerate");
        meta.put("sourceTaskType", "cover_generate");
        meta.put("sourceService", "PublishConfirmationService");
        return PublishPayloads.toJsonString(meta);
    }

    /**
     * 序列化发布包摘要。
     *
     * @param publishPackage 发布包
     * @return 发布包摘要
     */
    private ObjectNode publishPackagePayload(TbPublishPackage publishPackage) {
        if (publishPackage == null) {
            return null;
        }
        ObjectNode payload = objectNode();
        payload.put("publishPackageId", publishPackage.getId());
        payload.put("workspaceId", publishPackage.getWorkspaceId());
        payload.put("contentItemId", publishPackage.getContentItemId());
        payload.put("commandId", publishPackage.getCommandId());
        payload.put("jobId", publishPackage.getJobId());
        payload.put("packageType", publishPackage.getPackageType());
        payload.put("platformKey", publishPackage.getPlatformKey());
        payload.put("contentType", publishPackage.getContentType());
        payload.put("title", publishPackage.getTitle());
        payload.put("status", publishPackage.getStatus());
        setValue(payload, "createTime", publishPackage.getCreateTime());
        setValue(payload, "updateTime", publishPackage.getUpdateTime());
        return payload;
    }

    /**
     * 构造任务提交成功响应。
     *
     * @param message 提示文案
     * @param taskId  任务 ID
     * @return 动作响应
     */
    private OperationResult taskSubmitted(String message, Long taskId) {
        ObjectNode payload = objectNode();
        payload.put("ok", true);
        payload.put("message", message);
        payload.put("task_id", taskId);
        return operationResult(payload);
    }

    /**
     * 构造封面访问地址。
     *
     * @param workspaceId 工作空间 ID
     * @param coverPath   封面对象存储 Key
     * @return 封面访问地址
     */
    private String coverUrl(Long workspaceId, String coverPath) {
        String value = PublishPayloads.text(coverPath);
        return value.isBlank() ? "" : objectStorageService.previewUrl(workspaceId, value);
    }

    /**
     * 校验文章是否属于当前工作区。
     *
     * @param userId     用户 ID
     * @param articleId  文章 ID
     * @return 工作区校验结果
     */
    private WorkspaceArticleResult resolveWorkspaceArticle(Long userId, Long articleId) {
        ArticlePublishConfirmationSnapshotDTO article = articleEditorService.findPublishConfirmationSnapshot(userId, articleId);
        if (article == null) {
            return new WorkspaceArticleResult(null, Code.ARTICLE_NOT_FOUND);
        }
        return new WorkspaceArticleResult(article, Code.SUCCESS);
    }

    /**
     * 构造错误动作响应。
     *
     * @param statusCode HTTP 状态码
     * @param message    错误文案
     * @return 动作响应
     */
    private OperationResult failure(Code code) {
        Code resolved = code == null ? Code.PARAM_VERIFY_FAILED : code;
        return new OperationResult(resolved, objectNode(), resolved.getMessage());
    }

    private UserRefDTO findUserRef(Long userId) {
        UserRefDTO user = userService == null ? null : userService.userRef(userId);
        return user == null || user.userId() == null ? null : user;
    }

    /**
     * 发布确认接口 typed 动作结果。
     *
     * @param payload      成功时的 typed 响应数据
     * @param code         失败时使用的业务错误码
     * @param message      失败提示文案
     * @param <T>          typed 响应类型
     */
    public record PublishResult<T>(T payload, Code code, String message) {
        public PublishResult {
            code = code == null ? Code.SUCCESS : code;
            message = PublishPayloads.valueOrEmpty(message);
        }

        public boolean success() {
            return Code.SUCCESS.equals(code);
        }
    }

    /**
     * 文章封面生成请求。
     *
     * @param title      标题覆盖文本
     * @param promptHint 封面提示词补充
     */
    record CoverGenerateRequest(String title, String promptHint) {

        static CoverGenerateRequest empty() {
            return new CoverGenerateRequest("", "");
        }
    }

    /**
     * 动作接口响应结果。
     *
     * @param payload    业务响应数据
     * @param code       失败时使用的业务错误码
     */
    record OperationResult(Code code, JsonNode payload, String message) {

        OperationResult {
            code = code == null ? Code.SUCCESS : code;
            if (payload == null) {
                payload = OBJECT_MAPPER.createObjectNode();
            }
            message = PublishPayloads.valueOrEmpty(message);
        }

        boolean success() {
            return Code.SUCCESS.equals(code);
        }
    }

    /**
     * 工作区文章校验结果。
     *
     * @param article    文章实体
     * @param code       失败时使用的业务错误码
     */
    private record WorkspaceArticleResult(ArticlePublishConfirmationSnapshotDTO article, Code code) {
    }
}
