package com.pip.studio.module.content.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.content.model.form.CreativeGenerationPrepareForm;
import com.pip.studio.module.content.model.form.CreativeGenerationStartForm;
import com.pip.studio.module.content.model.form.CreativeImageRetryPrepareForm;
import com.pip.studio.module.content.model.vo.CreativeGenerationVO;
import com.pip.studio.module.content.service.CreativeGenerationService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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

/** 中立生成 HTTP 适配；请求线程只准备或排队，不调用模型，不授权平台发送。 */
@RestController
@RequestMapping("/content")
@RequiredArgsConstructor
@Tag(name = "CreativeGeneration", description = "中立图文生成条件与任务")
public class CreativeGenerationController {
    /** 普通 Web 请求来源，操作者由登录上下文取得。 */
    private static final String REQUEST_SOURCE = "web";

    private final CreativeGenerationService generationService;
    private final WorkspaceContextService contextService;

    /** 保存待确认意图和原报价，不预占额度或创建 Job。 */
    @Operation(summary = "准备图文生成确认")
    @PostMapping("/generation/prepare")
    public BaseResult<CreativeGenerationVO> prepare(@Valid @RequestBody CreativeGenerationPrepareForm form,
                                                    HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(CreativeGenerationVO.from(
                generationService.prepare(context(form.workspaceId(), response), form)));
    }

    /** 仅为终态图片任务中明确未发送的下一张创建独立收费确认。 */
    @Operation(summary = "准备失败单图新意图")
    @PostMapping("/generation/image/retry/prepare")
    public BaseResult<CreativeGenerationVO> prepareImageRetry(@Valid @RequestBody CreativeImageRetryPrepareForm form,
                                                               HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(CreativeGenerationVO.from(
                generationService.prepareImageRetry(context(form.workspaceId(), response), form)));
    }

    /** 用户接受原条件后原子确认、预占和排队，重复请求返回原任务。 */
    @Operation(summary = "确认并启动图文生成")
    @PostMapping("/generation/start")
    public BaseResult<CreativeGenerationVO> start(@Valid @RequestBody CreativeGenerationStartForm form,
                                                  HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(CreativeGenerationVO.from(
                generationService.start(context(form.workspaceId(), response), form)));
    }

    /** 读取原条件与当前任务、预算，不重新选择画像、来源或模型。 */
    @Operation(summary = "读取图文生成状态")
    @GetMapping("/generation/detail")
    public BaseResult<CreativeGenerationVO> detail(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "原生成 Command ID") @RequestParam("commandId") Long commandId,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(CreativeGenerationVO.from(
                generationService.detail(context(workspaceId, response), commandId)));
    }

    private WorkspaceRequestContext context(Long workspaceId, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (workspaceId == null || workspaceId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return contextService.resolveCurrent(workspaceId, REQUEST_SOURCE);
    }
}
