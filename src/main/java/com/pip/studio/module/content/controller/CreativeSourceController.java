package com.pip.studio.module.content.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.content.model.form.CreativeSourceResolveForm;
import com.pip.studio.module.content.model.form.CreativeSourceAdoptForm;
import com.pip.studio.module.content.model.vo.CreativeBriefSnapshotVO;
import com.pip.studio.module.content.model.vo.CreativeSourceResolutionVO;
import com.pip.studio.module.content.model.vo.CreativeSourceSnapshotVO;
import com.pip.studio.module.content.service.CreativeSourceSnapshotService;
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

/** 来源读取 HTTP 适配；不在请求线程打开文件、抓取网页或生成内容。 */
@RestController
@RequestMapping("/content")
@RequiredArgsConstructor
@Tag(name = "CreativeSource", description = "创作来源读取与不可变证据")
public class CreativeSourceController {
    private final CreativeSourceSnapshotService sourceService;
    private final WorkspaceContextService contextService;

    /** 提交原草稿版本的读取任务，不从请求接收已经读完的证据。 */
    @PostMapping("/source/resolve")
    @Operation(summary = "提交创作来源读取")
    public BaseResult<CreativeSourceResolutionVO> resolve(@Valid @RequestBody CreativeSourceResolveForm form,
                                                         HttpServletResponse response) {
        noStore(response);
        return BaseResultFactory.creatSuccessResult(CreativeSourceResolutionVO.from(
                sourceService.resolve(contextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /** 普通草稿采用；只绑定用户明确选中的证据，不表示使用权、生成或发送确认。 */
    @PostMapping("/source/adopt")
    @Operation(summary = "采用来源读取结果到创作草稿")
    public BaseResult<CreativeBriefSnapshotVO> adopt(@Valid @RequestBody CreativeSourceAdoptForm form,
                                                    HttpServletResponse response) {
        noStore(response);
        return BaseResultFactory.creatSuccessResult(CreativeBriefSnapshotVO.from(
                sourceService.adopt(contextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /** 只查询已存在任务，不因刷新页面重新抓取。 */
    @GetMapping("/source/resolution")
    @Operation(summary = "读取资料解析任务状态")
    public BaseResult<CreativeSourceResolutionVO> resolution(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "来源任务 ID") @RequestParam("jobId") Long jobId,
            HttpServletResponse response) {
        noStore(response);
        requireIds(workspaceId, jobId);
        return BaseResultFactory.creatSuccessResult(CreativeSourceResolutionVO.from(
                sourceService.status(contextService.resolveCurrent(workspaceId, "web"), jobId)));
    }

    /** 只返回原证据，当前来源不可访问时拒绝，不重新抓取。 */
    @GetMapping("/source/snapshot")
    @Operation(summary = "读取已保存的来源证据")
    public BaseResult<CreativeSourceSnapshotVO> snapshot(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "来源快照 ID") @RequestParam("snapshotId") Long snapshotId,
            HttpServletResponse response) {
        noStore(response);
        requireIds(workspaceId, snapshotId);
        return BaseResultFactory.creatSuccessResult(CreativeSourceSnapshotVO.from(
                sourceService.detail(contextService.resolveCurrent(workspaceId, "web"), snapshotId)));
    }

    private void requireIds(Long workspaceId, Long id) {
        if (workspaceId == null || workspaceId <= 0 || id == null || id <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private void noStore(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
    }
}
