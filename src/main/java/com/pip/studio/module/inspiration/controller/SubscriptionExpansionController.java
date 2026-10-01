package com.pip.studio.module.inspiration.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.inspiration.model.form.SubscriptionExpansionPrepareForm;
import com.pip.studio.module.inspiration.model.form.SubscriptionExpansionStartForm;
import com.pip.studio.module.inspiration.model.vo.SubscriptionExpansionVO;
import com.pip.studio.module.inspiration.service.subscription.SubscriptionExpansionService;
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

/** 订阅临时方向 HTTP 边界；报价、明确确认和只读恢复分别表达。 */
@RestController
@RequestMapping("/inspiration/subscription/expansion")
@RequiredArgsConstructor
public class SubscriptionExpansionController {
    private final SubscriptionExpansionService expansions;
    private final WorkspaceContextService contexts;

    /** 冻结本轮材料与额度报价，不调用模型。 */
    @PostMapping("/prepare")
    public BaseResult<SubscriptionExpansionVO> prepare(@Valid @RequestBody SubscriptionExpansionPrepareForm form,
            HttpServletResponse response) {
        noStore(response);
        return BaseResultFactory.creatSuccessResult(expansions.prepare(
                contexts.resolveCurrent(form.workspaceId(), "web"), form));
    }

    /** 用户确认原预算后创建唯一收费任务。 */
    @PostMapping("/start")
    public BaseResult<SubscriptionExpansionVO> start(@Valid @RequestBody SubscriptionExpansionStartForm form,
            HttpServletResponse response) {
        noStore(response);
        return BaseResultFactory.creatSuccessResult(expansions.start(
                contexts.resolveCurrent(form.workspaceId(), "web"), form));
    }

    /** 只读原永久请求，不换键、不重新生成过期内容。 */
    @GetMapping("/recovery")
    public BaseResult<SubscriptionExpansionVO> recovery(@RequestParam Long workspaceId,
            @RequestParam String requestId, HttpServletResponse response) {
        noStore(response);
        if (workspaceId == null || workspaceId <= 0 || requestId == null
                || !requestId.matches("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return BaseResultFactory.creatSuccessResult(expansions.recover(
                contexts.resolveCurrent(workspaceId, "web"), requestId));
    }

    private void noStore(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
    }
}
