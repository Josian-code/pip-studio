package com.pip.studio.module.account.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.account.model.form.PlatformConfigExportForm;
import com.pip.studio.module.account.model.form.PlatformConfigImportForm;
import com.pip.studio.module.account.model.form.PlatformConfigPreviewForm;
import com.pip.studio.module.account.model.vo.PlatformConfigImportLookupVO;
import com.pip.studio.module.account.model.vo.PlatformConfigImportResultVO;
import com.pip.studio.module.account.model.vo.PlatformConfigPackageVO;
import com.pip.studio.module.account.model.vo.PlatformConfigPreviewVO;
import com.pip.studio.module.account.service.PlatformConfigPackageCodec;
import com.pip.studio.module.account.service.PlatformConfigPackageService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 全局配置包管理 HTTP 边界；全部操作仍由 Owner 服务校验管理员身份。 */
@RestController
@RequestMapping("/account/admin/socialPlatform")
@Tag(name = "社交媒体平台配置包")
@RequiredArgsConstructor
public class PlatformConfigPackageAdminController {
    private final UserService userService;
    private final PlatformConfigPackageService packages;
    private final PlatformConfigPackageCodec codec;

    @PostMapping("/configPackage/preview")
    @Operation(summary = "预览配置包与依赖，不写库、不联网或改变验证状态")
    public BaseResult<PlatformConfigPreviewVO> preview(HttpSession session,
            @RequestBody @Valid PlatformConfigPreviewForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformConfigPreviewVO.from(
                packages.preview(userService.currentUserIdentity(session), form.packageJson())));
    }

    @PostMapping("/configPackage/import")
    @Operation(summary = "按精确预览原子追加草稿，不启用平台或规则")
    public BaseResult<PlatformConfigImportResultVO> importDrafts(HttpSession session,
            @RequestBody @Valid PlatformConfigImportForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformConfigImportResultVO.from(
                packages.importDrafts(userService.currentUserIdentity(session), form)));
    }

    @GetMapping("/configPackage/importResult")
    @Operation(summary = "原管理员按永久请求键查询提交回执，未找到不表示已失败")
    public BaseResult<PlatformConfigImportLookupVO> importResult(HttpSession session, @RequestParam String requestId) {
        var result = packages.findImport(userService.currentUserIdentity(session), requestId);
        return BaseResultFactory.creatSuccessResult(new PlatformConfigImportLookupVO(
                requestId, result != null, result == null ? null : PlatformConfigImportResultVO.from(result)));
    }

    @PostMapping("/configPackage/export")
    @Operation(summary = "导出明确全局版本与公开引用并审计，不包含租户账号或秘密")
    public BaseResult<PlatformConfigPackageVO> exportPackage(HttpSession session,
            @RequestBody @Valid PlatformConfigExportForm form) {
        var result = packages.exportPackage(userService.currentUserIdentity(session), form);
        return BaseResultFactory.creatSuccessResult(PlatformConfigPackageVO.from(result, codec.encode(result)));
    }
}
