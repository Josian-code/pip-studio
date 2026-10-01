package com.pip.studio.module.content.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.module.user.service.CurrentUserContext;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.content.model.form.AigcQualityCheckForm;
import com.pip.studio.module.content.model.form.AigcRewriteForm;
import com.pip.studio.module.content.model.form.ArticleAssistForm;
import com.pip.studio.module.content.model.form.ArticleEditorSaveForm;
import com.pip.studio.module.content.model.form.ArticleSectionRegenerateForm;
import com.pip.studio.module.content.model.form.ArticleWorkspaceDeleteForm;
import com.pip.studio.module.content.model.form.ContentItemDetailForm;
import com.pip.studio.module.content.model.form.ContentItemListForm;
import com.pip.studio.module.content.model.form.ContentItemSaveDraftForm;
import com.pip.studio.module.content.model.form.WorkLibrarySaveForm;
import com.pip.studio.module.content.model.vo.AigcQualityCheckVO;
import com.pip.studio.module.content.model.vo.AigcRewriteVO;
import com.pip.studio.module.content.model.vo.ArticleAssistVO;
import com.pip.studio.module.content.model.vo.ArticleDraftsVO;
import com.pip.studio.module.content.model.vo.ArticleEditorPayloadVO;
import com.pip.studio.module.content.model.vo.ArticlePreviewVO;
import com.pip.studio.module.content.model.vo.ContentItemDetailVO;
import com.pip.studio.module.content.model.vo.ContentItemListVO;
import com.pip.studio.module.content.model.vo.WorkLibraryWorkspaceVO;
import com.pip.studio.module.operation.service.ArticleWorkspaceService;
import com.pip.studio.module.content.service.ContentQualityService;
import com.pip.studio.module.content.service.ArticleEditorService;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.content.service.CreativeLegacyEntryGuard;
import com.pip.studio.module.content.service.WorkLibraryService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 内容资产接口。
 */
@Tag(name = "Content", description = "内容资产和文章编辑接口")
@RestController
@RequestMapping("/content")
@RequiredArgsConstructor
public class ContentController {

    private final CurrentUserContext currentUserContext;
    private final UserService userService;
    private final ContentService contentApplicationService;
    private final ArticleEditorService articleEditorService;
    private final ArticleWorkspaceService articleWorkspaceService;
    private final ContentQualityService contentQualityService;
    private final WorkLibraryService workLibraryService;
    private final CreativeLegacyEntryGuard legacyEntryGuard;

    /**
     * 查询内容资产列表。
     *
     * @param query 查询条件
     * @return 内容资产列表
     */
    @Operation(summary = "查询内容资产列表")
    @GetMapping("/item/list")
    public BaseResult<ContentItemListVO> listContentItems(@Valid ContentItemListForm query) {
        return BaseResultFactory.creatSuccessResult(contentApplicationService.listContentItemsResponse(query, requireCurrentUserId()));
    }

    /**
     * 查询内容资产详情。
     *
     * @param query 查询条件
     * @return 内容资产详情
     */
    @Operation(summary = "查询内容资产详情")
    @GetMapping("/item/detail")
    public BaseResult<ContentItemDetailVO> getContentItemDetail(@Valid ContentItemDetailForm query) {
        return BaseResultFactory.creatSuccessResult(contentApplicationService.getContentItemDetailResponse(query.getContentItemId(), requireCurrentUserId()));
    }

    /**
     * 查询内容草稿列表。
     *
     * @param session 当前 HTTP 会话
     * @return 草稿箱响应
     */
    @Operation(summary = "查询内容草稿列表")
    @GetMapping("/item/drafts")
    public BaseResult<ArticleDraftsVO> drafts(HttpSession session) {
        CurrentUserIdentity user = requireSessionUser(session);
        return BaseResultFactory.creatSuccessResult(articleWorkspaceService.drafts(user.userId()));
    }

    /**
     * 查询作品库工作区视图状态。
     *
     * @param session 当前 HTTP 会话
     * @return 作品库工作区视图状态
     */
    @Operation(summary = "查询作品库工作区视图状态")
    @GetMapping("/library/workspace")
    public BaseResult<WorkLibraryWorkspaceVO> workLibraryWorkspace(HttpSession session) {
        CurrentUserIdentity user = requireSessionUser(session);
        return BaseResultFactory.creatSuccessResult(workLibraryService.workspaceSnapshot(user.userId(), user.name()));
    }

    /**
     * 保存作品库工作区视图状态。
     *
     * @param request 作品库工作区视图状态保存请求
     * @param session 当前 HTTP 会话
     * @return 保存后的作品库工作区视图状态
     */
    @Operation(summary = "保存作品库工作区视图状态")
    @PostMapping("/library/workspace/save")
    public BaseResult<WorkLibraryWorkspaceVO> saveWorkLibraryWorkspace(
            @RequestBody(required = false) WorkLibrarySaveForm request,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireSessionUser(session);
        return BaseResultFactory.creatSuccessResult(workLibraryService.saveWorkspaceSnapshot(user.userId(), user.name(), request));
    }

