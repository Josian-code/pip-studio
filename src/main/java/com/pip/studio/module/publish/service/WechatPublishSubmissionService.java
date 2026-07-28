package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountPublishCredentialDTO;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.content.model.dto.ArticleMediaContextDTO;
import com.pip.studio.module.content.model.dto.ArticlePublishSnapshotDTO;
import com.pip.studio.module.content.model.dto.StickerPostPublishPayloadSnapshot;
import com.pip.studio.module.content.model.dto.StickerPostPublishPayloadResult;
import com.pip.studio.module.content.service.ArticleEditorService;
import com.pip.studio.module.material.service.ArticleMediaService;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatNewspicDraftRequest;
import com.pip.studio.module.external.publish.wechat.client.PublishClient;
import com.pip.studio.module.external.publish.wechat.model.dto.WechatDraftCreationResult;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.material.service.MediaReferenceService;
import com.pip.studio.module.publish.entity.TbPublishAttempt;
import com.pip.studio.module.publish.entity.TbPublishPackage;
import com.pip.studio.module.publish.model.form.WechatStickerPostDraftForm;
import com.pip.studio.module.publish.model.form.WechatStickerPostDraftImageForm;
import com.pip.studio.module.publish.model.vo.WechatPublishActionVO;
import com.pip.studio.module.publish.model.vo.WechatPublishRequirementsVO;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 微信发布提交用例服务。
 */
@Service
@RequiredArgsConstructor
public class WechatPublishSubmissionService {

    private static final String STATUS_PUBLISHED = "published";
    private static final List<String> FAILED_IMAGE_STATUSES = List.of("failed", "error", "partial_failed");
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final UserService userApplicationService;
    private final PlatformAccountService platformAccountService;
    private final ArticleEditorService articleEditorService;
    private final ArticleMediaService articleMediaService;
    private final ContentService contentApplicationService;
    private final PublishService publishApplicationService;
    private final WorkspaceService workspaceApplicationService;
    private final CommandService commandApplicationService;
    private final JobService jobApplicationService;
    private final MediaReferenceService mediaReferenceService;
    private final PublishClient publishClient;

    /**
     * 提交公众号文章草稿创建任务并返回 typed HTTP 边界响应。
     *
     * @param user      当前用户引用
     * @param articleId 文章 ID
     * @param title     发布标题
     * @param summary   发布摘要
     * @param coverFile 封面文件
     * @param commandId Command ID
     * @return 提交结果
     */
    @Transactional(rollbackFor = Exception.class)
    public WechatPublishResult submitArticleDraftAction(UserRefDTO user, Long articleId, String title, String summary, MultipartFile coverFile, Long commandId) {
        return toWechatPublishResult(submitArticleDraft(user, articleId, title, summary, coverFile, commandId));
    }

    /**
     * 提交公众号文章草稿创建任务并返回 typed HTTP 边界响应。
     *
     * @param userId    当前用户 ID
     * @param articleId 文章 ID
     * @param title     发布标题
     * @param summary   发布摘要
     * @param coverFile 封面文件
     * @param commandId Command ID
     * @return 提交结果
     */
    @Transactional(rollbackFor = Exception.class)
    public WechatPublishResult submitArticleDraftAction(Long userId, Long articleId, String title, String summary, MultipartFile coverFile, Long commandId) {
        UserRefDTO user = findUserRef(userId);
        return user == null
                ? toWechatPublishResult(failure(Code.USER_NOT_FOUND))
                : submitArticleDraftAction(user, articleId, title, summary, coverFile, commandId);
    }

