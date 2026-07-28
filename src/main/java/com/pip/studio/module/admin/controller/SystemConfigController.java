package com.pip.studio.module.admin.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.admin.model.form.SystemConfigSaveForm;
import com.pip.studio.module.admin.model.vo.SystemConfigVO;
import com.pip.studio.module.admin.service.AdminAccessService;
import com.pip.studio.module.admin.service.SystemSettingService;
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

/**
 * 系统通用配置接口。
 */
@Tag(name = "系统通用配置", description = "读取和保存前端通用界面配置")
@RestController
@RequestMapping("/config")
@RequiredArgsConstructor
public class SystemConfigController {

    private final UserService userService;
    private final AdminAccessService adminAccessService;
    private final SystemSettingService systemSettingService;

    /**
     * 获取前端通用界面配置。
     *
     * @return 配置响应
     */
    @Operation(summary = "获取前端通用界面配置")
    @GetMapping("/web/getConfig")
    public BaseResult<SystemConfigVO> getConfig() {
        return BaseResultFactory.creatSuccessResult(systemSettingService.getWebConfig());
    }

    /**
     * 保存前端通用界面配置。
     *
     * @param form    配置保存请求
     * @param session 当前 HTTP 会话
     * @return 空成功响应
     */
    @Operation(summary = "保存前端通用界面配置")
    @PostMapping("/saveConfig")
    public BaseResult<?> saveConfig(
            @RequestBody @Valid SystemConfigSaveForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        adminAccessService.requireAdmin(user);
        systemSettingService.saveWebConfig(form.getConfig());
        return BaseResultFactory.creatEmptySuccessResult();
    }
}