    /**
     * 删除单篇内容草稿。
     *
     * @param articleId 文章 ID
     * @param request   删除请求
     * @param session   当前 HTTP 会话
     * @return 删除后的草稿箱响应
     */
    @Operation(summary = "删除单篇内容草稿")
    @PostMapping("/item/drafts/delete")
    public BaseResult<ArticleDraftsVO> deleteDraft(
            @RequestParam Long articleId,
            @RequestBody(required = false) ArticleWorkspaceDeleteForm request,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireSessionUser(session);
        return draftActionResponse(articleWorkspaceService.deleteDraft(user.userId(), user.name(), articleId, commandId(request)));
    }

    /**
     * 删除全部内容草稿。
     *
     * @param request 删除请求
     * @param session 当前 HTTP 会话
     * @return 删除后的草稿箱响应
     */
    @Operation(summary = "删除全部内容草稿")
    @PostMapping("/item/drafts/deleteAll")
    public BaseResult<ArticleDraftsVO> deleteAllDrafts(
            @RequestBody(required = false) ArticleWorkspaceDeleteForm request,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireSessionUser(session);
        return draftActionResponse(articleWorkspaceService.deleteAllDrafts(user.userId(), user.name(), commandId(request)));
    }

    /**
     * 查询新建文章页上下文。
     *
     * @param sourceType 预填来源类型
     * @param hotspot    预填热点标题
     * @param hotspotId  预填热点 ID
     * @param session    当前 HTTP 会话
     * @return 新建文章页上下文
     */
    @Operation(summary = "查询新建文章页上下文")
    @GetMapping("/item/newContext")
    public BaseResult<ArticleEditorPayloadVO> newArticleContext(
            @RequestParam(name = "sourceType", required = false, defaultValue = "hotspot") String sourceType,
            @RequestParam(name = "hotspot", required = false, defaultValue = "") String hotspot,
            @RequestParam(name = "hotspotId", required = false, defaultValue = "") String hotspotId,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireSessionUser(session);
        return editorResponse(articleEditorService.newArticleContextResult(user.userId(), sourceType, hotspot, hotspotId));
    }

    /**
     * 创建空白内容资产草稿。
     *
     * @param form    创建请求
     * @param session 当前 HTTP 会话
     * @return 编辑器响应
     */
    @Operation(summary = "创建内容资产草稿")
    @PostMapping("/item/create")
    public BaseResult<ArticleEditorPayloadVO> createContentItem(@RequestBody(required = false) ArticleEditorSaveForm form, HttpSession session) {
        legacyEntryGuard.rejectWrite();
        CurrentUserIdentity user = requireSessionUser(session);
        return editorResponse(articleEditorService.createBlankDraft(user.userId(), form));
    }

    /**
     * 保存内容资产草稿。
     *
     * @param form    保存请求
     * @param session 当前 HTTP 会话
     * @return 编辑器响应
     */
    @Operation(summary = "保存内容资产草稿")
    @PostMapping("/item/saveDraft")
    public BaseResult<ArticleEditorPayloadVO> saveContentItemDraft(@RequestBody(required = false) ContentItemSaveDraftForm form, HttpSession session) {
        legacyEntryGuard.rejectWrite();
        CurrentUserIdentity user = requireSessionUser(session);
        ContentItemSaveDraftForm payload = form == null ? new ContentItemSaveDraftForm() : form;
        if (payload.getContentItemId() == null || payload.getContentItemId() <= 0) {
            return editorResponse(articleEditorService.saveDraft(user.userId(), payload));
        }
        return editorResponse(articleEditorService.saveArticleEdit(user.userId(), resolveRequiredArticleId(payload.getContentItemId(), user.userId()), payload));
    }

    /**
     * 生成内容预览。
     *
     * @param form    预览请求
     * @param session 当前 HTTP 会话
     * @return 预览响应
     */
    @Operation(summary = "生成内容预览")
    @PostMapping("/item/preview")
    public BaseResult<ArticlePreviewVO> previewContentItem(@RequestBody(required = false) ArticleEditorSaveForm form, HttpSession session) {
        CurrentUserIdentity user = requireSessionUser(session);
        return editorResponse(articleEditorService.previewArticle(user.userId(), form));
    }

    /**
     * 查询文章编辑器数据。
     *
     * @param contentItemId 内容资产 ID
     * @param session       当前 HTTP 会话
     * @return 编辑器响应
     */
    @Operation(summary = "查询内容编辑器数据")
    @GetMapping("/item/editor")
    public BaseResult<ArticleEditorPayloadVO> articleEditor(
            @RequestParam(name = "contentItemId") Long contentItemId,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireSessionUser(session);
        return editorResponse(articleEditorService.articleEditorResult(user.userId(), resolveRequiredArticleId(contentItemId, user.userId())));
    }

