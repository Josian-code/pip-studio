package com.pip.studio.module.material.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.material.model.form.TemplateAssetRebuildForm;
import com.pip.studio.module.material.model.form.TemplateImportFileForm;
import com.pip.studio.module.material.model.form.TemplateImportUrlForm;
import com.pip.studio.module.material.model.vo.TemplateAssetPackVO;
import com.pip.studio.module.material.model.vo.TemplateDeleteResultVO;
import com.pip.studio.module.material.model.vo.TemplateImportResultVO;
import com.pip.studio.module.material.model.vo.TemplateLibraryVO;
import com.pip.studio.module.material.service.TemplateService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 模板库接口，负责模板列表、组件包和模板预览读取。
 */
@Tag(name = "模板库", description = "模板列表、组件包和模板预览接口")
@RestController
@RequestMapping("/material")
@RequiredArgsConstructor
public class TemplateController {

    private final TemplateService templateService;
    private final UserService userService;
    private final WorkspaceContextService workspaceContextService;

    /**
     * 查询模板库数据。
     *
     * @param workspaceId 显式空间；旧入口省略时沿用当前空间
     * @param session 当前 HTTP 会话
     * @return 模板库响应
     */
    @Operation(summary = "查询模板库数据")
    @GetMapping("/template/list")
    public BaseResult<TemplateLibraryVO> templateLibrary(@RequestParam(required = false) Long workspaceId, HttpSession session) {
        return BaseResultFactory.creatSuccessResult(templateService.templateLibrary(
                workspaceId == null ? requireContext() : workspaceContextService.resolveCurrent(workspaceId, "web"),
                requireUser(session).userId()));
    }

    /**
     * 查询模板组件包。
     *
     * @param key     模板 key
     * @param workspaceId 显式空间；成员权限在上下文解析时核实
     * @param session 当前 HTTP 会话
     * @return 模板组件包响应
     */
    @Operation(summary = "查询模板组件包")
    @GetMapping("/template/assetPack")
    public BaseResult<TemplateAssetPackVO> templateAssetPack(@RequestParam(name = "key", required = false) String key,
            @RequestParam(required = false) Long workspaceId, HttpSession session) {
        requireUser(session);
        try {
            return BaseResultFactory.creatSuccessResult(templateService.templateAssetPack(
                    workspaceContextService.resolveCurrent(workspaceId, "web").getWorkspaceId(), key));
        } catch (IllegalArgumentException ex) {
            return templateActionError(Code.PARAM_VERIFY_FAILED);
        }
    }

    /**
     * 删除用户学习模板。
     *
     * @param session 当前 HTTP 会话
     * @return 删除结果和刷新后的模板库数据
     */
    @Operation(summary = "删除用户学习模板")
    @PostMapping("/template/deleteLearned")
    public BaseResult<TemplateDeleteResultVO> deleteLearnedStyle(@RequestParam("styleId") Long styleId, HttpSession session) {
        TemplateDeleteResultVO result = templateService.deleteLearnedStyle(requireContext(), requireUser(session).userId(), styleId);
        if (Boolean.TRUE.equals(result.getDeleted())) {
            return BaseResultFactory.creatSuccessResult(result);
        }
        String message = result.getMessage();
        throw new BusinessException(Code.STATUS_ERROR);
    }

    /**
     * 上传模板文件并提取模板组件包。
     *
     * @param form    模板文件导入请求
     * @param session 当前 HTTP 会话
     * @return 导入结果和刷新后的模板库数据
     */
    @Operation(summary = "上传模板文件")
    @PostMapping(value = "/template/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BaseResult<TemplateImportResultVO> importTemplateFile(
            @ModelAttribute @Valid TemplateImportFileForm form,
            HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        try {
            return BaseResultFactory.creatSuccessResult(templateService.importTemplateFile(requireContext(), user.userId(), form));
        } catch (IllegalArgumentException ex) {
            return templateActionError(Code.PARAM_VERIFY_FAILED);
        }
    }

    /**
     * 抓取模板链接并提取模板组件包。
     *
     * @param form    链接导入请求
     * @param session 当前 HTTP 会话
     * @return 导入结果和刷新后的模板库数据
     */
    @Operation(summary = "导入链接模板")
    @PostMapping("/template/import")
    public BaseResult<TemplateImportResultVO> importTemplateUrl(@RequestBody @Valid TemplateImportUrlForm form, HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        try {
            return BaseResultFactory.creatSuccessResult(templateService.importTemplateUrl(requireContext(), user.userId(), form));
        } catch (IllegalArgumentException ex) {
            return templateActionError(Code.PARAM_VERIFY_FAILED);
        }
    }

    /**
     * 重建模板组件包索引。
     *
     * @param form    重建请求
     * @param session 当前 HTTP 会话
     * @return 重建结果和刷新后的模板库数据
     */
    @Operation(summary = "重建模板组件包")
    @PostMapping("/template/rebuild")
    public BaseResult<TemplateImportResultVO> rebuildTemplateAssets(@RequestBody(required = false) TemplateAssetRebuildForm form, HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        if (!"admin".equalsIgnoreCase(user.role())) {
            return templateActionError(Code.ACCESS_DENIED);
        }
        try {
            return BaseResultFactory.creatSuccessResult(templateService.rebuildTemplateAssets(requireContext(), user.userId(), form));
        } catch (IllegalArgumentException ex) {
            return templateActionError(Code.PARAM_VERIFY_FAILED);
        }
    }

    /**
     * 返回模板预览 HTML。
     *
     * @param kind    预览类型
     * @param key     预览 key
     * @param session 当前 HTTP 会话
     * @return HTML 预览响应
     */
    @Operation(summary = "返回模板预览 HTML")
    @GetMapping(value = "/template/preview", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> templatePreview(
            @RequestParam(name = "kind", required = false) String kind,
            @RequestParam(name = "key", required = false) String key,
            HttpSession session
    ) {
        try {
            return ResponseEntity.ok()
                    .contentType(MediaType.TEXT_HTML)
                    .body(templateService.templatePreviewDoc(requireContext(), kind, key));
        } catch (Exception ex) {
            return ResponseEntity.ok()
                    .contentType(MediaType.TEXT_HTML)
                    .body(templateService.templatePreviewFallback(Code.RESOURCE_NOT_FOUND.getMessage()));
        }
    }

    private CurrentUserIdentity requireUser(HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        return user;
    }

    private WorkspaceRequestContext requireContext() {
        WorkspaceRequestContext context = workspaceContextService.resolveCurrent("web");
        return context;
    }

    /**
     * 构造模板动作失败响应。
     *
     * @param code    业务错误码
     * @return 失败响应
     */
    private <T> BaseResult<T> templateActionError(Code code) {
        throw new BusinessException(code);
    }
}
