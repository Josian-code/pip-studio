package com.pip.studio.module.publish.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.publish.model.form.LegacyPublishRetireExecuteForm;
import com.pip.studio.module.publish.model.form.LegacyPublishRetirePrepareForm;
import com.pip.studio.module.publish.model.form.LegacyPublishResolvePrepareForm;
import com.pip.studio.module.publish.model.vo.LegacyPublishJobVO;
import com.pip.studio.module.publish.model.vo.LegacyPublishPageVO;
import com.pip.studio.module.publish.model.vo.LegacyPublishRecordVO;
import com.pip.studio.module.publish.model.vo.LegacyPublishRetireConfirmationVO;
import com.pip.studio.module.publish.model.vo.LegacyPublishSourceVO;
import com.pip.studio.module.publish.model.vo.LegacyPublishResolutionVO;
import com.pip.studio.module.publish.model.vo.LegacyPublishResolveConfirmationVO;
import com.pip.studio.module.publish.service.LegacyPublishReconciliationService;
import com.pip.studio.module.publish.service.LegacyPublishResolutionService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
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

/** 显式空间的历史核对 HTTP 边界，不执行平台、不隐式放开发送资格。 */
@RestController
@RequestMapping("/publish/legacy")
@RequiredArgsConstructor
public class LegacyPublishController {
    private final LegacyPublishReconciliationService legacy;
    private final WorkspaceContextService contexts;
    private final LegacyPublishResolutionService resolutions;

    /** 原记录精确摘要及最近人工结论，不自动补全缺失关联。 */
    @GetMapping("/resolution/source")
    public BaseResult<LegacyPublishSourceVO> source(@RequestParam Long workspaceId,
            @RequestParam String recordKind, @RequestParam Long recordId, HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(resolutions.detail(context(workspaceId, response), recordKind, recordId));
    }

    /** 冻结本次核对的来源摘要、代次与证据，不写结论或释放资格。 */
    @PostMapping("/resolution/prepare")
    public BaseResult<LegacyPublishResolveConfirmationVO> prepareResolution(
            @Valid @RequestBody LegacyPublishResolvePrepareForm form, HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(resolutions.prepare(context(form.workspaceId(), response), form));
    }

    /** 永久核对键只读恢复。 */
    @GetMapping("/resolution/recovery")
    public BaseResult<LegacyPublishResolveConfirmationVO> recoverResolution(@RequestParam Long workspaceId,
            @RequestParam String requestId, HttpServletResponse response) {
        if (!requestId.matches("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return BaseResultFactory.creatSuccessResult(resolutions.recover(context(workspaceId, response), requestId));
    }

    /** 统一 Command 确认后追加核对结论，不执行平台动作。 */
    @PostMapping("/resolution/execute")
    public BaseResult<LegacyPublishResolutionVO> executeResolution(@Valid @RequestBody LegacyPublishRetireExecuteForm form,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(resolutions.execute(context(form.workspaceId(), response), form.commandId()));
    }

    /** 物理分页读取旧包、草稿或回执。 */
    @GetMapping("/records")
    public BaseResult<LegacyPublishPageVO<LegacyPublishRecordVO>> records(@RequestParam Long workspaceId,
            @RequestParam String recordKind, @RequestParam(required = false) Long afterId,
            @RequestParam(defaultValue = "25") int limit, HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(legacy.records(context(workspaceId, response), recordKind, afterId, limit));
    }

    /** 包含软删除的旧任务目录，不传原始输入/输出。 */
    @GetMapping("/jobs")
    public BaseResult<LegacyPublishPageVO<LegacyPublishJobVO>> jobs(@RequestParam Long workspaceId,
            @RequestParam(required = false) Long afterId, @RequestParam(defaultValue = "25") int limit,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(legacy.tasks(context(workspaceId, response), afterId, limit));
    }

    /** 原任务只读恢复与确认前核对。 */
    @GetMapping("/job")
    public BaseResult<LegacyPublishJobVO> job(@RequestParam Long workspaceId, @RequestParam Long jobId,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(legacy.detail(context(workspaceId, response), jobId));
    }

    /** 只准备本人原任务停用的确认摘要。 */
    @PostMapping("/retirement/prepare")
    public BaseResult<LegacyPublishRetireConfirmationVO> prepare(@Valid @RequestBody LegacyPublishRetirePrepareForm form,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(legacy.prepare(context(form.workspaceId(), response), form));
    }

    /** 原请求只读恢复，没有时不代建另一个意图。 */
    @GetMapping("/retirement/recovery")
    public BaseResult<LegacyPublishRetireConfirmationVO> recover(@RequestParam Long workspaceId,
            @RequestParam String requestId, HttpServletResponse response) {
        if (!requestId.matches("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return BaseResultFactory.creatSuccessResult(legacy.recover(context(workspaceId, response), requestId));
    }

    /** 经统一 Command 明确确认后停用原任务，不释放旧包/草稿/回执限制。 */
    @PostMapping("/retirement/execute")
    public BaseResult<LegacyPublishJobVO> execute(@Valid @RequestBody LegacyPublishRetireExecuteForm form,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(legacy.execute(context(form.workspaceId(), response), form.commandId()));
    }

    private WorkspaceRequestContext context(Long workspaceId, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (workspaceId == null || workspaceId <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        return contexts.resolveCurrent(workspaceId, "web");
    }
}
