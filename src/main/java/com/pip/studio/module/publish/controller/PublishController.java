package com.pip.studio.module.publish.controller;

import com.pip.studio.module.publish.model.vo.PublishPackageVO;
import com.pip.studio.module.publish.model.vo.PublishPackageDetailVO;
import com.pip.studio.module.content.model.form.ArticleWorkspaceDeleteForm;
import com.pip.studio.module.content.model.vo.ArticleRecordsVO;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.operation.service.ArticleWorkspaceService;
import com.pip.studio.module.publish.model.form.PublishPackageCreateForm;
import com.pip.studio.module.publish.model.form.WechatArticleDraftForm;
import com.pip.studio.module.publish.model.form.WechatStickerPostDraftForm;
import com.pip.studio.module.publish.model.vo.WechatPublishActionVO;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.user.service.CurrentUserContext;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.publish.service.PublishService;
import com.pip.studio.module.publish.service.WechatPublishSubmissionService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.UUID;

/**
 * 发布包接口。
 */
@Tag(name = "Publish", description = "发布包、发布尝试和回执接口")
@RestController
@RequestMapping("/publish")
@RequiredArgsConstructor
public class PublishController {

    private final CurrentUserContext currentUserContext;
    private final UserService userService;
    private final WorkspaceContextService workspaceContextResolver;
    private final ContentService contentService;
    private final ArticleWorkspaceService articleWorkspaceService;
    private final PublishService publishApplicationService;
    private final WechatPublishSubmissionService wechatPublishSubmissionService;

    /**
     * 创建发布包。
     *
     * @param request 创建请求
     * @return 发布包响应
     */
    @Operation(summary = "创建发布包")
    @PostMapping("/package/prepare")
    public BaseResult<PublishPackageVO> preparePublishPackage(@RequestBody @Valid PublishPackageCreateForm request) {
        return BaseResultFactory.creatSuccessResult(publishApplicationService.createPublishPackageResponse(context(request.getWorkspaceId()), request));
    }

    /**
     * 查询发布包详情。
     *
     * @param publishPackageId 发布包 ID
     * @param workspaceId      工作空间 ID
     * @return 发布包详情
     */
    @Operation(summary = "查询发布包详情")
    @GetMapping("/package/detail")
    public BaseResult<PublishPackageDetailVO> getPublishPackageDetail(
            @RequestParam(name = "publishPackageId") Long publishPackageId,
            @RequestParam(name = "workspaceId", required = false) Long workspaceId
    ) {
        return BaseResultFactory.creatSuccessResult(publishApplicationService.getPublishPackageDetailResponse(resolveWorkspaceId(workspaceId), publishPackageId, requireCurrentUserId()));
    }

    /**
     * 查询发布记录列表。
     *
     * @param session 当前 HTTP 会话
     * @return 发布记录响应
     */
    @Operation(summary = "查询发布记录列表")
    @GetMapping("/records/list")
    public BaseResult<ArticleRecordsVO> records(HttpSession session) {
        CurrentUserIdentity user = requireCurrentUser(session);
        return BaseResultFactory.creatSuccessResult(articleWorkspaceService.records(user.userId()));
    }

    /**
     * 按类型删除发布记录。
     *
     * @param request 删除请求
     * @param session 当前 HTTP 会话
     * @return 删除后的发布记录响应
     */
    @Operation(summary = "按类型删除发布记录")
    @PostMapping("/records/deleteByKind")
    public BaseResult<ArticleRecordsVO> deleteRecordsByKind(
            @RequestBody(required = false) ArticleWorkspaceDeleteForm request,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireCurrentUser(session);
        String kind = request == null ? "" : request.getKind();
        return recordsActionResponse(articleWorkspaceService.deleteRecordsByKind(user.userId(), user.name(), kind, commandId(request)));
    }

    /**
     * 删除单条发布记录。
     *
     * @param articleId 文章 ID
     * @param request   删除请求
     * @param session   当前 HTTP 会话
     * @return 删除后的发布记录响应
     */
    @Operation(summary = "删除单条发布记录")
    @PostMapping("/records/delete")
    public BaseResult<ArticleRecordsVO> deleteRecord(
            @RequestParam Long articleId,
            @RequestBody(required = false) ArticleWorkspaceDeleteForm request,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireCurrentUser(session);
        return recordsActionResponse(articleWorkspaceService.deleteRecord(user.userId(), user.name(), articleId, commandId(request)));
    }

