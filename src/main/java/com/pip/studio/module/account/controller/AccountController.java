package com.pip.studio.module.account.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.module.user.service.CurrentUserContext;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.account.model.form.PlatformAccountSaveForm;
import com.pip.studio.module.account.model.form.PlatformAccountSwitchForm;
import com.pip.studio.module.account.model.vo.PlatformAccountDetailVO;
import com.pip.studio.module.account.model.vo.PlatformAccountListVO;
import com.pip.studio.module.account.model.vo.PlatformAccountSaveVO;
import com.pip.studio.module.account.model.vo.PlatformAccountSwitchVO;
import com.pip.studio.module.account.service.PlatformAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 平台账号接口。
 */
@Tag(name = "平台账号", description = "Workspace 内平台账号接口")
@RestController
@RequestMapping("/account")
@RequiredArgsConstructor
public class AccountController {

    private final CurrentUserContext currentUserContext;
    private final PlatformAccountService platformAccountService;

    /**
     * 查询当前 Workspace 下平台账号列表。
     *
     * @param workspaceId 工作空间 ID，当前 MVP 由后端登录态兜底解析
     * @return 平台账号列表响应
     */
    @Operation(summary = "查询平台账号列表")
    @GetMapping("/list")
    public BaseResult<PlatformAccountListVO> list(@RequestParam(name = "workspaceId", required = false) Long workspaceId) {
        return BaseResultFactory.creatSuccessResult(platformAccountService.listAccounts(requireCurrentUserId()));
    }

    /**
     * 查询平台账号详情。
     *
     * @param accountId   平台账号 ID
     * @param workspaceId 工作空间 ID，当前 MVP 由后端登录态兜底解析
     * @param mode        表单模式
     * @return 平台账号详情响应
     */
    @Operation(summary = "查询平台账号详情")
    @GetMapping("/detail")
    public BaseResult<PlatformAccountDetailVO> detail(
            @RequestParam(name = "accountId", required = false) Long accountId,
            @RequestParam(name = "workspaceId", required = false) Long workspaceId,
            @RequestParam(name = "mode", required = false, defaultValue = "") String mode
    ) {
        return BaseResultFactory.creatSuccessResult(platformAccountService.detail(requireCurrentUserId(), accountId, mode));
    }

    /**
     * 保存平台账号配置。
     *
     * @param request 保存请求
     * @return 保存结果
     */
    @Operation(summary = "保存平台账号配置")
    @PostMapping("/save")
    public BaseResult<PlatformAccountSaveVO> save(@RequestBody(required = false) @Valid PlatformAccountSaveForm request) {
        return BaseResultFactory.creatSuccessResult(platformAccountService.save(requireCurrentUserId(), request));
    }

    /**
     * 删除平台账号配置。
     *
     * @param accountId 平台账号 ID
     * @return 删除结果
     */
    @Operation(summary = "删除平台账号配置")
    @PostMapping("/delete")
    public BaseResult<?> delete(@RequestParam(name = "accountId", required = false) Long accountId) {
        platformAccountService.delete(requireCurrentUserId(), accountId);
        return BaseResultFactory.creatEmptySuccessResult();
    }

    /**
     * 切换当前平台账号。
     *
     * @param form 切换请求
     * @return 当前平台账号响应
     */
    @Operation(summary = "切换当前平台账号")
    @PostMapping("/switchActive")
    public BaseResult<PlatformAccountSwitchVO> switchActive(@RequestBody(required = false) PlatformAccountSwitchForm form) {
        return BaseResultFactory.creatSuccessResult(platformAccountService.switchActive(form));
    }

    private Long requireCurrentUserId() {
        Long userId = currentUserContext.currentUserId();
        return userId;
    }
}
