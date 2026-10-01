package com.pip.studio.module.content.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.content.model.dto.ContentImageEditIntentDTO;
import com.pip.studio.module.content.model.form.ContentImageEditPrepareForm;
import com.pip.studio.module.content.model.form.ContentImageEditStartForm;
import com.pip.studio.module.content.model.form.ContentImageEditAdoptForm;
import com.pip.studio.module.content.model.vo.ContentImageEditVO;
import com.pip.studio.module.content.model.vo.ContentImageEditRecoveryVO;
import com.pip.studio.module.content.model.vo.ContentRevisionWorkspaceVO;
import com.pip.studio.module.content.service.ContentImageEditService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.CacheControl;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 单图五目标共用原受控链，Controller不访问模型、素材或持久化。 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/content/image-edit")
@Tag(name = "ContentImageEdit", description = "独立单图编辑报价、候选及精确采用")
public class ContentImageEditController {
    private final ContentImageEditService edits;
    private final WorkspaceContextService contexts;

    /** 准备精确原稿的独立单图报价，不执行模型。 */
    @Operation(summary = "准备单图编辑报价")
    @PostMapping("/prepare")
    public BaseResult<ContentImageEditVO> prepare(@Valid @RequestBody ContentImageEditPrepareForm form,
            HttpServletResponse response) {
        var intent = new ContentImageEditIntentDTO(form.workspaceId(), form.selection(), form.prompt(),
                form.widthPx(), form.heightPx(), form.useSourceAsReference(), form.requestId());
        return BaseResultFactory.creatSuccessResult(ContentImageEditVO.from(edits.prepare(context(form.workspaceId(), response), intent)));
    }

    /** 用户确认原scope后启动唯一单图任务。 */
    @Operation(summary = "确认并启动单图编辑")
    @PostMapping("/start")
    public BaseResult<ContentImageEditVO> start(@Valid @RequestBody ContentImageEditStartForm form,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentImageEditVO.from(edits.start(
                context(form.workspaceId(), response), form.commandId(), form.expectedScopeHash())));
    }

    /** 原任务只读详情，不能按最新作品重新生成。 */
    @Operation(summary = "查看原单图编辑任务")
    @GetMapping("/detail")
    public BaseResult<ContentImageEditVO> detail(@RequestParam Long workspaceId, @RequestParam Long commandId,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentImageEditVO.from(edits.detail(context(workspaceId, response), commandId)));
    }

    /** 原准备键只读核对，未观察到不自动创建。 */
    @Operation(summary = "核对原单图编辑请求")
    @GetMapping("/recovery")
    public BaseResult<ContentImageEditRecoveryVO> recover(@RequestParam Long workspaceId, @RequestParam String requestId,
            HttpServletResponse response) {
        var value = edits.recover(context(workspaceId, response), requestId);
        return BaseResultFactory.creatSuccessResult(new ContentImageEditRecoveryVO(value != null,
                value == null ? null : ContentImageEditVO.from(value)));
    }

    /** 采用精确审阅候选；不修改目标位置或重新收费。 */
    @Operation(summary = "采用单图编辑候选")
    @PostMapping("/adopt")
    public BaseResult<ContentRevisionWorkspaceVO> adopt(@Valid @RequestBody ContentImageEditAdoptForm form,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentRevisionWorkspaceVO.from(edits.adopt(
                context(form.workspaceId(), response), form.candidateId(), form.expectedDocumentHash(), form.expectedItemVersion())));
    }

    private WorkspaceRequestContext context(Long workspaceId, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (workspaceId == null || workspaceId <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        return contexts.resolveCurrent(workspaceId, "web");
    }
}