    /**
     * 提交公众号文章草稿创建任务。
     *
     * @param contentItemId 内容资产 ID
     * @param request 发布请求
     * @param session 当前 HTTP 会话
     * @return 任务提交响应
     */
    @Operation(summary = "提交公众号文章草稿创建任务")
    @PostMapping(value = "/package/submitDraft", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BaseResult<WechatPublishActionVO> submitWechatArticleDraft(
            @RequestParam("contentItemId") Long contentItemId,
            @ModelAttribute @Valid WechatArticleDraftForm request,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireCurrentUser(session);
        Long articleId = contentService.requireArticleIdForContentItem(contentItemId, user.userId());
        return publishActionResponse(wechatPublishSubmissionService.submitArticleDraftAction(
                user.userId(),
                articleId,
                request.getTitle(),
                request.getSummary() == null ? "" : request.getSummary(),
                request.getCoverFile(),
                request.getCommandId()
        ));
    }

    /**
     * 提交公众号贴图草稿创建任务。
     *
     * @param request 草稿创建请求
     * @param session 当前 HTTP 会话
     * @return 草稿创建响应
     */
    @Operation(summary = "提交公众号贴图草稿创建任务")
    @PostMapping(value = "/package/submitDraft", consumes = MediaType.APPLICATION_JSON_VALUE)
    public BaseResult<WechatPublishActionVO> submitWechatStickerPostDraft(
            @RequestBody(required = false) @Valid WechatStickerPostDraftForm request,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireCurrentUser(session);
        return publishActionResponse(wechatPublishSubmissionService.submitStickerPostDraftAction(user.userId(), request));
    }

    private WorkspaceRequestContext context(Long workspaceId) {
        WorkspaceRequestContext resolved = workspaceContextResolver.resolveCurrent("web");
        Long operatorUserId = requireCurrentUserId();
        return WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(operatorUserId)
                .memberRole(resolved == null ? null : resolved.getMemberRole())
                .activePlatformAccountId(activePlatformAccountId(workspaceId, resolved))
                .requestSource("web")
                .traceId(UUID.randomUUID().toString())
                .build();
    }

    private Long resolveWorkspaceId(Long workspaceId) {
        if (workspaceId != null) {
            return workspaceId;
        }
        WorkspaceRequestContext resolved = workspaceContextResolver.resolveCurrent("web");
        if (resolved != null && resolved.getWorkspaceId() != null) {
            return resolved.getWorkspaceId();
        }
        throw new BusinessException(Code.PARAM_VERIFY_FAILED);
    }

    private Long activePlatformAccountId(Long workspaceId, WorkspaceRequestContext resolved) {
        if (resolved == null || resolved.getWorkspaceId() == null || !resolved.getWorkspaceId().equals(workspaceId)) {
            return null;
        }
        return resolved.getActivePlatformAccountId();
    }

    private Long requireCurrentUserId() {
        Long userId = currentUserContext.currentUserId();
        return userId;
    }

    private CurrentUserIdentity requireCurrentUser(HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        return user;
    }

    private Long commandId(ArticleWorkspaceDeleteForm request) {
        return request == null ? null : request.getCommandId();
    }

    private BaseResult<WechatPublishActionVO> publishActionResponse(WechatPublishSubmissionService.WechatPublishResult result) {
        WechatPublishActionVO payload = result.payload();
        if (result.success()) {
            return BaseResultFactory.creatSuccessResult(payload);
        }
        Code code = result.code() == null ? Code.PARAM_VERIFY_FAILED : result.code();
        throw new BusinessException(code);
    }

    private BaseResult<ArticleRecordsVO> recordsActionResponse(ArticleWorkspaceService.WorkspaceResult<ArticleRecordsVO> result) {
        if (result.success()) {
            return BaseResultFactory.creatSuccessResult(result.data());
        }
        return workspaceActionError(result);
    }

    private <T> BaseResult<T> workspaceActionError(ArticleWorkspaceService.WorkspaceResult<?> result) {
        throw new BusinessException(result.code() == null ? Code.PARAM_VERIFY_FAILED : result.code());
    }
}
