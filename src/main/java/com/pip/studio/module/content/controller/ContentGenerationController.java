package com.pip.studio.module.content.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.content.model.form.ArticleGenerationForm;
import com.pip.studio.module.content.model.vo.ArticleGenerationTaskVO;
import com.pip.studio.module.content.service.ContentGenerationService;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * 内容生成流式接口，负责创作任务提交和 NDJSON 事件输出。
 */
@Tag(name = "内容生成", description = "内容创作流式接口")
@RestController
@RequestMapping("/content")
@RequiredArgsConstructor
public class ContentGenerationController {

    private final UserService userService;
    private final ContentGenerationService contentGenerationService;
    private final CreativeLegacyEntryGuard legacyEntryGuard;

    /**
     * 提交文章生成任务并输出任务事件流。
     *
     * @param form       文章生成表单
     * @param session    当前 HTTP 会话
     * @return NDJSON 事件流或提交错误响应
     */
    @Operation(summary = "提交文章生成任务并输出事件流")
    @PostMapping(value = "/item/generateStream", consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = "application/x-ndjson")
    public StreamingResponseBody streamContentGeneration(
            @ModelAttribute @Valid ArticleGenerationForm form,
            HttpSession session
    ) {
        legacyEntryGuard.rejectWrite();
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        ContentGenerationService.ArticleGenerationResult result = contentGenerationService.submitGenerationTask(user.userId(), form);
        assertSuccess(result);
        ArticleGenerationTaskVO task = result.payload();
        Long taskId = task.getTaskId();
        return outputStream -> contentGenerationService.writeGenerationEvents(taskId, outputStream);
    }

    /**
     * 提交文章生成任务并返回任务提交信息。
     *
     * @param form       文章生成表单
     * @param session    当前 HTTP 会话
     * @return 任务提交响应
     */
    @Operation(summary = "提交文章生成任务")
    @PostMapping(value = "/item/generationJob", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BaseResult<ArticleGenerationTaskVO> createContentGeneration(
            @ModelAttribute @Valid ArticleGenerationForm form,
            HttpSession session
    ) {
        legacyEntryGuard.rejectWrite();
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        ContentGenerationService.ArticleGenerationResult result = contentGenerationService.submitGenerationTask(user.userId(), form);
        assertSuccess(result);
        return BaseResultFactory.creatSuccessResult(result.payload());
    }

    /**
     * 校验任务提交结果。
     *
     * @param result 任务提交结果
     */
    private void assertSuccess(ContentGenerationService.ArticleGenerationResult result) {
        if (result.success()) {
            return;
        }
        throw new BusinessException(result.code() == null ? Code.PARAM_VERIFY_FAILED : result.code());
    }
}
