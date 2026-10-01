package com.pip.studio.module.content.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.content.model.vo.CreativeRecoveryVO;
import com.pip.studio.module.content.service.CreativeRecoveryService;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 原请求定位的只读 HTTP 适配，不接受业务载荷或创建人。 */
@RestController
@RequestMapping("/content")
@RequiredArgsConstructor
@Tag(name = "CreativeRecovery", description = "创作响应丢失恢复")
public class CreativeRecoveryController {
    private final CreativeRecoveryService recoveryService;
    private final WorkspaceContextService contextService;

    /** 按明确空间和原本人请求键找回已有记录，查询不重放写动作。 */
    @Operation(summary = "找回原创作请求定位")
    @GetMapping("/creation/recovery")
    public BaseResult<CreativeRecoveryVO> recover(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "原草稿创建键") @RequestParam(value = "briefRequestId", required = false) String briefRequestId,
            @Parameter(description = "原作品创建键") @RequestParam(value = "itemRequestId", required = false) String itemRequestId,
            @Parameter(description = "原输入冻结键") @RequestParam(value = "inputRequestId", required = false) String inputRequestId,
            @Parameter(description = "原来源读取键") @RequestParam(value = "sourceRequestId", required = false) String sourceRequestId,
            @Parameter(description = "原生成准备键") @RequestParam(value = "generationRequestId", required = false) String generationRequestId,
            @Parameter(description = "原复制键") @RequestParam(value = "copyRequestId", required = false) String copyRequestId,
            @Parameter(description = "原历史来源采用 UUID")
            @RequestParam(value = "legacySourceRequestId", required = false) String legacySourceRequestId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (workspaceId == null || workspaceId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return BaseResultFactory.creatSuccessResult(CreativeRecoveryVO.from(recoveryService.recover(
                contextService.resolveCurrent(workspaceId, "web"), briefRequestId, itemRequestId, inputRequestId,
                sourceRequestId, generationRequestId, copyRequestId, legacySourceRequestId)));
    }
}
