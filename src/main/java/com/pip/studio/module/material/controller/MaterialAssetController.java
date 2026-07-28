package com.pip.studio.module.material.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.material.model.vo.FilePreviewVO;
import com.pip.studio.module.material.model.vo.MaterialAssetVO;
import com.pip.studio.module.material.service.MediaAssetService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 素材资产接口。
 */
@Tag(name = "素材资产", description = "素材上传、详情和资源读取接口")
@RestController
@RequestMapping("/material")
@RequiredArgsConstructor
public class MaterialAssetController {

    private final WorkspaceContextService workspaceContextService;
    private final MediaAssetService mediaAssetService;

    /**
     * 上传素材资产。
     *
     * @param file 上传文件
     * @return 素材资产响应
     */
    @Operation(summary = "上传素材资产")
    @PostMapping(value = "/asset/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BaseResult<MaterialAssetVO> uploadMaterialAsset(@RequestParam("file") MultipartFile file) {
        return BaseResultFactory.creatSuccessResult(mediaAssetService.uploadMaterialAsset(context(), file));
    }

    /**
     * 查询素材资产详情。
     *
     * @param materialAssetId 素材资产 ID
     * @return 素材资产响应
     */
    @Operation(summary = "查询素材资产详情")
    @GetMapping("/asset/detail")
    public BaseResult<MaterialAssetVO> materialAssetDetail(@RequestParam("materialAssetId") Long materialAssetId) {
        return BaseResultFactory.creatSuccessResult(mediaAssetService.materialAssetDetail(context(), materialAssetId));
    }

    /**
     * 获取素材文件预览地址。
     *
     * @param materialAssetId 素材资产 ID
     * @return 素材文件预览地址
     */
    @Operation(summary = "素材文件预览")
    @GetMapping("/asset/viewFile")
    public BaseResult<FilePreviewVO> viewMaterialAssetFile(@RequestParam("materialAssetId") Long materialAssetId) {
        return BaseResultFactory.creatSuccessResult(mediaAssetService.previewMaterialAsset(context(), materialAssetId));
    }

    private WorkspaceRequestContext context() {
        WorkspaceRequestContext context = workspaceContextService.resolveCurrent("web");
        return context;
    }
}
