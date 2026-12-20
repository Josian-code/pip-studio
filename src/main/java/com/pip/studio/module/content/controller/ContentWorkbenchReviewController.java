package com.pip.studio.module.content.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.content.model.form.ContentWorkbenchReviewForm;
import com.pip.studio.module.content.model.vo.ContentWorkbenchReviewVO;
import com.pip.studio.module.content.service.ContentWorkbenchReviewService;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 原工作台控件的中立作品动作，始终绑定明确工作空间。 */
@RestController
@RequestMapping("/content/workbench/review")
@RequiredArgsConstructor
public class ContentWorkbenchReviewController {
    private final ContentWorkbenchReviewService reviews;
    private final WorkspaceContextService contexts;

    @PostMapping("/quote")
    public BaseResult<ContentWorkbenchReviewService.Quote> quote(@Valid @RequestBody ContentWorkbenchReviewForm form) {
        return BaseResultFactory.creatSuccessResult(reviews.quote(contexts.resolveCurrent(form.workspaceId(), "web"), form));
    }

    @PostMapping("/start")
    public BaseResult<ContentWorkbenchReviewVO> start(@Valid @RequestBody ContentWorkbenchReviewForm form,
            HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return BaseResultFactory.creatSuccessResult(reviews.start(contexts.resolveCurrent(form.workspaceId(), "web"), form));
    }

    @GetMapping("/detail")
    public BaseResult<ContentWorkbenchReviewVO> detail(@RequestParam Long workspaceId,
            @RequestParam(required = false) Long commandId, @RequestParam(required = false) String requestId,
            HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return BaseResultFactory.creatSuccessResult(reviews.detail(contexts.resolveCurrent(workspaceId, "web"), commandId, requestId));
    }
}
