package com.pip.studio.module.material.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.material.model.form.MaterialSourceParseForm;
import com.pip.studio.module.material.model.vo.MaterialSourceParseVO;
import com.pip.studio.module.material.service.MaterialCreationReferenceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 创作资料受控解析接口。
 */
@Tag(name = "创作资料解析", description = "PDF、Office、图片 OCR、音视频元数据和可选转写")
@RestController
@RequestMapping("/material/source")
@RequiredArgsConstructor
public class MaterialSourceController {

    private final WorkspaceContextService workspaceContextService;
    private final MaterialCreationReferenceService referenceService;

    /**
     * 解析当前 Workspace 已登记或已上传的资料。
     *
     * @param form 资料引用和可选解析能力请求
     * @return 不含对象 Key 或公开 URL 的解析证据
     */
    @Operation(summary = "解析创作资料",
            description = "服务端重新核验 Workspace、对象 Key、真实字节和格式；不接受任意外链，不伪造 OCR 或转写结果")
    @PostMapping("/parse")
    public BaseResult<MaterialSourceParseVO> parse(@Valid @RequestBody MaterialSourceParseForm form) {
        if (form.workspaceId() == null || form.workspaceId() <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        WorkspaceRequestContext context = workspaceContextService.resolveCurrent(form.workspaceId(), "web");
        var source = referenceService.capture(
                context,
                form.assetId(),
                form.uploadKey(),
                Boolean.TRUE.equals(form.requestOcr()),
                Boolean.TRUE.equals(form.requestTranscript())
        );
        return BaseResultFactory.creatSuccessResult(MaterialSourceParseVO.from(source));
    }
}
