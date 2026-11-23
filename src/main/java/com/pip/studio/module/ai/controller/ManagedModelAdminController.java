package com.pip.studio.module.ai.controller;

import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.admin.service.AdminAccessService;
import com.pip.studio.module.ai.model.form.ManagedModelDefaultForm;
import com.pip.studio.module.ai.model.form.ManagedModelPolicyCreateForm;
import com.pip.studio.module.ai.model.form.ManagedModelPolicyStateForm;
import com.pip.studio.module.ai.model.vo.ManagedModelDefaultVO;
import com.pip.studio.module.ai.model.vo.ManagedModelPolicyVO;
import com.pip.studio.module.ai.service.ManagedModelPolicyService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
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

/** 托管模型策略的后台 HTTP 适配；不提供读写系统秘密或直接调用模型的接口。 */
@RestController
@RequestMapping("/ai")
@RequiredArgsConstructor
@Tag(name = "托管模型策略管理")
public class ManagedModelAdminController {
    private final UserService userService;
    private final AdminAccessService adminAccessService;
    private final ManagedModelPolicyService policyService;

    /** 分页读取数据库条件，不验证供应商。 */
    @GetMapping("/admin/managedModel/page")
    @Operation(summary = "分页查询托管模型策略")
    public BaseResult<PageResponseVO<ManagedModelPolicyVO>> page(HttpSession session, HttpServletResponse response,
            @RequestParam(required = false) CreationModelRoleEnum role,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int pageSize) {
        var result = policyService.page(admin(session, response), role, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(ManagedModelPolicyVO::from).toList(), result.getTotalCount()));
    }

    /** 详情包含不可变条件与当前控制版本。 */
    @GetMapping("/admin/managedModel/detail")
    @Operation(summary = "读取托管模型策略")
    public BaseResult<ManagedModelPolicyVO> detail(HttpSession session, HttpServletResponse response,
                                                  @RequestParam Long policyId) {
        admin(session, response);
        return BaseResultFactory.creatSuccessResult(ManagedModelPolicyVO.from(policyService.detail(policyId)));
    }

    /** 直接读取当前默认与 CAS，避免客户端遍历分页列表或把当前页缺失误当成未配置。 */
    @GetMapping("/admin/managedModel/default")
    @Operation(summary = "读取角色当前默认托管模型")
    public BaseResult<ManagedModelDefaultVO> selectedDefault(HttpSession session, HttpServletResponse response,
                                                            @RequestParam CreationModelRoleEnum role) {
        admin(session, response);
        var policy = policyService.selectedDefault(role);
        return BaseResultFactory.creatSuccessResult(new ManagedModelDefaultVO(role,
                policy == null ? null : ManagedModelPolicyVO.from(policy)));
    }

    /** 新版本默认停用，不能覆盖已登记版本。 */
    @PostMapping("/admin/managedModel/create")
    @Operation(summary = "登记不可变托管模型版本")
    public BaseResult<ManagedModelPolicyVO> create(HttpSession session, HttpServletResponse response,
                                                   @RequestBody @Valid ManagedModelPolicyCreateForm form) {
        return BaseResultFactory.creatSuccessResult(ManagedModelPolicyVO.from(policyService.create(admin(session, response), form)));
    }

    /** 启停不是默认切换、外部调用或真实可用性验证。 */
    @PostMapping("/admin/managedModel/state")
    @Operation(summary = "CAS 启停托管模型版本")
    public BaseResult<ManagedModelPolicyVO> state(HttpSession session, HttpServletResponse response,
                                                  @RequestBody @Valid ManagedModelPolicyStateForm form) {
        return BaseResultFactory.creatSuccessResult(ManagedModelPolicyVO.from(policyService.setEnabled(admin(session, response), form)));
    }

    /** 显式切换或清除默认；返回空成功响应，不使用 null 业务数据。 */
    @PostMapping("/admin/managedModel/default")
    @Operation(summary = "CAS 切换或清除角色默认模型")
    public BaseResult<?> selectDefault(HttpSession session, HttpServletResponse response,
                                       @RequestBody @Valid ManagedModelDefaultForm form) {
        policyService.selectDefault(admin(session, response), form);
        return BaseResultFactory.creatEmptySuccessResult();
    }

    private CurrentUserIdentity admin(HttpSession session, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        var actor = userService.currentUserIdentity(session);
        adminAccessService.requireAdmin(actor);
        return actor;
    }

    @PostMapping("/admin/managedModel/textDefault")
    public BaseResult<?> textDefault(HttpSession session, HttpServletResponse response, @RequestBody @Valid ManagedModelDefaultForm form,
                                     @RequestParam(required=false) Long strategyId, @RequestParam(required=false) Long strategyVersion) {
        policyService.selectTextDefault(admin(session,response), form, strategyId, strategyVersion);
        return BaseResultFactory.creatEmptySuccessResult();
    }
}
