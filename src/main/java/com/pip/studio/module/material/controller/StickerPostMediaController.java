package com.pip.studio.module.material.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.content.model.form.StickerPostImageGenerateForm;
import com.pip.studio.module.content.model.form.StickerPostImageUploadForm;
import com.pip.studio.module.content.model.vo.StickerPostImageResultVO;
import com.pip.studio.module.content.service.ContentStickerService;
import com.pip.studio.module.content.service.CreativeLegacyEntryGuard;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公众号贴图媒体接口。
 */
@Tag(name = "公众号贴图媒体", description = "公众号贴图图片上传、生成和资源读取接口")
@RestController
@RequestMapping("/material")
@RequiredArgsConstructor
public class StickerPostMediaController {

    private final UserService userService;
    private final ContentStickerService stickerPostService;
    private final CreativeLegacyEntryGuard legacyEntryGuard;

    /**
     * 上传贴图图片。
     *
     * @param form    图片上传请求
     * @param session 当前 HTTP 会话
     * @return 图片上传响应
     */
    @Operation(summary = "上传贴图图片")
    @PostMapping(value = "/asset/stickerUpload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BaseResult<StickerPostImageResultVO> uploadStickerImage(
            @ModelAttribute @Valid StickerPostImageUploadForm form,
            HttpSession session
    ) {
        legacyEntryGuard.rejectWrite();
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        return actionResponse(stickerPostService.uploadStickerImage(user.userId(), form == null ? null : form.getImage()));
    }

    /**
     * 生成贴图图片。
     *
     * @param form    图片生成请求
     * @param session 当前 HTTP 会话
     * @return 图片生成响应
     */
    @Operation(summary = "生成贴图图片")
    @PostMapping("/asset/stickerGenerate")
    public BaseResult<StickerPostImageResultVO> generateStickerImage(
            @RequestBody(required = false) @Valid StickerPostImageGenerateForm form,
            HttpSession session
    ) {
        legacyEntryGuard.rejectWrite();
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        return actionResponse(stickerPostService.generateStickerImage(user.userId(), form));
    }

    /**
     * 构造动作接口响应。
     *
     * @param result 动作业务结果
     * @param mapper 响应映射器
     * @return 统一业务响应
     */
    private <T> BaseResult<T> actionResponse(ContentStickerService.StickerPostResult<T> result) {
        if (result.success()) {
            return BaseResultFactory.creatSuccessResult(result.payload());
        }
        Code code = result.code() == null ? Code.PARAM_VERIFY_FAILED : result.code();
        throw new BusinessException(code);
    }

}
