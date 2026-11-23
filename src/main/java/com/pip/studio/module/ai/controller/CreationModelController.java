package com.pip.studio.module.ai.controller;

import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.ai.model.form.ModelSelectionPreviewForm;
import com.pip.studio.module.ai.model.vo.ModelSelectionPreviewVO;
import com.pip.studio.module.ai.service.CreationModelSelectionService;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 新创作的显式模型来源预检，不创建任务、不调用模型。 */
@RestController
@RequestMapping("/ai")
@RequiredArgsConstructor
@Tag(name = "创作模型选择")
public class CreationModelController {
    private final WorkspaceContextService contextService;
    private final CreationModelSelectionService selectionService;

    /** 只读候选使用数据库 ID，避免把旧 Profile 业务键误当成新创作配置引用。 */
    @GetMapping("/creationModel/workspaceProfiles")
    @Operation(summary = "分页查询创作可选的自带模型配置")
    public BaseResult<PageResponseVO<ModelSelectionPreviewVO>> workspaceProfiles(
            @RequestParam Long workspaceId, @RequestParam CreationModelRoleEnum role,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int pageSize,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        var result = selectionService.workspaceProfiles(contextService.resolveCurrent(workspaceId, "web"),
                role, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(ModelSelectionPreviewVO::from).toList(), result.getTotalCount()));
    }

    /** 按设置中的角色默认读取当前空间配置，不向创作页返回凭据。 */
    @GetMapping("/creationModel/workspaceDefault")
    @Operation(summary = "读取用户配置的默认创作模型")
    public BaseResult<ModelSelectionPreviewVO> workspaceDefault(@RequestParam Long workspaceId,
            @RequestParam CreationModelRoleEnum role, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        var context = contextService.resolveCurrent(workspaceId, "web");
        var personal = selectionService.workspaceDefault(context, role);
        if (personal.configurationId() == null) return BaseResultFactory.creatSuccessResult(ModelSelectionPreviewVO.from(selectionService.preview(context, role, null, null)));
        return BaseResultFactory.creatSuccessResult(ModelSelectionPreviewVO.from(personal));
    }

    /** 查询时显式空间，普通用户不获得托管秘密或端点内容。 */
    @PostMapping("/creationModel/preview")
    @Operation(summary = "预检创作模型本地配置")
    public BaseResult<ModelSelectionPreviewVO> preview(@RequestBody @Valid ModelSelectionPreviewForm form,
                                                       HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        var context = contextService.resolveCurrent(form.workspaceId(), "web");
        return BaseResultFactory.creatSuccessResult(ModelSelectionPreviewVO.from(
                selectionService.preview(context, form.role(), form.source(), form.workspaceProfileId())));
    }
}
