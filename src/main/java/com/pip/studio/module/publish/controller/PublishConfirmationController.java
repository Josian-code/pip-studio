package com.pip.studio.module.publish.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.content.model.form.ArticleCoverGenerateForm;
import com.pip.studio.module.publish.model.vo.PublishCoverClearVO;
import com.pip.studio.module.publish.model.vo.PublishConfirmationVO;
import com.pip.studio.module.publish.model.vo.PublishSuggestionVO;
import com.pip.studio.module.publish.model.vo.PublishJobSubmitVO;
import com.pip.studio.module.publish.service.PublishConfirmationService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;

/**
 * 发布确认接口。
 */
@Tag(name = "发布确认", description = "发布确认、标题建议和封面任务接口")
@RestController
@RequestMapping("/publish")
@RequiredArgsConstructor
public class PublishConfirmationController {

    private final UserService userService;
    private final PublishConfirmationService publishConfirmationService;
    private final ContentService contentService;

    /**
     * 查询发布确认页数据。
     *
     * @param contentItemId 内容资产 ID
     * @param session   当前 HTTP 会话
     * @return 发布确认页响应
     */
    @Operation(summary = "查询发布确认页数据")
    @GetMapping("/package/confirmation")
    public BaseResult<PublishConfirmationVO> publishPayload(@RequestParam("contentItemId") Long contentItemId, HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        Long articleId = requireArticleId(contentItemId, user);
        return publishActionResponse(publishConfirmationService.publishPage(user.userId(), articleId));
    }

    /**
     * 查询文章标题候选。
     *
     * @param contentItemId 内容资产 ID
     * @param force     是否强制重新生成
     * @param session   当前 HTTP 会话
     * @return 标题候选响应
     */
    @Operation(summary = "查询文章标题候选")
    @GetMapping("/package/titleCandidates")
    public BaseResult<PublishSuggestionVO> titleCandidates(
            @RequestParam("contentItemId") Long contentItemId,
            @RequestParam(name = "force", required = false, defaultValue = "false") String force,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        Long articleId = requireArticleId(contentItemId, user);
        return publishActionResponse(publishConfirmationService.articleTitleCandidates(user.userId(), articleId, truthy(force)));
    }

    /**
     * 查询文章发布建议。
     *
     * @param contentItemId 内容资产 ID
     * @param force     是否强制重新生成
     * @param session   当前 HTTP 会话
     * @return 发布建议响应
     */
    @Operation(summary = "查询文章发布建议")
    @GetMapping("/package/suggestions")
    public BaseResult<PublishSuggestionVO> publishSuggestions(
            @RequestParam("contentItemId") Long contentItemId,
            @RequestParam(name = "force", required = false, defaultValue = "false") String force,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        Long articleId = requireArticleId(contentItemId, user);
        return publishActionResponse(publishConfirmationService.articlePublishSuggestions(user.userId(), articleId, truthy(force)));
    }

    /**
     * 清空文章封面。
     *
     * @param contentItemId 内容资产 ID
     * @param session   当前 HTTP 会话
     * @return 清空封面响应
     */
    @Operation(summary = "清空文章封面")
    @PostMapping("/package/coverClear")
    public BaseResult<PublishCoverClearVO> clearArticleCover(@RequestParam("contentItemId") Long contentItemId, HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        Long articleId = requireArticleId(contentItemId, user);
        return publishActionResponse(publishConfirmationService.clearArticleCover(user.userId(), articleId));
    }

    /**
     * 提交封面生成任务。
     *
     * @param contentItemId 内容资产 ID
     * @param form      生成封面请求
     * @param session   当前 HTTP 会话
     * @return 任务提交响应
     */
    @Operation(summary = "提交封面生成任务")
    @PostMapping("/package/coverGenerate")
    public BaseResult<PublishJobSubmitVO> generateArticleCover(
            @RequestParam("contentItemId") Long contentItemId,
            @RequestBody(required = false) ArticleCoverGenerateForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        Long articleId = requireArticleId(contentItemId, user);
        return publishActionResponse(publishConfirmationService.submitCoverGenerateTask(user.userId(), articleId, form));
    }

    private Long requireArticleId(Long contentItemId, CurrentUserIdentity user) {
        return contentService.requireArticleIdForContentItem(contentItemId, user.userId());
    }

    private <T> BaseResult<T> publishActionResponse(PublishConfirmationService.PublishResult<T> result) {
        if (result.success()) {
            return BaseResultFactory.creatSuccessResult(result.payload());
        }
        Code code = result.code() == null ? Code.PARAM_VERIFY_FAILED : result.code();
        throw new BusinessException(code);
    }

    private boolean truthy(String value) {
        String text = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        return "1".equals(text) || "true".equals(text) || "yes".equals(text) || "on".equals(text);
    }
}