    /**
     * 生成编辑器局部辅助文本。
     *
     * @param contentItemId 内容资产 ID
     * @param form          辅助编辑请求
     * @param session       当前 HTTP 会话
     * @return 辅助文本响应
     */
    @Operation(summary = "生成内容局部辅助文本")
    @PostMapping("/item/assist")
    public BaseResult<ArticleAssistVO> assistArticleContent(
            @RequestParam(name = "contentItemId") Long contentItemId,
            @RequestBody(required = false) ArticleAssistForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireSessionUser(session);
        return editorResponse(articleEditorService.assistArticleContent(user.userId(), resolveRequiredArticleId(contentItemId, user.userId()), form));
    }

    /**
     * 重写文章中的指定段落。
     *
     * @param contentItemId 内容资产 ID
     * @param form          重写请求
     * @param session       当前 HTTP 会话
     * @return 编辑器响应
     */
    @Operation(summary = "重写内容段落")
    @PostMapping("/item/regenerate")
    public BaseResult<ArticleEditorPayloadVO> regenerateArticleSection(
            @RequestParam(name = "contentItemId") Long contentItemId,
            @RequestBody(required = false) ArticleSectionRegenerateForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireSessionUser(session);
        String sectionHeading = form == null ? "" : form.getSectionHeading();
        String instruction = form == null ? "" : form.getInstruction();
        return editorResponse(articleEditorService.regenerateSectionResult(user.userId(), resolveRequiredArticleId(contentItemId, user.userId()), sectionHeading, instruction));
    }

    /**
     * 刷新内容 AI 味检测结果。
     *
     * @param contentItemId 内容资产 ID
     * @param form          请求参数
     * @param session       当前 HTTP 会话
     * @return 检测响应
     */
    @Operation(summary = "刷新内容 AI 味检测结果")
    @PostMapping("/item/qualityCheck")
    public BaseResult<AigcQualityCheckVO> qualityCheck(
            @RequestParam(name = "contentItemId") Long contentItemId,
            @RequestBody(required = false) AigcQualityCheckForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireSessionUser(session);
        return contentQualityResponse(contentQualityService.refreshArticleQuality(user.userId(), resolveRequiredArticleId(contentItemId, user.userId()), form));
    }

    /**
     * 降低内容 AI 味。
     *
     * @param contentItemId 内容资产 ID
     * @param form          请求参数
     * @param session       当前 HTTP 会话
     * @return 修订响应
     */
    @Operation(summary = "降低内容 AI 味")
    @PostMapping("/item/reduceAi")
    public BaseResult<AigcRewriteVO> reduceAi(
            @RequestParam(name = "contentItemId") Long contentItemId,
            @RequestBody(required = false) AigcRewriteForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireSessionUser(session);
        return contentQualityResponse(contentQualityService.reduceArticleAi(user.userId(), resolveRequiredArticleId(contentItemId, user.userId()), form));
    }

    /**
     * 执行内容人味修订。
     *
     * @param contentItemId 内容资产 ID
     * @param form          请求参数
     * @param session       当前 HTTP 会话
     * @return 修订响应
     */
    @Operation(summary = "执行内容人味修订")
    @PostMapping("/item/humanize")
    public BaseResult<AigcRewriteVO> humanize(
            @RequestParam(name = "contentItemId") Long contentItemId,
            @RequestBody(required = false) AigcRewriteForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireSessionUser(session);
        return contentQualityResponse(contentQualityService.humanizeArticle(user.userId(), resolveRequiredArticleId(contentItemId, user.userId()), form));
    }

    private Long resolveRequiredArticleId(Long contentItemId, Long operatorUserId) {
        return contentApplicationService.requireArticleIdForContentItem(contentItemId, operatorUserId);
    }

    private Long commandId(ArticleWorkspaceDeleteForm request) {
        return request == null ? null : request.getCommandId();
    }

    private CurrentUserIdentity requireSessionUser(HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        return user;
    }

    private Long requireCurrentUserId() {
        Long userId = currentUserContext.currentUserId();
        return userId;
    }

    private <T> BaseResult<T> editorResponse(ArticleEditorService.ArticleEditorResult<T> result) {
        if (result.success()) {
            return BaseResultFactory.creatSuccessResult(result.payload());
        }
        throw new BusinessException(result.code() == null ? Code.PARAM_VERIFY_FAILED : result.code());
    }

    private <T> BaseResult<T> contentQualityResponse(ContentQualityService.AigcResult<T> result) {
        if (result.success()) {
            return BaseResultFactory.creatSuccessResult(result.payload());
        }
        Code code = result.code() == null ? Code.PARAM_VERIFY_FAILED : result.code();
        throw new BusinessException(code);
    }

    private BaseResult<ArticleDraftsVO> draftActionResponse(ArticleWorkspaceService.WorkspaceResult<ArticleDraftsVO> result) {
        if (result.success()) {
            return BaseResultFactory.creatSuccessResult(result.data());
        }
        return workspaceActionError(result);
    }

    private <T> BaseResult<T> workspaceActionError(ArticleWorkspaceService.WorkspaceResult<?> result) {
        throw new BusinessException(result.code() == null ? Code.PARAM_VERIFY_FAILED : result.code());
    }
}