    private PublishResult submitArticleDraft(UserRefDTO user, Long articleId, String title, String summary, MultipartFile coverFile, Long commandId) {
        WorkspaceArticleResult resolved = resolveWorkspaceArticle(user.userId(), articleId);
        if (resolved.article() == null) {
            return failure(resolved.code());
        }
        ArticlePublishSnapshotDTO article = resolved.article();
        if (STATUS_PUBLISHED.equals(PublishPayloads.text(article.status()))) {
            return failure(Code.STATUS_ERROR);
        }
        PlatformAccountShellDTO platformAccount = platformAccountService.activeShell(user.userId());
        PlatformAccountPublishCredentialDTO credential = platformAccountService.wechatPublishCredential(user.userId(), platformAccount);
        JsonNode publishRequirements = buildPublishRequirements(platformAccount, credential);
        if (!Boolean.TRUE.equals(booleanValue(publishRequirements, "ready"))) {
            ObjectNode payload = objectNode();
            payload.set("publishRequirements", publishRequirements);
            return publishResult(Code.ACCOUNT_CONFIG_INVALID, payload);
        }

        article = articleEditorService.savePublishContent(article.articleId(), title, summary);
        String coverPath = PublishPayloads.valueOrEmpty(article.coverImagePath()).strip();
        try {
            ArticleMediaContextDTO articleMediaContext = contentApplicationService.requireArticleMediaContext(article.articleId());
            String uploadedCoverPath = articleMediaService.saveCoverUpload(user, articleMediaContext, coverFile);
            if (!uploadedCoverPath.isBlank()) {
                coverPath = uploadedCoverPath;
            }
        } catch (IOException ex) {
            return failure(Code.FILE_UPLOAD_INVALID);
        }

        ObjectNode input = objectNode();
        input.put("article_id", articleId);
        input.put("cover_path", coverPath);
        putIfPresent(input, "platformAccountId", platformAccount == null ? null : platformAccount.getId());
        CommandRefDTO publishCommand;
        if (commandId == null) {
            publishCommand = createArticlePublishCommand(user, platformAccount, article, title, summary, coverPath);
            commandId = publishCommand == null ? null : publishCommand.commandId();
        } else {
            Long workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name());
            publishCommand = commandApplicationService.requireCommandRef(workspaceId, commandId);
        }
        PublishResult commandGate = requireApprovedPublishCommand(publishCommand);
        if (commandGate != null) {
            return commandGate;
        }
        if (commandId != null) {
            input.put("commandId", commandId);
        }
        JobRefDTO task = createQueuedTask(user.userId(), article.accountId(), articleId, "article_publish", input, "正在准备发送草稿", 120, 2, commandId);
        TbPublishPackage publishPackage = publishApplicationService.prepareArticleDraftPackage(user, platformAccount, article, task, coverPath);
        Long publishPackageId = publishPackage == null ? null : publishPackage.getId();
        if (publishPackageId != null) {
            input.put("publish_package_id", publishPackageId);
            input.put("publishPackageId", publishPackageId);
            task = jobApplicationService.updateJobInputRef(task.workspaceId(), task.jobId(), input);
        }
        return taskSubmitted("发布任务已提交。", task.jobId(), publishPackageId);
    }

    /**
     * 提交公众号贴图草稿创建请求并返回 typed HTTP 边界响应。
     *
     * @param user    当前用户引用
     * @param request 草稿创建请求
     * @return 提交结果
     */
    @Transactional(rollbackFor = Exception.class)
    public WechatPublishResult submitStickerPostDraftAction(UserRefDTO user, WechatStickerPostDraftForm request) {
        return toWechatPublishResult(submitStickerPostDraft(user, request));
    }

    /**
     * 提交公众号贴图草稿创建请求并返回 typed HTTP 边界响应。
     *
     * @param userId  当前用户 ID
     * @param request 草稿创建请求
     * @return 提交结果
     */
    @Transactional(rollbackFor = Exception.class)
    public WechatPublishResult submitStickerPostDraftAction(Long userId, WechatStickerPostDraftForm request) {
        UserRefDTO user = findUserRef(userId);
        return user == null
                ? toWechatPublishResult(failure(Code.USER_NOT_FOUND))
                : submitStickerPostDraftAction(user, request);
    }

    private PublishResult submitStickerPostDraft(UserRefDTO user, WechatStickerPostDraftForm request) {
        PlatformAccountShellDTO platformAccount = platformAccountService.activeShell(user.userId());
        return submitStickerPostDraftForAccount(user, platformAccount, request);
    }

    /**
     * 按指定公众号账号提交公众号贴图草稿创建请求。
     *
     * @param user            当前用户引用
     * @param platformAccount 指定平台账号快照
     * @param request         草稿创建请求
     * @return 提交结果
     */
    private PublishResult submitStickerPostDraftForAccount(UserRefDTO user, PlatformAccountShellDTO platformAccount, WechatStickerPostDraftForm request) {
        return submitStickerPostDraftForAccountAction(user, platformAccount, stickerDraftRequest(request));
    }

    /**
     * 按指定公众号账号提交公众号贴图草稿创建请求。
     *
     * @param user            当前用户引用
     * @param platformAccount 指定平台账号快照
     * @param request         草稿创建请求
     * @return 提交结果
     */
    @Transactional(rollbackFor = Exception.class)
    public WechatPublishResult submitStickerPostDraftForAccount(UserRefDTO user, PlatformAccountShellDTO platformAccount, StickerDraftRequest request) {
        return toWechatPublishResult(submitStickerPostDraftForAccountAction(user, platformAccount, request));
    }

    private PublishResult submitStickerPostDraftForAccountAction(UserRefDTO user, PlatformAccountShellDTO platformAccount, StickerDraftRequest request) {
        PlatformAccountPublishCredentialDTO credential = platformAccountService.wechatPublishCredential(user.userId(), platformAccount);
        JsonNode requirements = buildPublishRequirements(platformAccount, credential);
        if (!Boolean.TRUE.equals(booleanValue(requirements, "ready"))) {
            return failure(Code.ACCOUNT_CONFIG_INVALID);
        }
        ObjectNode payload = stickerDraftPayload(request);
        String title = firstText(payload, "title");
        if (title.isBlank()) {
            return failure(Code.STICKER_PARAM_INVALID);
        }
        if (title.length() > 32) {
            return failure(Code.STICKER_PARAM_INVALID);
        }
        TbPublishPackage publishPackage = null;
        try {
            Long commandId = resolveOrCreateCommandId(user, platformAccount, payload, "publish.create_wechat_draft", "high", "/publish/package/submitDraft", stickerPublishCommandRequestJson(payload));
            if (commandId != null) {
                payload.put("commandId", commandId);
            }
            PublishResult commandGate = requireApprovedPublishCommand(user, commandId);
            if (commandGate != null) {
                return commandGate;
            }
            StickerPostPublishPayloadResult contentResult = contentApplicationService.saveStickerPostPublishPayload(user, platformAccount, stickerPublishSnapshot(payload, null));
            mergeStickerPublishPayload(payload, contentResult);
            Long contentItemId = contentResult == null ? null : contentResult.contentItemId();
            if (contentItemId != null) {
                payload.put("contentItemId", contentItemId);
            }
            publishPackage = publishApplicationService.prepareStickerDraftPackage(user, platformAccount, contentItemId, title, payload);
            stickerImageValuesOrRaise(payload.get("images"));
            Long publishPackageId = publishPackage == null ? null : publishPackage.getId();
            if (publishPackage != null) {
                payload.put("publishPackageId", publishPackageId);
                payload.put("publish_package_id", publishPackageId);
            }
            JobRefDTO task = createQueuedTask(
                    user.userId(),
                    platformAccount == null ? null : platformAccount.getId(),
                    null,
                    "sticker_publish",
                    payload,
                    "公众号贴图发布任务已提交",
                    120,
                    2,
                    commandId
            );
            if (publishPackageId != null) {
                publishApplicationService.markPackageSubmitted(user, platformAccount, publishPackageId, task.jobId());
            }
            return stickerTaskSubmitted("公众号贴图发布任务已提交。", task.jobId(), publishPackageId, contentItemId);
        } catch (BusinessException ex) {
            recordStickerPublishAttempt(user, platformAccount, publishPackage, false, ex.getMessage(), stickerPublishFailurePayload(ex.getMessage()));
            return failure(Code.getCodeByCodeInt(ex.getCodeInt()));
        } catch (IllegalArgumentException ex) {
            recordStickerPublishAttempt(user, platformAccount, publishPackage, false, ex.getMessage(), stickerPublishFailurePayload(ex.getMessage()));
            return failure(Code.STICKER_PARAM_INVALID);
        } catch (Exception ex) {
            recordStickerPublishAttempt(user, platformAccount, publishPackage, false, "公众号贴图草稿发送失败：" + ex.getMessage(), stickerPublishFailurePayload(ex.getMessage()));
            return failure(Code.STICKER_PUBLISH_FAILED);
        }
    }

    /**
     * 执行已入队的公众号贴图草稿 Job，真实调用微信并写回发布事实。
     *
     * @param task 已认领的 Job
     * @return 发布执行结果
     */
    public StickerDraftPublishResult executeStickerPostDraftJob(JobRefDTO task) {
        if (task == null || task.jobId() == null) {
            return stickerPublishFailure(null, null, null, null, null, null, "公众号贴图发布任务不存在。");
        }
        UserRefDTO user = findUserRef(task.userId());
        if (user == null) {
            return stickerPublishFailure(null, null, null, task, null, null, "公众号贴图发布任务对应的用户不存在。");
        }
        ObjectNode payload = parseObjectPayload(task.inputJson());
        if (task.commandId() != null && firstLong(payload, "commandId", "command_id") == null) {
            payload.put("commandId", task.commandId());
        }
        PlatformAccountShellDTO platformAccount = task.accountId() == null
                ? platformAccountService.activeShell(user.userId())
                : platformAccountService.shellById(user.userId(), task.accountId());
        return executeStickerPostDraftPayload(user, platformAccount, payload, task);
    }

    /**
     * 在已有 Job 链路中同步执行公众号贴图草稿创建，不再额外创建子 Job。
     *
     * @param user            当前用户引用
     * @param platformAccount 平台账号快照
     * @param request         草稿创建请求
     * @param task            当前 Job，可为空
     * @return 发布执行结果
     */
    public StickerDraftPublishResult executeStickerPostDraftForAccount(UserRefDTO user, PlatformAccountShellDTO platformAccount, StickerDraftRequest request, JobRefDTO task) {
        return executeStickerPostDraftPayload(user, platformAccount, stickerDraftPayload(request), task);
    }

    private StickerDraftPublishResult executeStickerPostDraftPayload(UserRefDTO user, PlatformAccountShellDTO platformAccount, ObjectNode payload, JobRefDTO task) {
        TbPublishPackage publishPackage = null;
        Long commandId = firstLong(payload, "commandId", "command_id");
        if (commandId == null && task != null) {
            commandId = task.commandId();
        }
        try {
            publishPackage = resolvePublishPackage(user, firstLong(payload, "publishPackageId", "publish_package_id"));
            PlatformAccountPublishCredentialDTO credential = platformAccountService.wechatPublishCredential(user.userId(), platformAccount);
            JsonNode requirements = buildPublishRequirements(platformAccount, credential);
            if (!Boolean.TRUE.equals(booleanValue(requirements, "ready"))) {
                throw new BusinessException(Code.ACCOUNT_CONFIG_INVALID);
            }
            if (commandId != null) {
                payload.put("commandId", commandId);
                PublishResult commandGate = requireApprovedPublishCommand(user, commandId);
                if (commandGate != null) {
                    throw new BusinessException(Code.COMMAND_STATUS_INVALID);
                }
            }
            String title = firstText(payload, "title");
            if (title.isBlank()) {
                throw new BusinessException(Code.STICKER_PARAM_INVALID);
            }
            if (title.length() > 32) {
                throw new BusinessException(Code.STICKER_PARAM_INVALID);
            }
            String content = firstText(payload, "content", "caption");
            StickerPostPublishPayloadResult contentResult = contentApplicationService.saveStickerPostPublishPayload(user, platformAccount, stickerPublishSnapshot(payload, null));
            mergeStickerPublishPayload(payload, contentResult);
            Long contentItemId = contentResult == null ? null : contentResult.contentItemId();
            if (contentItemId != null) {
                payload.put("contentItemId", contentItemId);
            }
            if (publishPackage == null) {
                publishPackage = publishApplicationService.prepareStickerDraftPackage(user, platformAccount, contentItemId, title, payload);
            }
            if (publishPackage != null) {
                payload.put("publishPackageId", publishPackage.getId());
                payload.put("publish_package_id", publishPackage.getId());
                if (task != null) {
                    publishApplicationService.markPackageSubmitted(user, platformAccount, publishPackage.getId(), task.jobId());
                }
            }
            ArrayList<String> imageValues = stickerImageValuesOrRaise(payload.get("images"));
            ArrayList<Path> mediaPaths = new ArrayList<>();
            for (String imageValue : imageValues) {
                mediaPaths.add(mediaReferenceService.resolveMediaPath(imageValue));
            }
            WechatDraftCreationResult draft;
            try {
                draft = publishClient.createNewspicDraft(new WechatNewspicDraftRequest(
                        credential.getWechatAppId(),
                        credential.getWechatSecret(),
                        title,
                        mediaPaths,
                        content
                ));
            } finally {
                deleteTemporaryObjectFiles(mediaPaths);
            }
            ObjectNode response = objectNode();
            response.put("ok", true);
            response.put("message", "公众号贴图草稿已发送到微信草稿箱。");
            response.put("media_id", draft.mediaId());
            response.put("image_count", draft.imageCount());
            response.put("published", true);
            if (publishPackage != null) {
                response.put("publishPackageId", publishPackage.getId());
            }
            if (commandId != null) {
                response.put("commandId", commandId);
            }
            if (task != null) {
                response.put("taskId", task.jobId());
            }
            StickerPostPublishPayloadResult publishedContentResult = contentApplicationService.saveStickerPostPublishPayload(user, platformAccount, stickerPublishSnapshot(payload, response));
            mergeStickerPublishPayload(payload, publishedContentResult);
            Long publishedContentItemId = publishedContentResult == null ? null : publishedContentResult.contentItemId();
            response.put("contentItemId", publishedContentItemId);
            TbPublishAttempt attempt = recordStickerPublishAttempt(user, platformAccount, publishPackage, true, firstText(response, "message"), response);
            return new StickerDraftPublishResult(true, firstText(response, "message"), new StickerDraftPublishOutput(
                    publishedContentItemId,
                    publishPackage == null ? null : publishPackage.getId(),
                    attempt == null ? null : attempt.getId(),
                    draft.mediaId(),
                    draft.imageCount(),
                    "",
                    commandId
            ));
        } catch (BusinessException ex) {
            return stickerPublishFailure(user, platformAccount, publishPackage, task, commandId, Code.getCodeByCodeInt(ex.getCodeInt()), ex.getMessage());
        } catch (IllegalArgumentException ex) {
            return stickerPublishFailure(user, platformAccount, publishPackage, task, commandId, Code.STICKER_PARAM_INVALID, ex.getMessage());
        } catch (Exception ex) {
            return stickerPublishFailure(user, platformAccount, publishPackage, task, commandId, Code.STICKER_PUBLISH_FAILED, "公众号贴图草稿发送失败：" + ex.getMessage());
        }
    }

    private WechatPublishResult toWechatPublishResult(PublishResult result) {
        WechatPublishActionVO payload = toWechatPublishActionVO(result == null ? null : result.payload());
        Code code = result == null ? Code.PARAM_VERIFY_FAILED : result.code();
        String message = Code.SUCCESS.equals(code) && payload != null ? text(payload.getMessage()) : code.getMessage();
        return new WechatPublishResult(
                payload,
                code,
                message
        );
    }

    StickerDraftRequest stickerDraftRequest(WechatStickerPostDraftForm form) {
        if (form == null) {
            return StickerDraftRequest.empty();
        }
        return new StickerDraftRequest(
                form.getCommandId(),
                form.getContentItemId(),
                form.getTitle(),
                form.getContent(),
                form.getCaption(),
                form.getSourceType(),
                form.getHotspotId(),
                form.getHotspotTitle(),
                form.getHotspotSummary(),
                form.getSourceUrl(),
                form.getSourceContentItemId(),
                form.getLinkTitle(),
                form.getLinkSummary(),
                form.getImageTitle(),
                form.getImagePoints(),
                form.getUploadTitle(),
                form.getUploadText(),
                form.getKeyPoints(),
                stickerDraftImageRequests(form.getImages())
        );
    }

    WechatPublishActionVO toWechatPublishActionVO(JsonNode source) {
        return WechatPublishActionVO.builder()
                .ok(booleanValue(source, "ok"))
                .message(firstText(source, "message"))
                .taskId(firstLong(source, "taskId", "task_id"))
                .publishPackageId(firstLong(source, "publishPackageId", "publish_package_id"))
                .commandId(firstLong(source, "commandId", "command_id"))
                .commandStatus(firstText(source, "commandStatus"))
                .requiresConfirmation(booleanValue(source, "requiresConfirmation"))
                .riskLevel(firstText(source, "riskLevel"))
                .nextAction(firstText(source, "nextAction"))
                .publishRequirements(toWechatPublishRequirementsVO(firstObject(source, "publishRequirements", "publish_requirements")))
                .mediaId(firstText(source, "mediaId", "media_id"))
                .imageCount(firstInteger(source, "imageCount", "image_count"))
                .contentItemId(firstLong(source, "contentItemId", "content_item_id"))
                .build();
    }

    ObjectNode stickerDraftPayload(StickerDraftRequest request) {
        StickerDraftRequest source = request == null ? StickerDraftRequest.empty() : request;
        ObjectNode payload = objectNode();
        putIfPresent(payload, "commandId", source.commandId());
        putIfPresent(payload, "contentItemId", source.contentItemId());
        putIfPresent(payload, "title", source.title());
        putIfPresent(payload, "content", source.content());
        putIfPresent(payload, "caption", source.caption());
        putIfPresent(payload, "sourceType", source.sourceType());
        putIfPresent(payload, "hotspotId", source.hotspotId());
        putIfPresent(payload, "hotspotTitle", source.hotspotTitle());
        putIfPresent(payload, "hotspotSummary", source.hotspotSummary());
        putIfPresent(payload, "sourceUrl", source.sourceUrl());
        putIfPresent(payload, "sourceContentItemId", source.sourceContentItemId());
        putIfPresent(payload, "linkTitle", source.linkTitle());
        putIfPresent(payload, "linkSummary", source.linkSummary());
        putIfPresent(payload, "imageTitle", source.imageTitle());
        putIfPresent(payload, "imagePoints", source.imagePoints());
        putIfPresent(payload, "uploadTitle", source.uploadTitle());
        putIfPresent(payload, "uploadText", source.uploadText());
        putIfPresent(payload, "keyPoints", source.keyPoints());
        payload.set("images", stickerDraftImages(source.images()));
        return payload;
    }

    private List<StickerDraftImageRequest> stickerDraftImageRequests(List<WechatStickerPostDraftImageForm> images) {
        ArrayList<StickerDraftImageRequest> result = new ArrayList<>();
        if (images == null) {
            return result;
        }
        for (WechatStickerPostDraftImageForm image : images) {
            if (image == null) {
                continue;
            }
            result.add(new StickerDraftImageRequest(
                    image.getUrl(),
                    image.getPath(),
                    image.getName(),
                    image.getStatus(),
                    image.getError(),
                    image.getMessage()
            ));
        }
        return result;
    }

    private ArrayNode stickerDraftImages(List<StickerDraftImageRequest> images) {
        ArrayNode result = arrayNode();
        if (images == null) {
            return result;
        }
        for (StickerDraftImageRequest image : images) {
            if (image == null) {
                continue;
            }
            ObjectNode item = objectNode();
            putIfPresent(item, "url", image.url());
            putIfPresent(item, "path", image.path());
            putIfPresent(item, "name", image.name());
            putIfPresent(item, "status", image.status());
            putIfPresent(item, "error", image.error());
            putIfPresent(item, "message", image.message());
            result.add(item);
        }
        return result;
    }

    private WechatPublishRequirementsVO toWechatPublishRequirementsVO(JsonNode payload) {
        if (payload == null || payload.isEmpty()) {
            return null;
        }
        return WechatPublishRequirementsVO.builder()
                .ready(booleanValue(payload, "ready"))
                .blockers(stringList(payload.get("blockers")))
                .message(firstText(payload, "message"))
                .accountName(firstText(payload, "accountName", "account_name"))
                .accountId(longValue(firstNotBlank(payload.get("accountId"), payload.get("account_id"))))
                .build();
    }

    private JsonNode firstObject(JsonNode payload, String... keys) {
        if (payload == null || !payload.isObject()) {
            return null;
        }
        for (String key : keys) {
            JsonNode value = payload.get(key);
            if (value != null && value.isObject()) {
                return value;
            }
        }
        return null;
    }

    private List<String> stringList(JsonNode value) {
        List<String> result = new ArrayList<>();
        if (value == null || !value.isArray()) {
            return result;
        }
        for (JsonNode item : value) {
            String text = nodeText(item);
            if (!text.isBlank()) {
                result.add(text);
            }
        }
        return result;
    }

    private String firstText(JsonNode payload, String... keys) {
        for (String key : keys) {
            String value = nodeText(field(payload, key));
            if (!value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private Long firstLong(JsonNode payload, String... keys) {
        for (String key : keys) {
            Long value = nodeLong(field(payload, key));
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private Integer firstInteger(JsonNode payload, String... keys) {
        Long value = firstLong(payload, keys);
        return value == null ? null : value.intValue();
    }

    private Boolean booleanValue(JsonNode payload, String key) {
        JsonNode value = field(payload, key);
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        String text = nodeText(value).trim().toLowerCase(Locale.ROOT);
        if (text.isBlank()) {
            return null;
        }
        return "1".equals(text) || "true".equals(text) || "yes".equals(text) || "on".equals(text);
    }

    private JsonNode field(JsonNode payload, String key) {
        return payload == null || payload.isNull() ? null : payload.get(key);
    }

    private String nodeText(JsonNode value) {
        return value == null || value.isNull() ? "" : value.asText("");
    }

    private Long nodeLong(JsonNode value) {
        try {
            if (value == null || value.isNull()) {
                return null;
            }
            if (value.isNumber()) {
                return value.asLong();
            }
            String text = nodeText(value).trim();
            return text.isBlank() ? null : Long.parseLong(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private void putIfPresent(ObjectNode payload, String key, Object value) {
        if (value == null) {
            return;
        }
        if (value instanceof String text && text.isBlank()) {
            return;
        }
        if (value instanceof Long longValue) {
            payload.put(key, longValue);
        } else if (value instanceof Integer intValue) {
            payload.put(key, intValue);
        } else if (value instanceof Boolean booleanValue) {
            payload.put(key, booleanValue);
        } else if (value instanceof JsonNode node) {
            payload.set(key, node);
        } else {
            payload.put(key, String.valueOf(value));
        }
    }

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

    private CommandRefDTO createArticlePublishCommand(UserRefDTO user, PlatformAccountShellDTO account, ArticlePublishSnapshotDTO article, String title, String summary, String coverPath) {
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
        request.setCommandType("publish.create_wechat_draft");
        request.setCommandSource("web");
        request.setIdempotencyKey("");
        request.setRiskLevel("high");
        request.setRequiresConfirmation(false);
        request.setRequestJson(articlePublishCommandRequestJson(article, title, summary, coverPath));
        request.setPolicySnapshotJson("{}");
        request.setMetaJson(articlePublishCommandMetaJson());
        Long commandId = commandApplicationService.createCommandId(context, request);
        return commandId == null ? null : commandApplicationService.requireCommandRef(workspaceId, commandId);
    }

    private Long resolveOrCreateCommandId(UserRefDTO user, PlatformAccountShellDTO account, JsonNode payload, String commandType, String riskLevel, String commandEntry, String requestJson) {
        if (user == null || user.userId() == null) {
            return null;
        }
        Long workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name());
        Long existingCommandId = firstLong(payload, "commandId", "command_id");
        if (existingCommandId != null) {
            commandApplicationService.requireCommandRef(workspaceId, existingCommandId);
            return existingCommandId;
        }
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
        request.setCommandType(commandType);
        request.setCommandSource("web");
        request.setIdempotencyKey("");
        request.setRiskLevel(riskLevel);
        request.setRequiresConfirmation(false);
        request.setRequestJson(text(requestJson).isBlank() ? "{}" : requestJson);
        request.setPolicySnapshotJson("{}");
        request.setMetaJson(commandMetaJson(commandEntry));
        return commandApplicationService.createCommandId(context, request);
    }

    private PublishResult requireApprovedPublishCommand(CommandRefDTO command) {
        if (command == null) {
            return null;
        }
        if (CommandService.STATUS_APPROVED.equals(command.status())) {
            return null;
        }
        String message = commandApplicationService.isAwaitingConfirmation(command)
                ? "发布 Command 已创建，请确认后再发送到微信草稿箱。"
                : "发布 Command 状态不允许执行。";
        ObjectNode payload = objectNode();
        payload.put("commandId", command.commandId());
        payload.put("commandStatus", command.status());
        payload.put("requiresConfirmation", command.requiresConfirmation());
        payload.put("riskLevel", command.riskLevel());
        payload.put("nextAction", commandApplicationService.isAwaitingConfirmation(command) ? "confirmCommand" : "none");
        return publishResult(Code.COMMAND_STATUS_INVALID, payload);
    }

    private PublishResult requireApprovedPublishCommand(UserRefDTO user, Long commandId) {
        if (user == null || user.userId() == null || commandId == null) {
            return null;
        }
        Long workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name());
        CommandRefDTO command = commandApplicationService.requireCommandRef(workspaceId, commandId);
        return requireApprovedPublishCommand(command);
    }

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
        List<String> blockerTexts = stringList(blockers);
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

    private WorkspaceArticleResult resolveWorkspaceArticle(Long userId, Long articleId) {
        ArticlePublishSnapshotDTO article = contentApplicationService.findArticlePublishSnapshot(articleId);
        if (article == null || userId == null || !userId.equals(article.userId())) {
            return new WorkspaceArticleResult(null, Code.ARTICLE_NOT_FOUND);
        }
        return new WorkspaceArticleResult(article, Code.SUCCESS);
    }

    private ArrayList<String> stickerImageValuesOrRaise(JsonNode images) {
        ArrayNode imageItems = arrayValue(images);
        if (imageItems.isEmpty()) {
            throw new BusinessException(Code.STICKER_IMAGE_COUNT_INVALID);
        }
        if (imageItems.size() > 20) {
            throw new BusinessException(Code.STICKER_IMAGE_COUNT_INVALID);
        }
        ArrayList<String> imageValues = new ArrayList<>();
        int failedCount = 0;
        int missingCount = 0;
        for (JsonNode item : imageItems) {
            String value;
            if (item != null && item.isObject()) {
                String status = firstText(item, "status", "image_status").toLowerCase(Locale.ROOT);
                value = firstText(item, "url", "path");
                boolean hasFailureMessage = !firstText(item, "error").isBlank()
                        || (!firstText(item, "message").isBlank() && value.isBlank());
                if (FAILED_IMAGE_STATUSES.contains(status) || hasFailureMessage) {
                    failedCount++;
                    continue;
                }
            } else {
                value = text(item);
            }
            if (value.isBlank()) {
                missingCount++;
                continue;
            }
            imageValues.add(value);
        }
        if (failedCount > 0) {
            throw new BusinessException(Code.STICKER_IMAGE_GENERATION_FAILED);
        }
        if (missingCount > 0) {
            throw new BusinessException(Code.STICKER_IMAGE_COUNT_INVALID);
        }
        return imageValues;
    }

    private TbPublishAttempt recordStickerPublishAttempt(UserRefDTO user, PlatformAccountShellDTO account, TbPublishPackage publishPackage, boolean success, String message, JsonNode response) {
        try {
            return publishApplicationService.recordStickerDraftAttempt(user, account, publishPackage, success, message, response);
        } catch (Exception ignored) {
            // Publish 骨架记录不能影响当前贴图发布响应。
            return null;
        }
    }

    private TbPublishPackage resolvePublishPackage(UserRefDTO user, Long publishPackageId) {
        if (user == null || user.userId() == null || publishPackageId == null) {
            return null;
        }
        Long workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(user.userId(), user.name());
        return publishApplicationService.requirePublishPackage(workspaceId, publishPackageId);
    }

    private StickerDraftPublishResult stickerPublishFailure(
            UserRefDTO user,
            PlatformAccountShellDTO account,
            TbPublishPackage publishPackage,
            JobRefDTO task,
            Long commandId,
            Code code,
            String message
    ) {
        ObjectNode response = stickerPublishFailurePayload(message);
        if (task != null && task.jobId() != null) {
            response.put("taskId", task.jobId());
        }
        if (publishPackage != null && publishPackage.getId() != null) {
            response.put("publishPackageId", publishPackage.getId());
        }
        if (commandId != null) {
            response.put("commandId", commandId);
        }
        Code safeCode = code == null ? Code.STICKER_PUBLISH_FAILED : code;
        response.put("errorCode", safeCode.getCode());
        TbPublishAttempt attempt = recordStickerPublishAttempt(user, account, publishPackage, false, message, response);
        return new StickerDraftPublishResult(false, text(message), new StickerDraftPublishOutput(
                publishPackage == null ? null : publishPackage.getContentItemId(),
                publishPackage == null ? null : publishPackage.getId(),
                attempt == null ? null : attempt.getId(),
                "",
                null,
                text(message),
                commandId
        ));
    }

    private void deleteTemporaryObjectFiles(List<Path> mediaPaths) {
        if (mediaPaths == null || mediaPaths.isEmpty()) {
            return;
        }
        for (Path mediaPath : mediaPaths) {
            mediaReferenceService.deleteTemporaryObjectFile(mediaPath);
        }
    }

    private ObjectNode stickerPublishFailurePayload(String message) {
        ObjectNode payload = objectNode();
        payload.put("ok", false);
        payload.put("message", text(message));
        return payload;
    }

    private StickerPostPublishPayloadSnapshot stickerPublishSnapshot(JsonNode requestPayload, JsonNode publishResult) {
        return new StickerPostPublishPayloadSnapshot(requestPayload, publishResult);
    }

    private void mergeStickerPublishPayload(ObjectNode payload, StickerPostPublishPayloadResult result) {
        if (payload == null || result == null || result.requestPayload() == null || result.requestPayload().isNull()) {
            return;
        }
        if (result.requestPayload().isObject()) {
            payload.setAll((ObjectNode) result.requestPayload());
        }
    }

    private String articlePublishCommandRequestJson(ArticlePublishSnapshotDTO article, String title, String summary, String coverPath) {
        ObjectNode request = objectNode();
        request.put("articleId", article.articleId());
        request.put("accountId", article.accountId());
        request.put("title", PublishPayloads.valueOrEmpty(title));
        request.put("summaryLength", PublishPayloads.valueOrEmpty(summary).length());
        request.put("hasCover", !PublishPayloads.valueOrEmpty(coverPath).isBlank());
        return PublishPayloads.toJsonString(request);
    }

    private String articlePublishCommandMetaJson() {
        ObjectNode meta = objectNode();
        meta.put("publishEntry", "/publish/package/submitDraft");
        meta.put("jobType", "article_publish");
        meta.put("service", "WechatPublishSubmissionService");
        return PublishPayloads.toJsonString(meta);
    }

    private String stickerPublishCommandRequestJson(JsonNode payload) {
        ObjectNode request = objectNode();
        Long contentItemId = firstLong(payload, "contentItemId", "content_item_id");
        if (contentItemId == null) {
            request.putNull("contentItemId");
        } else {
            request.put("contentItemId", contentItemId);
        }
        request.put("contentType", ContentService.CONTENT_TYPE_STICKER_POST);
        request.put("title", firstText(payload, "title"));
        JsonNode images = payload == null ? null : payload.get("images");
        request.put("imageCount", images != null && images.isArray() ? images.size() : 0);
        return PublishPayloads.toJsonString(request);
    }

    private String commandMetaJson(String commandEntry) {
        ObjectNode meta = objectNode();
        meta.put("commandEntry", text(commandEntry));
        meta.put("service", "WechatPublishSubmissionService");
        return PublishPayloads.toJsonString(meta);
    }

    private PublishResult taskSubmitted(String message, Long taskId, Long publishPackageId) {
        ObjectNode payload = objectNode();
        payload.put("ok", true);
        payload.put("message", message);
        payload.put("task_id", taskId);
        if (publishPackageId != null) {
            payload.put("publishPackageId", publishPackageId);
        }
        return publishResult(payload);
    }

    private PublishResult stickerTaskSubmitted(String message, Long taskId, Long publishPackageId, Long contentItemId) {
        ObjectNode payload = objectNode();
        payload.put("ok", true);
        payload.put("message", message);
        payload.put("task_id", taskId);
        payload.put("taskId", taskId);
        if (publishPackageId != null) {
            payload.put("publishPackageId", publishPackageId);
            payload.put("publish_package_id", publishPackageId);
        }
        if (contentItemId != null) {
            payload.put("contentItemId", contentItemId);
            payload.put("content_item_id", contentItemId);
        }
        return publishResult(payload);
    }

    private PublishResult failure(Code code) {
        Code resolved = code == null ? Code.PARAM_VERIFY_FAILED : code;
        return publishResult(resolved, objectNode());
    }

    private PublishResult publishResult(JsonNode payload) {
        return publishResult(Code.SUCCESS, payload);
    }

    private PublishResult publishResult(Code code, JsonNode payload) {
        return new PublishResult(code, payload == null ? objectNode() : payload);
    }

    private UserRefDTO findUserRef(Long userId) {
        UserRefDTO user = userApplicationService == null ? null : userApplicationService.userRef(userId);
        return user == null || user.userId() == null ? null : user;
    }

    private ObjectNode parseObjectPayload(String json) {
        try {
            JsonNode parsed = OBJECT_MAPPER.readTree(PublishPayloads.blankDefault(json, "{}"));
            if (parsed != null && parsed.isObject()) {
                return ((ObjectNode) parsed).deepCopy();
            }
        } catch (Exception ignored) {
            // Invalid job input is handled as empty payload and then fails normal business validation.
        }
        return objectNode();
    }

    private ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    private ArrayNode arrayNode() {
        return OBJECT_MAPPER.createArrayNode();
    }

    private ArrayNode arrayValue(JsonNode value) {
        ArrayNode result = arrayNode();
        if (value == null || !value.isArray()) {
            return result;
        }
        result.addAll((ArrayNode) value);
        return result;
    }

    private Object firstNotBlank(Object... values) {
        for (Object value : values) {
            if (!text(value).isBlank()) {
                return value;
            }
        }
        return "";
    }

    private Long longValue(Object value) {
        try {
            String text = text(value);
            return text.isBlank() ? null : Long.parseLong(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String text(Object value) {
        return PublishPayloads.text(value);
    }

    private String text(JsonNode value) {
        if (value == null || value.isNull()) {
            return "";
        }
        return value.isValueNode() ? value.asText("").trim() : value.toString().trim();
    }

    /**
     * 公众号贴图草稿内部请求。
     */
    public record StickerDraftRequest(
            Long commandId,
            Long contentItemId,
            String title,
            String content,
            String caption,
            String sourceType,
            String hotspotId,
            String hotspotTitle,
            String hotspotSummary,
            String sourceUrl,
            Long sourceContentItemId,
            String linkTitle,
            String linkSummary,
            String imageTitle,
            String imagePoints,
            String uploadTitle,
            String uploadText,
            String keyPoints,
            List<StickerDraftImageRequest> images
    ) {
        public StickerDraftRequest {
            images = images == null ? List.of() : List.copyOf(images);
        }

        public static StickerDraftRequest empty() {
            return new StickerDraftRequest(
                    null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, List.of()
            );
        }

        public static StickerDraftRequest scheduled(
                Long commandId,
                Long contentItemId,
                String title,
                String content,
                List<StickerDraftImageRequest> images
        ) {
            return new StickerDraftRequest(
                    commandId,
                    contentItemId,
                    title,
                    content,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    images
            );
        }
    }

    /**
     * 公众号贴图草稿图片内部请求。
     */
    public record StickerDraftImageRequest(String url, String path, String name, String status, String error, String message) {
        public static StickerDraftImageRequest ready(String url, String name) {
            return new StickerDraftImageRequest(url, null, name, "ready", null, null);
        }
    }

    /**
     * 公众号贴图草稿发布执行结果。
     *
     * @param success 是否成功
     * @param message 结果消息
     * @param output  执行输出
     */
    public record StickerDraftPublishResult(boolean success, String message, StickerDraftPublishOutput output) {
        public StickerDraftPublishResult {
            message = PublishPayloads.valueOrEmpty(message);
            output = output == null ? StickerDraftPublishOutput.empty() : output;
        }
    }

    /**
     * 公众号贴图草稿发布 Job 输出。
     *
     * @param contentItemId     内容资产 ID
     * @param publishPackageId  发布包 ID
     * @param publishAttemptId  发布尝试 ID
     * @param mediaId           微信 media_id
     * @param imageCount        图片数量
     * @param error             错误消息
     * @param commandId         Command ID
     */
    public record StickerDraftPublishOutput(
            Long contentItemId,
            Long publishPackageId,
            Long publishAttemptId,
            String mediaId,
            Integer imageCount,
            String error,
            Long commandId
    ) {
        public StickerDraftPublishOutput {
            mediaId = PublishPayloads.valueOrEmpty(mediaId);
            error = PublishPayloads.valueOrEmpty(error);
        }

        public static StickerDraftPublishOutput empty() {
            return new StickerDraftPublishOutput(null, null, null, "", null, "", null);
        }
    }

    /**
     * 微信发布提交 typed 动作结果。
     *
     * @param payload    typed 响应数据
     * @param code       失败时使用的业务错误码
     * @param message    失败提示文案
     */
    public record WechatPublishResult(WechatPublishActionVO payload, Code code, String message) {
        public WechatPublishResult {
            code = code == null ? Code.SUCCESS : code;
            message = PublishPayloads.valueOrEmpty(message);
        }

        public boolean success() {
            return Code.SUCCESS.equals(code);
        }
    }

    private record PublishResult(Code code, JsonNode payload) {

        private PublishResult {
            code = code == null ? Code.SUCCESS : code;
            if (payload == null) {
                payload = OBJECT_MAPPER.createObjectNode();
            }
        }
    }

    private record WorkspaceArticleResult(ArticlePublishSnapshotDTO article, Code code) {
    }
}
