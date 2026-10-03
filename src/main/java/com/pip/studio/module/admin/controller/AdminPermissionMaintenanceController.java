package com.pip.studio.module.admin.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.admin.model.form.AdminPermissionDecisionForm;
import com.pip.studio.module.admin.model.form.AdminPermissionPrepareForm;
import com.pip.studio.module.admin.model.vo.AdminPermissionOperationVO;
import com.pip.studio.module.admin.model.vo.AdminPermissionRecoveryVO;
import com.pip.studio.module.admin.model.vo.AdminPermissionSubjectVO;
import com.pip.studio.module.admin.service.AdminPermissionMaintenanceService;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

/** 授权维护专用 HTTP 入口；不接受 Workspace、全局角色或前端提供的操作者身份。 */
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminPermissionMaintenanceController {
    private final UserService users;
    private final AdminPermissionMaintenanceService maintenance;

    /** 全部授权响应禁止浏览器或共享代理缓存。 */
    @ModelAttribute
    public void noStore(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
    }

    @GetMapping("/permissions/subject")
    @Operation(summary = "读取指定用户可维护的六项职责，不自动授权")
    public BaseResult<AdminPermissionSubjectVO> subject(HttpSession session, @RequestParam Long subjectUserId) {
        return BaseResultFactory.creatSuccessResult(AdminPermissionSubjectVO.from(
                maintenance.subject(users.currentUserIdentity(session), subjectUserId)));
    }

    @PostMapping("/permissionChange/prepare")
    @Operation(summary = "冻结一次他人职责变更，等待原授权管理员确认")
    public BaseResult<AdminPermissionOperationVO> prepare(HttpSession session,
            @Valid @RequestBody AdminPermissionPrepareForm form) {
        return BaseResultFactory.creatSuccessResult(AdminPermissionOperationVO.from(
                maintenance.prepare(users.currentUserIdentity(session), form)));
    }

    @PostMapping("/permissionChange/confirm")
    @Operation(summary = "确认原摘要并原子变更职责，重复确认只返回原成功结果")
    public BaseResult<AdminPermissionOperationVO> confirm(HttpSession session,
            @Valid @RequestBody AdminPermissionDecisionForm form) {
        return BaseResultFactory.creatSuccessResult(AdminPermissionOperationVO.from(
                maintenance.confirm(users.currentUserIdentity(session), form)));
    }

    @PostMapping("/permissionChange/cancel")
    @Operation(summary = "取消原待确认请求，不撤销已经成功的职责变更")
    public BaseResult<AdminPermissionOperationVO> cancel(HttpSession session,
            @Valid @RequestBody AdminPermissionDecisionForm form) {
        return BaseResultFactory.creatSuccessResult(AdminPermissionOperationVO.from(
                maintenance.cancel(users.currentUserIdentity(session), form)));
    }

    @GetMapping("/permissionChange/detail")
    @Operation(summary = "读取原操作者的授权请求和原执行结果")
    public BaseResult<AdminPermissionOperationVO> detail(HttpSession session, @RequestParam Long commandId) {
        return BaseResultFactory.creatSuccessResult(AdminPermissionOperationVO.from(
                maintenance.detail(users.currentUserIdentity(session), commandId)));
    }

    @GetMapping("/permissionChange/recovery")
    @Operation(summary = "按原 UUID 只读恢复，未查到不证明原请求失败")
    public BaseResult<AdminPermissionRecoveryVO> recovery(HttpSession session, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(AdminPermissionRecoveryVO.from(
                maintenance.recover(users.currentUserIdentity(session), requestId)));
    }
}
