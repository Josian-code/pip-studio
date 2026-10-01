package com.pip.studio.module.inspiration.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.inspiration.model.form.HotspotManagedExpansionPrepareForm;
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

/** 热点托管发散的新入口；旧热点会话只通过原只读接口恢复。 */
@RestController
@RequestMapping("/inspiration/hotspot/expansion")
@RequiredArgsConstructor
public class HotspotManagedExpansionController {
    private final SubscriptionExpansionService expansions;
    private final WorkspaceContextService contexts;

    /** 冻结当前来源、账号画像和报价，不触发模型或预占额度。 */
    @PostMapping("/prepare")
    public BaseResult<SubscriptionExpansionVO> prepare(@Valid @RequestBody HotspotManagedExpansionPrepareForm form,
            HttpServletResponse response) {
        noStore(response);
        return BaseResultFactory.creatSuccessResult(expansions.prepareHotspot(
                contexts.resolveCurrent(form.workspaceId(), "web"), form));
    }

    /** 明确确认原预算后启动唯一托管 Job。 */
    @PostMapping("/start")
    public BaseResult<SubscriptionExpansionVO> start(@Valid @RequestBody SubscriptionExpansionStartForm form,
            HttpServletResponse response) {
        noStore(response);
        return BaseResultFactory.creatSuccessResult(expansions.startHotspot(
                contexts.resolveCurrent(form.workspaceId(), "web"), form));
    }

    /** 只读原请求；不依据当前热点重新获取来源或自动发起收费任务。 */
    @GetMapping("/recovery")
    public BaseResult<SubscriptionExpansionVO> recovery(@RequestParam Long workspaceId,
            @RequestParam String requestId, HttpServletResponse response) {
        noStore(response);
        if (workspaceId == null || workspaceId <= 0 || requestId == null
                || !requestId.matches("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return BaseResultFactory.creatSuccessResult(expansions.recoverHotspot(
                contexts.resolveCurrent(workspaceId, "web"), requestId));
    }

    private void noStore(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
    }
}
