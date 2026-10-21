package com.pip.studio.module.account.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.account.model.vo.PlatformConnectivityVO;
import com.pip.studio.module.account.service.PlatformConnectivityService;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/account/admin/socialPlatform")
public class PlatformConnectivityAdminController {
    private final UserService users;
    private final PlatformConnectivityService connectivity;

    @Operation(summary = "检测平台官方 API 网络连通性，不使用用户凭据")
    @PostMapping("/probeConnectivity")
    public BaseResult<PlatformConnectivityVO> probe(HttpSession session, @RequestParam String platformKey) {
        return BaseResultFactory.creatSuccessResult(PlatformConnectivityVO.from(
            connectivity.probe(users.currentUserIdentity(session), platformKey)));
    }
}
