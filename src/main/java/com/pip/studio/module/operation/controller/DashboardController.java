package com.pip.studio.module.operation.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.operation.model.form.DashboardPageQueryForm;
import com.pip.studio.module.operation.model.vo.DashboardAlertsVO;
import com.pip.studio.module.operation.model.vo.DashboardContentPageVO;
import com.pip.studio.module.operation.model.vo.DashboardIdeasPageVO;
import com.pip.studio.module.operation.model.vo.DashboardPageVO;
import com.pip.studio.module.operation.service.DashboardService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工作台接口，负责首页聚合、作品分页和提醒中心。
 */
@Tag(name = "工作台", description = "首页聚合、作品分页和提醒中心接口")
@RestController
@RequestMapping("/operation")
@RequiredArgsConstructor
public class DashboardController {

    private final UserService userService;
    private final DashboardService dashboardService;

    /**
     * 查询首页工作台聚合数据。
     *
     * @param session 当前 HTTP 会话
     * @return 工作台聚合响应
     */
    @Operation(summary = "查询首页工作台聚合数据")
    @GetMapping("/dashboard")
    public BaseResult<DashboardPageVO> dashboard(HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        try {
            return BaseResultFactory.creatSuccessResult(dashboardService.dashboard(user.userId()));
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(Code.DASHBOARD_QUERY_FAILED);
        }
    }

    /**
     * 查询工作台灵感热点分页数据。
     *
     * @param form    查询参数
     * @param session 当前 HTTP 会话
     * @return 灵感热点分页响应
     */
    @Operation(summary = "查询工作台灵感热点分页数据")
    @GetMapping("/dashboard/ideas")
    public BaseResult<DashboardIdeasPageVO> ideas(@ModelAttribute DashboardPageQueryForm form, HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        try {
            DashboardPageQueryForm safeForm = form == null ? new DashboardPageQueryForm() : form;
            return BaseResultFactory.creatSuccessResult(
                    dashboardService.ideas(user.userId(), safeForm.getLimit(), safeForm.getOffset(), safeForm.getSource()));
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(Code.DASHBOARD_QUERY_FAILED);
        }
    }

    /**
     * 查询作品分页数据。
     *
     * @param form    查询参数
     * @param session 当前 HTTP 会话
     * @return 作品分页响应
     */
    @Operation(summary = "查询作品分页数据")
    @GetMapping("/dashboard/works")
    public BaseResult<DashboardContentPageVO> works(@ModelAttribute DashboardPageQueryForm form, HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        try {
            DashboardPageQueryForm safeForm = form == null ? new DashboardPageQueryForm() : form;
            return BaseResultFactory.creatSuccessResult(
                    dashboardService.works(user.userId(), safeForm.getLimit(), safeForm.getOffset()));
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(Code.DASHBOARD_QUERY_FAILED);
        }
    }

    /**
     * 查询工作台提醒中心。
     *
     * @param session 当前 HTTP 会话
     * @return 提醒中心响应
     */
    @Operation(summary = "查询工作台提醒中心")
    @GetMapping("/dashboard/alerts")
    public BaseResult<DashboardAlertsVO> alerts(HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        try {
            return BaseResultFactory.creatSuccessResult(dashboardService.alerts(user.userId()));
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(Code.DASHBOARD_QUERY_FAILED);
        }
    }

    /**
     * 关闭指定工作台提醒。
     *
     * @param alertId 提醒 ID
     * @param session 当前 HTTP 会话
     * @return 关闭后的提醒中心响应
     */
    @Operation(summary = "关闭指定工作台提醒")
    @PostMapping("/dashboard/alerts/dismiss")
    public BaseResult<DashboardAlertsVO> dismissAlert(@RequestParam String alertId, HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        try {
            return BaseResultFactory.creatSuccessResult(dashboardService.dismissAlertTyped(user.userId(), alertId));
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(Code.DASHBOARD_QUERY_FAILED);
        }
    }

}
