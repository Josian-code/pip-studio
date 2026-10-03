package com.pip.studio.module.workspace.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.model.vo.SettingsPayloadVO;
import com.pip.studio.module.workspace.service.WorkspaceSettingsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工作空间设置接口，负责设置页聚合数据。
 */
@Tag(name = "工作空间设置", description = "工作空间设置页聚合接口")
@RestController
@RequestMapping("/settings")
@RequiredArgsConstructor
public class WorkspaceSettingsController {

    private final UserService userService;
    private final WorkspaceSettingsService workspaceSettingsService;

    /**
     * 查询设置页数据。
     *
     * @param accountId 选中的公众号账号 ID
     * @param mode      设置页模式
     * @param includeAccounts 旧设置页是否需要全量账号，新页面使用独立分页接口
     * @param session   当前 HTTP 会话
     * @return 设置页响应
     */
    @Operation(summary = "查询设置页数据")
    @GetMapping("/payload")
    public BaseResult<SettingsPayloadVO> settings(
            @RequestParam(name = "accountId", required = false) Long accountId,
            @RequestParam(name = "mode", required = false, defaultValue = "") String mode,
            @RequestParam(name = "includeAccounts", defaultValue = "true") boolean includeAccounts,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        SettingsPayloadVO result = workspaceSettingsService.settingsPayload(user.userId(), accountId, mode, includeAccounts);
        return BaseResultFactory.creatSuccessResult(result);
    }

}
