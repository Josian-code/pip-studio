package com.pip.studio.module.admin.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.admin.model.form.AdminQueueSettingsForm;
import com.pip.studio.module.admin.model.form.AdminTaskRequeueForm;
import com.pip.studio.module.admin.model.vo.AdminPayloadVO;
import com.pip.studio.module.admin.service.AdminService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 系统管理接口，负责后台首页、队列配置和后台实时事件。
 */
@Tag(name = "系统管理", description = "后台首页和队列管理接口")
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminController {

    private final UserService userService;
    private final AdminService adminService;

    /**
     * 查询后台首页聚合数据。
     *
     * @param session 当前 HTTP 会话
     * @return 后台首页响应
     */
    @Operation(summary = "查询后台首页聚合数据")
    @GetMapping("/dashboard")
    public BaseResult<AdminPayloadVO> admin(HttpSession session) {
        CurrentUserIdentity user = currentAdmin(session);
        return BaseResultFactory.creatSuccessResult(adminService.admin(user.userId()));
    }

    /**
     * 保存队列配置。
     *
     * @param form    保存请求
     * @param session 当前 HTTP 会话
     * @return 后台首页响应
     */
    @Operation(summary = "保存队列配置")
    @PostMapping("/queue-settings")
    public BaseResult<AdminPayloadVO> saveQueueSettings(
            @RequestBody(required = false) @Valid AdminQueueSettingsForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = currentAdmin(session);
        return BaseResultFactory.creatSuccessResult(adminService.saveQueueSettingsTyped(user.userId(), form));
    }

    /**
     * 执行后台任务操作。
     *
     * @param form    操作请求
     * @param session 当前 HTTP 会话
     * @return 后台首页响应
     */
    @Operation(summary = "执行后台任务操作")
    @PostMapping("/tasks/requeue")
    public BaseResult<AdminPayloadVO> requeueTasks(
            @RequestBody(required = false) @Valid AdminTaskRequeueForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = currentAdmin(session);
        return BaseResultFactory.creatSuccessResult(adminService.requeueTasksTyped(user.userId(), form));
    }

    /**
     * 推送后台队列实时事件。
     *
     * @param session 当前 HTTP 会话
     * @return 管理员 SSE 连接
     */
    @Operation(summary = "推送后台队列实时事件")
    @GetMapping("/events")
    public SseEmitter adminEvents(HttpSession session) {
        currentAdmin(session);
        return adminService.adminEvents();
    }

    private CurrentUserIdentity currentAdmin(HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        if (!"admin".equalsIgnoreCase(user.role())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        return user;
    }
}
