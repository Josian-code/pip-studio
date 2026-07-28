package com.pip.studio.module.material.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.content.model.form.ArticleInlineImageGenerateForm;
import com.pip.studio.module.content.model.vo.ArticleEditorPayloadVO;
import com.pip.studio.module.content.model.vo.ArticleImageVO;
import com.pip.studio.module.content.service.ArticleEditorService;
import com.pip.studio.module.content.service.ContentService;
import com.pip.studio.module.material.service.ArticleMediaService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文章媒体接口。
 */
@Tag(name = "文章媒体", description = "文章正文图片、封面和预览媒体资源接口")
@RestController
@RequestMapping("/material")
@RequiredArgsConstructor
public class ArticleMediaController {

    private final UserService userService;
    private final ArticleEditorService articleEditorService;
    private final ContentService contentService;
    private final ArticleMediaService articleMediaService;

    /**
     * 上传正文图片。
     *
     * @param contentItemId 内容资产 ID
     * @param image         图片文件
     * @param session       当前 HTTP 会话
     * @return 图片上传响应
     */
    @Operation(summary = "上传正文图片")
    @PostMapping("/articleImage/upload")
    public BaseResult<ArticleImageVO> uploadArticleImage(
            @RequestParam("contentItemId") Long contentItemId,
            @RequestParam("image") MultipartFile image,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        Long articleId = contentService.requireArticleIdForContentItem(contentItemId, user.userId());
        return articleMediaResponse(articleMediaService.uploadInlineImage(user.userId(), articleId, image));
    }

    /**
     * 上传正文图片并插入到文章正文。
     *
     * @param contentItemId 内容资产 ID
     * @param image         图片文件
     * @param session       当前 HTTP 会话
     * @return 编辑器响应
     */
    @Operation(summary = "上传正文图片并插入到文章正文")
    @PostMapping(value = "/articleImage/insert", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BaseResult<ArticleEditorPayloadVO> uploadAndInsertArticleImage(
            @RequestParam("contentItemId") Long contentItemId,
            @RequestParam("image") MultipartFile image,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        Long articleId = contentService.requireArticleIdForContentItem(contentItemId, user.userId());
        ArticleMediaService.ArticleMediaResult<ArticleImageVO> uploadResult = articleMediaService.uploadInlineImage(user.userId(), articleId, image);
        if (!uploadResult.success()) {
            return articleMediaActionError(uploadResult);
        }
        String imageUrl = uploadResult.payload() == null ? "" : uploadResult.payload().getUrl();
        return articleEditorResponse(articleEditorService.insertInlineImageResult(user.userId(), articleId, imageUrl));
    }

    /**
     * 生成正文 AI 配图。
     *
     * @param contentItemId 内容资产 ID
     * @param form          图片生成请求
     * @param session       当前 HTTP 会话
     * @return 图片生成响应
     */
    @Operation(summary = "生成正文 AI 配图")
    @PostMapping("/articleImage/generate")
    public BaseResult<ArticleImageVO> generateArticleImage(@RequestParam("contentItemId") Long contentItemId, @RequestBody(required = false) ArticleInlineImageGenerateForm form, HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        Long articleId = contentService.requireArticleIdForContentItem(contentItemId, user.userId());
        return articleMediaResponse(articleMediaService.generateInlineImage(user.userId(), articleId, form));
    }

    private BaseResult<ArticleImageVO> articleMediaResponse(ArticleMediaService.ArticleMediaResult<ArticleImageVO> result) {
        if (result.success()) {
            return BaseResultFactory.creatSuccessResult(result.payload());
        }
        return articleMediaActionError(result);
    }

    private BaseResult<ArticleEditorPayloadVO> articleEditorResponse(ArticleEditorService.ArticleEditorResult<ArticleEditorPayloadVO> result) {
        if (result.success()) {
            return BaseResultFactory.creatSuccessResult(result.payload());
        }
        return articleEditorActionError(result);
    }

    private <T> BaseResult<T> articleEditorActionError(ArticleEditorService.ArticleEditorResult<?> result) {
        throw new BusinessException(result.code() == null ? Code.PARAM_VERIFY_FAILED : result.code());
    }

    private <T> BaseResult<T> articleMediaActionError(ArticleMediaService.ArticleMediaResult<?> result) {
        throw new BusinessException(result.code() == null ? Code.PARAM_VERIFY_FAILED : result.code());
    }
}
