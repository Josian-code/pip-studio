package com.pip.studio.module.content.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.content.model.form.ContentEditAdoptForm;
import com.pip.studio.module.content.model.form.ContentEditPrepareForm;
import com.pip.studio.module.content.model.form.ContentEditStartForm;
import com.pip.studio.module.content.model.vo.ContentEditRecoveryVO;
import com.pip.studio.module.content.model.vo.ContentEditAvailabilityVO;
import com.pip.studio.module.content.model.vo.ContentEditVO;
import com.pip.studio.module.content.model.vo.ContentRevisionWorkspaceVO;
import com.pip.studio.module.content.service.ContentEditService;
import com.pip.studio.module.content.service.ContentRevisionService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 已保存中立图文的独立选区编辑；候选必须由用户审阅并显式采用。 */
@RestController
@RequestMapping("/content/edit")
@RequiredArgsConstructor
@Tag(name = "ContentEdit", description = "图文选区编辑、报价和候选审阅")
public class ContentEditController {
    private final ContentEditService edits;
    private final ContentRevisionService revisions;
    private final WorkspaceContextService contexts;

    @Operation(summary = "查询选区编辑部署可用性")
    @GetMapping("/availability")
    public BaseResult<ContentEditAvailabilityVO> availability(@RequestParam Long workspaceId,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(new ContentEditAvailabilityVO(
                edits.isEditAvailable(context(workspaceId, response))));
    }

    @Operation(summary = "冻结精确选区并准备独立报价")
    @PostMapping("/prepare")
    public BaseResult<ContentEditVO> prepare(@Valid @RequestBody ContentEditPrepareForm form,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentEditVO.from(edits.prepare(
                context(form.workspaceId(), response), form.selection(), form.instruction(), form.requestId(), form.operation(),
                form.previousCandidateId())));
    }

    @Operation(summary = "确认原报价并启动唯一编辑任务")
    @PostMapping("/start")
    public BaseResult<ContentEditVO> start(@Valid @RequestBody ContentEditStartForm form,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentEditVO.from(edits.start(
                context(form.workspaceId(), response), form.commandId(), form.expectedScopeHash())));
    }

    @Operation(summary = "只读查看原编辑任务及已完成候选")
    @GetMapping("/detail")
    public BaseResult<ContentEditVO> detail(@RequestParam Long workspaceId, @RequestParam Long commandId,
            HttpServletResponse response) {
        var context = context(workspaceId, response);
        edits.requireEditAvailable(context);
        return BaseResultFactory.creatSuccessResult(ContentEditVO.from(
                edits.detail(context, commandId)));
    }

    @Operation(summary = "只读核对原编辑请求键")
    @GetMapping("/recovery")
    public BaseResult<ContentEditRecoveryVO> recover(@RequestParam Long workspaceId, @RequestParam String requestId,
            HttpServletResponse response) {
        var context = context(workspaceId, response);
        edits.requireEditAvailable(context);
        var value = edits.recover(context, requestId);
        return BaseResultFactory.creatSuccessResult(new ContentEditRecoveryVO(
                value != null, value == null ? null : ContentEditVO.from(value)));
    }

    @Operation(summary = "审阅并采用成功的编辑候选")
    @PostMapping("/adopt")
    public BaseResult<ContentRevisionWorkspaceVO> adopt(@Valid @RequestBody ContentEditAdoptForm form,
            HttpServletResponse response) {
        var context = context(form.workspaceId(), response);
        edits.requireEditAvailable(context);
        return BaseResultFactory.creatSuccessResult(ContentRevisionWorkspaceVO.from(
                revisions.adoptEditCandidate(context, form.candidateId(),
                        form.expectedDocumentHash(), form.expectedItemVersion())));
    }

    private WorkspaceRequestContext context(Long workspaceId, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (workspaceId == null || workspaceId <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        return contexts.resolveCurrent(workspaceId, "web");
    }
}
