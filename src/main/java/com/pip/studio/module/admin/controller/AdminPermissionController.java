package com.pip.studio.module.admin.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.admin.model.vo.AdminPermissionSnapshotVO;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 当前用户的显式管理权限；没有依赖总角色的隐式自动授权。 */
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminPermissionController {
    private final UserService users;
    private final AdminPermissionService permissions;

    @GetMapping("/permissions/current")
    @Operation(summary = "读取自己的显式管理权限，不授予或续期权限")
    public BaseResult<AdminPermissionSnapshotVO> current(HttpSession session, HttpServletResponse response) {
        response.setHeader(org.springframework.http.HttpHeaders.CACHE_CONTROL, "no-store");
        return BaseResultFactory.creatSuccessResult(AdminPermissionSnapshotVO.from(
                permissions.current(users.currentUserIdentity(session))));
    }
}
