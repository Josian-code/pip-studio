package com.pip.studio.module.ai.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.ai.model.form.ModelCatalogFetchForm;
import com.pip.studio.module.ai.model.form.ModelConnectionTestForm;
import com.pip.studio.module.ai.model.form.ModelProfileSaveForm;
import com.pip.studio.module.ai.model.vo.ModelCatalogItemVO;
import com.pip.studio.module.ai.model.vo.ModelConnectionTestVO;
import com.pip.studio.module.ai.model.vo.ModelProfileItemVO;
import com.pip.studio.module.ai.model.vo.ModelProfileListVO;
import com.pip.studio.module.ai.model.vo.ModelProfileSaveVO;
import com.pip.studio.module.ai.service.ModelCatalogFetchService;
import com.pip.studio.module.ai.service.ModelConnectionTestService;
import com.pip.studio.module.ai.service.ModelProfileService;
import com.pip.studio.module.ai.service.LocalModelNetwork;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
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

import java.util.List;

/**
 * 模型配置接口。
 */
@Tag(name = "模型配置", description = "模型配置和连通性测试接口")
@RestController
@RequestMapping("/ai")
@RequiredArgsConstructor
public class ModelController {

    private final LocalModelNetwork network;
    private final WorkspaceContextService contexts;
    private final ModelCatalogFetchService modelCatalogFetchService;
    private final ModelConnectionTestService modelConnectionTestService;
    private final ModelProfileService modelProfileService;

    /**
     * 查询模型配置列表。
     *
     * @param workspaceId 工作空间 ID，当前 MVP 由后端登录态兜底解析
     * @return 模型配置列表
     */
    @Operation(summary = "查询模型配置列表")
    @GetMapping("/modelProfile/list")
    public BaseResult<ModelProfileListVO> listModelProfiles(@RequestParam(name = "workspaceId", required = false) Long workspaceId) {
        return BaseResultFactory.creatSuccessResult(modelProfileService.listProfiles(workspaceId));
    }

    /**
     * 查询模型配置编辑详情。
     *
     * @param type        模型配置类型：llm 或 image
     * @param profileId   模型配置 ID
     * @param workspaceId 工作空间 ID，当前 MVP 由后端登录态兜底解析
     * @return 模型配置编辑详情
     */
    @Operation(summary = "查询模型配置编辑详情")
    @GetMapping("/modelProfile/detail")
    public BaseResult<ModelProfileItemVO> getModelProfileDetail(
            @RequestParam(name = "type") String type,
            @RequestParam(name = "profileId") String profileId,
            @RequestParam(name = "workspaceId", required = false) Long workspaceId
    ) {
        return BaseResultFactory.creatSuccessResult(modelProfileService.getProfileForEdit(workspaceId, type, profileId));
    }

    /**
     * 测试文本模型连通性。
     *
     * @param request 测试请求
     * @return 模型连通测试响应
     */
    @Operation(summary = "测试文本模型连通性")
    @PostMapping("/modelProfile/test")
    public BaseResult<ModelConnectionTestVO> testModelConnection(@RequestBody(required = false) @Valid ModelConnectionTestForm request) {
        var context = modelProfileService.managementContext(request == null ? null : request.getWorkspaceId());
        ModelConnectionTestVO result = network.call(context, () -> modelConnectionTestService.testTextModelConnection(context, request));
        if (!Boolean.TRUE.equals(result.getOk())) {
            return BaseResultFactory.produceResult(
                    Code.TEXT_MODEL_REQUEST_FAILED.getCode(),
                    modelConnectionFailureMessage(result),
                    result
            );
        }
        return BaseResultFactory.creatSuccessResult(result);
    }

    /**
     * 查询第三方模型列表。
     *
     * @param request 模型列表请求
     * @return 可选模型列表
     */
    @Operation(summary = "查询第三方模型列表")
    @PostMapping("/modelProfile/models")
    public BaseResult<List<ModelCatalogItemVO>> fetchModelCatalog(@RequestBody(required = false) @Valid ModelCatalogFetchForm request) {
        var context = contexts.resolveCurrent(request == null ? null : request.getWorkspaceId(),"ai");
        return BaseResultFactory.creatSuccessResult(request == null || request.getWorkspaceId() == null
                ? modelCatalogFetchService.fetchModels(request)
                : network.call(context, () -> modelCatalogFetchService.fetchModels(request)));
    }

    /**
     * 保存当前用户模型配置。
     *
     * @param request 保存请求
     * @return 保存结果
     */
    @Operation(summary = "保存当前用户模型配置")
    @PostMapping("/modelProfile/save")
    public BaseResult<ModelProfileSaveVO> saveModelProfiles(@RequestBody(required = false) @Valid ModelProfileSaveForm request) {
        return BaseResultFactory.creatSuccessResult(modelProfileService.saveProfiles(request));
    }

    private String modelConnectionFailureMessage(ModelConnectionTestVO result) {
        String providerResponse = text(result == null ? "" : result.getProviderResponse());
        if (!providerResponse.isBlank()) {
            return providerResponse;
        }
        String message = text(result == null ? "" : result.getMessage());
        return message.isBlank() ? Code.TEXT_MODEL_REQUEST_FAILED.getMessage() : message;
    }

    private String text(String value) {
        return value == null ? "" : value.trim();
    }
}
