package com.pip.studio.module.execution.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.execution.model.vo.LegacyCreationRecoveryVO;
import com.pip.studio.module.execution.service.LegacyCreationRecoveryService;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 旧创作 Command/Job 的最小只读恢复入口。 */
@RestController
@RequestMapping("/execution")
@RequiredArgsConstructor
public class LegacyCreationRecoveryController {

    private final LegacyCreationRecoveryService recoveryService;
    private final WorkspaceContextService contextService;

    /** 只读核对原任务，不触发继续生成或外部提交。 */
    @Operation(summary = "核对旧创作任务")
    @GetMapping("/legacy-creation/recovery")
    public BaseResult<LegacyCreationRecoveryVO> recover(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam(value = "commandId", required = false) Long commandId,
            @RequestParam(value = "jobId", required = false) Long jobId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (workspaceId == null || workspaceId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return BaseResultFactory.creatSuccessResult(recoveryService.recover(
                contextService.resolveCurrent(workspaceId, "web"), commandId, jobId));
    }
}
