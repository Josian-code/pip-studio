package com.pip.studio.module.content.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.content.model.form.CreativeReplicaAnalysisAdoptForm;
import com.pip.studio.module.content.model.form.CreativeReplicaAnalysisPrepareForm;
import com.pip.studio.module.content.model.form.CreativeReplicaAnalysisStartForm;
import com.pip.studio.module.content.model.vo.CreativeBriefSnapshotVO;
import com.pip.studio.module.content.model.vo.CreativeReplicaAnalysisRecoveryVO;
import com.pip.studio.module.content.model.vo.CreativeReplicaAnalysisVO;
import com.pip.studio.module.content.service.CreativeReplicaAnalysisService;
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

/** 复刻分析独立于作品生成和平台发送；HTTP 仅做受限输入/输出适配。 */
@RestController
@RequestMapping("/content/replica-analysis")
@RequiredArgsConstructor
@Tag(name = "CreativeReplicaAnalysis", description = "复刻方法分析、审阅和采用")
public class CreativeReplicaAnalysisController {
    private final CreativeReplicaAnalysisService analyses;
    private final WorkspaceContextService contexts;

    @Operation(summary = "冻结可读链接并准备独立分析报价")
    @PostMapping("/prepare")
    public BaseResult<CreativeReplicaAnalysisVO> prepare(@Valid @RequestBody CreativeReplicaAnalysisPrepareForm form,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(CreativeReplicaAnalysisVO.from(
                analyses.prepare(context(form.workspaceId(), response), form.briefId(),
                        form.expectedVersion(), form.requestId())));
    }

    @Operation(summary = "确认原报价并启动唯一分析任务")
    @PostMapping("/start")
    public BaseResult<CreativeReplicaAnalysisVO> start(@Valid @RequestBody CreativeReplicaAnalysisStartForm form,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(CreativeReplicaAnalysisVO.from(
                analyses.start(context(form.workspaceId(), response), form.commandId(), form.expectedScopeHash())));
    }

    @Operation(summary = "读取原分析状态及已完成的审阅候选")
    @GetMapping("/detail")
    public BaseResult<CreativeReplicaAnalysisVO> detail(@RequestParam Long workspaceId, @RequestParam Long commandId,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(CreativeReplicaAnalysisVO.from(
                analyses.detail(context(workspaceId, response), commandId)));
    }

    @Operation(summary = "只读核对原分析准备键")
    @GetMapping("/recovery")
    public BaseResult<CreativeReplicaAnalysisRecoveryVO> recover(@RequestParam Long workspaceId,
            @RequestParam String requestId, HttpServletResponse response) {
        var value = analyses.recover(context(workspaceId, response), requestId);
        return BaseResultFactory.creatSuccessResult(new CreativeReplicaAnalysisRecoveryVO(
                value != null, value == null ? null : CreativeReplicaAnalysisVO.from(value)));
    }

    @Operation(summary = "审阅并采用已完成的 AI 方法候选")
    @PostMapping("/adopt")
    public BaseResult<CreativeBriefSnapshotVO> adopt(@Valid @RequestBody CreativeReplicaAnalysisAdoptForm form,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(CreativeBriefSnapshotVO.from(
                analyses.adopt(context(form.workspaceId(), response), form)));
    }

    private WorkspaceRequestContext context(Long workspaceId, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (workspaceId == null || workspaceId <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        return contexts.resolveCurrent(workspaceId, "web");
    }
}
