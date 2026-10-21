package com.pip.studio.module.account.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.account.model.form.PlatformAccountAdminRecordSaveForm;
import com.pip.studio.module.account.model.vo.PlatformAccountAdminDetailVO;
import com.pip.studio.module.account.model.vo.PlatformAccountPublishRecordVO;
import com.pip.studio.module.account.service.PlatformAccountAdminService;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

/** 独立社交媒体后台的用户账号入口，业务事实仍由 account 拥有。 */
@RestController
@RequestMapping("/account/admin/platformAccount")
@RequiredArgsConstructor
@Tag(name = "PlatformAccountAdmin", description = "显式管理权限下查看账号资料、画像、脱敏连接及发布历史")
public class PlatformAccountAdminController {
    private final PlatformAccountAdminService accounts;
    private final UserService users;

    @GetMapping("/page")
    @Operation(summary = "跨空间物理分页查询平台账号普通资料")
    public BaseResult<PageResponseVO<PlatformAccountAdminDetailVO>> page(HttpSession session,
            @RequestParam(required = false) Long workspaceId, @RequestParam(required = false) Long createUserId,
            @RequestParam(required = false) String platformKey, @RequestParam(required = false) String query,
            @RequestParam(required = false) String authStatus, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        var result = accounts.page(users.currentUserIdentity(session), workspaceId, createUserId,
                platformKey, query, authStatus, page, size);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformAccountAdminDetailVO::from).toList(), result.getTotalCount()));
    }

    @GetMapping("/detail")
    @Operation(summary = "按真实空间与账号读取资料、画像、脱敏连接与发布统计")
    public BaseResult<PlatformAccountAdminDetailVO> detail(HttpSession session, @RequestParam Long workspaceId,
            @RequestParam Long accountId, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return BaseResultFactory.creatSuccessResult(PlatformAccountAdminDetailVO.from(
                accounts.detail(users.currentUserIdentity(session), workspaceId, accountId)));
    }

    @PostMapping("/saveRecord")
    @Operation(summary = "CAS 保存账号基本信息、画像及创作偏好")
    public BaseResult<PlatformAccountAdminDetailVO> saveRecord(HttpSession session,
            @Valid @RequestBody PlatformAccountAdminRecordSaveForm form, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return BaseResultFactory.creatSuccessResult(PlatformAccountAdminDetailVO.from(
                accounts.saveRecord(users.currentUserIdentity(session), form)));
    }

    @PostMapping(value = "/uploadAvatar", consumes = "multipart/form-data")
    @Operation(summary = "上传明确账号的头像草稿，保存资料后生效")
    public BaseResult<String> uploadAvatar(HttpSession session, @RequestParam Long workspaceId,
            @RequestParam Long accountId, @RequestParam org.springframework.web.multipart.MultipartFile file,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return BaseResultFactory.creatSuccessResult(accounts.uploadAvatar(users.currentUserIdentity(session), workspaceId, accountId, file));
    }

    @GetMapping("/publishRecordPage")
    @Operation(summary = "按真实账号物理分页读取发布作品及最新交付事实")
    public BaseResult<PageResponseVO<PlatformAccountPublishRecordVO>> publishRecordPage(HttpSession session,
            @RequestParam Long workspaceId, @RequestParam Long accountId,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        var result = accounts.publishRecordPage(users.currentUserIdentity(session), workspaceId, accountId, page, size);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformAccountPublishRecordVO::from).toList(), result.getTotalCount()));
    }

    @GetMapping("/publishAttemptPage")
    @Operation(summary = "按真实账号物理分页读取实际投递尝试与回执历史")
    public BaseResult<PageResponseVO<PlatformAccountPublishRecordVO>> publishAttemptPage(HttpSession session,
            @RequestParam Long workspaceId, @RequestParam Long accountId,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        var result = accounts.publishAttemptPage(users.currentUserIdentity(session), workspaceId, accountId, page, size);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformAccountPublishRecordVO::from).toList(), result.getTotalCount()));
    }
}
