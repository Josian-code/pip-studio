package com.pip.studio.module.content.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.content.model.form.StickerPostContextQueryForm;
import com.pip.studio.module.content.model.form.StickerPostCopyRegenerateForm;
import com.pip.studio.module.content.model.form.StickerPostPlanForm;
import com.pip.studio.module.content.model.vo.StickerPostContextVO;
import com.pip.studio.module.content.model.vo.StickerPostCopyResultVO;
import com.pip.studio.module.content.model.vo.StickerPostPlanResultVO;
import com.pip.studio.module.content.service.ContentStickerService;
import com.pip.studio.module.content.service.CreativeLegacyEntryGuard;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公众号贴图接口，负责贴图创建和编辑能力。
 */
@Tag(name = "公众号贴图", description = "公众号贴图创建和编辑接口")
@RestController
@RequestMapping("/content")
@RequiredArgsConstructor
public class StickerPostController {

    private final UserService userService;
    private final ContentStickerService stickerPostService;
    private final CreativeLegacyEntryGuard legacyEntryGuard;

    /**
     * 查询贴图创建页上下文。
     *
     * @param form      查询参数
     * @param session   当前 HTTP 会话
     * @return 贴图创建页上下文响应
     */
    @Operation(summary = "查询贴图创建页上下文")
    @GetMapping("/sticker/context")
    public BaseResult<StickerPostContextVO> stickerPostContext(
            @ModelAttribute StickerPostContextQueryForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        String hotspotId = form == null ? "" : form.getHotspotId();
        return BaseResultFactory.creatSuccessResult(stickerPostService.context(user.userId(), hotspotId));
    }

    /**
     * 生成贴图内容规划。
     *
     * @param form    规划请求
     * @param session 当前 HTTP 会话
     * @return 贴图规划响应
     */
    @Operation(summary = "生成贴图内容规划")
    @PostMapping("/sticker/plan")
    public BaseResult<StickerPostPlanResultVO> planStickerPost(@RequestBody(required = false) @Valid StickerPostPlanForm form, HttpSession session) {
        legacyEntryGuard.rejectWrite();
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        return actionResponse(stickerPostService.planStickerPost(user.userId(), form));
    }

    /**
     * 重新生成贴图标题候选或正文配文。
     *
     * @param form    文案生成请求
     * @param session 当前 HTTP 会话
     * @return 文案生成响应
     */
    @Operation(summary = "重新生成贴图文案")
    @PostMapping("/sticker/regenerateCopy")
    public BaseResult<StickerPostCopyResultVO> regenerateStickerCopy(@RequestBody(required = false) @Valid StickerPostCopyRegenerateForm form, HttpSession session) {
        legacyEntryGuard.rejectWrite();
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        return actionResponse(stickerPostService.regenerateStickerCopy(user.userId(), form));
    }

    /**
     * 构造动作接口响应。
     *
     * @param result 动作业务结果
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
