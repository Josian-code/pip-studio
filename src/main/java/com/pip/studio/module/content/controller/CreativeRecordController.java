package com.pip.studio.module.content.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreativeRecordKindEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.content.model.vo.CreativeRecordPageVO;
import com.pip.studio.module.content.model.form.CreativeRecordDeleteForm;
import com.pip.studio.module.content.service.CreativeRecordDeleteService;
import com.pip.studio.module.content.service.CreativeRecordQueryService;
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

/** 保存目录及最近生成目录的 HTTP 入口；查询不重放或执行命令。 */
@RestController
@RequestMapping("/content")
@RequiredArgsConstructor
@Tag(name = "CreativeRecord", description = "最近保存的作品与创作条件")
public class CreativeRecordController {
    /** 页面请求来源，不接受请求自报执行身份。 */
    private static final String REQUEST_SOURCE = "web";

    private final CreativeRecordQueryService queryService;
    private final CreativeRecordDeleteService deleteService;
    private final WorkspaceContextService contextService;

    /** 删除明确确认的作品或草稿；历史版本、素材和发布事实不物理清理。 */
    @Operation(summary = "删除最近创作对应的作品或草稿")
    @PostMapping("/creation/records/delete")
    public BaseResult<?> delete(@Valid @RequestBody CreativeRecordDeleteForm form,
                                HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        deleteService.delete(contextService.resolveCurrent(form.workspaceId(), REQUEST_SOURCE), form);
        return BaseResultFactory.creatEmptySuccessResult();
    }

    /** 按明确空间返回有限目录，后续打开记录仍走原详情接口。 */
    @Operation(summary = "查询最近保存的创作记录")
    @GetMapping("/creation/records")
    public BaseResult<CreativeRecordPageVO> list(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "work 作品或 brief 创作条件") @RequestParam("kind") String kind,
            @Parameter(description = "每页 1～50 条；省略为 20") @RequestParam(value = "limit", required = false) Integer limit,
            @Parameter(description = "上页时间游标，原样回传；初页不传") @RequestParam(value = "beforeUpdatedAt", required = false) String beforeUpdatedAt,
            @Parameter(description = "上页记录 ID，与时间同时提供") @RequestParam(value = "beforeRecordId", required = false) Long beforeRecordId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (workspaceId == null || workspaceId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var context = contextService.resolveCurrent(workspaceId, REQUEST_SOURCE);
        return BaseResultFactory.creatSuccessResult(CreativeRecordPageVO.from(queryService.list(context,
                CreativeRecordKindEnum.fromValue(kind), limit == null ? CreativeRecordQueryService.DEFAULT_LIMIT : limit,
                beforeUpdatedAt, beforeRecordId)));
    }

    /** 启动器专用目录，只列已实际提交生成任务且仍存在的作品。 */
    @Operation(summary = "查询已开始生成的最近创作")
    @GetMapping("/creation/recent")
    public BaseResult<CreativeRecordPageVO> recent(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam(value = "limit", defaultValue = "8") int limit,
            @RequestParam(value = "beforeUpdatedAt", required = false) String beforeUpdatedAt,
            @RequestParam(value = "beforeRecordId", required = false) Long beforeRecordId,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (workspaceId == null || workspaceId <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        return BaseResultFactory.creatSuccessResult(CreativeRecordPageVO.from(queryService.list(
                contextService.resolveCurrent(workspaceId, REQUEST_SOURCE), CreativeRecordKindEnum.WORK,
                limit, beforeUpdatedAt, beforeRecordId, true)));
    }
}
