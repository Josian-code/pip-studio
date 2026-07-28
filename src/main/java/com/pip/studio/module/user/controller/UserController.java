package com.pip.studio.module.user.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.user.model.form.LoginForm;
import com.pip.studio.module.user.model.form.UserAccountProfileUpdateForm;
import com.pip.studio.module.user.model.form.UserRegisterForm;
import com.pip.studio.module.user.model.form.UserProfileUpdateForm;
import com.pip.studio.module.user.model.form.UserSocialBindForm;
import com.pip.studio.module.user.model.vo.UserAccountMutationVO;
import com.pip.studio.module.user.model.vo.UserDeviceOfflineVO;
import com.pip.studio.module.user.model.vo.UserDeviceVO;
import com.pip.studio.module.user.model.vo.UserInviteRecordsVO;
import com.pip.studio.module.user.model.vo.UserLoginVO;
import com.pip.studio.module.user.model.vo.UserLogoutVO;
import com.pip.studio.module.user.model.vo.UserProfileUpdateVO;
import com.pip.studio.module.user.model.vo.UserSessionVO;
import com.pip.studio.module.user.service.UserAccountService;
import com.pip.studio.module.user.service.UserProfileService;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 用户会话接口。
 */
@Tag(name = "用户会话", description = "登录、退出和用户资料接口")
@RestController
@RequestMapping("/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final UserProfileService userProfileService;
    private final UserAccountService userAccountService;

    /**
     * 查询当前登录会话。
     *
     * @param session 当前 HTTP 会话
     * @return 当前会话响应
     */
    @Operation(summary = "查询当前登录会话")
    @GetMapping("/session")
    public BaseResult<UserSessionVO> session(HttpSession session) {
        return BaseResultFactory.creatSuccessResult(userService.session(session));
    }

    /**
     * 用户名密码登录。
     *
     * @param form    登录请求
     * @param session 当前 HTTP 会话
     * @return 登录响应
     */
    @Operation(summary = "用户名密码登录")
    @PostMapping("/auth/login")
    public BaseResult<UserLoginVO> login(@RequestBody(required = false) LoginForm form, HttpSession session) {
        return BaseResultFactory.creatSuccessResult(userService.login(form, session));
    }

    /**
     * 本地账号注册。
     *
     * @param form 注册请求
     * @return 注册成功空响应
     */
    @Operation(summary = "本地账号注册")
    @PostMapping("/auth/register")
    public BaseResult<JsonNode> register(@RequestBody(required = false) UserRegisterForm form) {
        userService.register(form);
        return BaseResultFactory.creatEmptySuccessResult();
    }

    /**
     * 退出登录。
     *
     * @param session 当前 HTTP 会话
     * @return 退出登录响应
     */
    @Operation(summary = "退出登录")
    @PostMapping("/auth/logout")
    public BaseResult<UserLogoutVO> logout(HttpSession session) {
        return BaseResultFactory.creatSuccessResult(userService.logoutTyped(session));
    }

    /**
     * 更新当前用户资料。
     *
     * @param form    更新请求
     * @param session 当前 HTTP 会话
     * @return 更新结果
     */
    @Operation(summary = "更新当前用户资料")
    @PostMapping("/profile")
    public BaseResult<UserProfileUpdateVO> updateProfile(@RequestBody(required = false) UserProfileUpdateForm form, HttpSession session) {
        Long userId = userService.currentUserIdentity(session).userId();
        return BaseResultFactory.creatSuccessResult(userProfileService.updateProfile(userId, form));
    }

    /**
     * 更新我的账户资料。
     *
     * @param form    更新请求
     * @param session 当前 HTTP 会话
     * @return 操作结果
     */
    @Operation(summary = "更新我的账户资料")
    @PostMapping("/account/profile")
    public BaseResult<UserAccountMutationVO> updateAccountProfile(
            @RequestBody(required = false) UserAccountProfileUpdateForm form,
            HttpSession session
    ) {
        Long userId = userService.currentUserIdentity(session).userId();
        return BaseResultFactory.creatSuccessResult(userAccountService.updateAccountProfile(userId, form));
    }

    /**
     * 绑定或解绑我的社交账号。
     *
     * @param form    社交绑定请求
     * @param session 当前 HTTP 会话
     * @return 操作结果
     */
    @Operation(summary = "绑定或解绑我的社交账号")
    @PostMapping("/account/social")
    public BaseResult<UserAccountMutationVO> updateSocialBinding(
            @RequestBody(required = false) UserSocialBindForm form,
            HttpSession session
    ) {
        Long userId = userService.currentUserIdentity(session).userId();
        return BaseResultFactory.creatSuccessResult(userAccountService.updateSocialBinding(userId, form));
    }

    /**
     * 查询我的登录设备。
     *
     * @param session 当前 HTTP 会话
     * @return 登录设备列表
     */
    @Operation(summary = "查询我的登录设备")
    @GetMapping("/account/devices")
    public BaseResult<List<UserDeviceVO>> listDevices(HttpSession session) {
        Long userId = userService.currentUserIdentity(session).userId();
        return BaseResultFactory.creatSuccessResult(userAccountService.listDevices(userId));
    }

    /**
     * 下线其他登录设备。
     *
     * @param session 当前 HTTP 会话
     * @return 下线结果
     */
    @Operation(summary = "下线其他登录设备")
    @PostMapping("/account/devices/offline-others")
    public BaseResult<UserDeviceOfflineVO> offlineOtherDevices(HttpSession session) {
        Long userId = userService.currentUserIdentity(session).userId();
        return BaseResultFactory.creatSuccessResult(userAccountService.offlineOtherDevices(userId));
    }

    /**
     * 查询我的邀请记录。
     *
     * @param session 当前 HTTP 会话
     * @return 邀请记录
     */
    @Operation(summary = "查询我的邀请记录")
    @GetMapping("/account/invite-records")
    public BaseResult<UserInviteRecordsVO> inviteRecords(HttpSession session) {
        Long userId = userService.currentUserIdentity(session).userId();
        return BaseResultFactory.creatSuccessResult(userAccountService.inviteRecords(userId));
    }

    /**
     * 注销我的账户。
     *
     * @param session 当前 HTTP 会话
     * @return 操作结果
     */
    @Operation(summary = "注销我的账户")
    @PostMapping("/account/deactivate")
    public BaseResult<UserAccountMutationVO> deactivateAccount(HttpSession session) {
        Long userId = userService.currentUserIdentity(session).userId();
        return BaseResultFactory.creatSuccessResult(userAccountService.deactivateAccount(userId));
    }

}
