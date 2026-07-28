package com.pip.studio.module.material.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.material.model.form.BrandStyleLinkLearnForm;
import com.pip.studio.module.material.model.vo.BrandStyleLinkLearnVO;
import com.pip.studio.module.material.service.BrandStyleService;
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
 * 品牌风格接口。
 */
@Tag(name = "品牌风格", description = "品牌风格学习和管理接口")
@RestController
@RequestMapping("/material")
@RequiredArgsConstructor
public class BrandStyleController {

    private final WorkspaceContextService workspaceContextService;
    private final BrandStyleService brandStyleService;

    /**
     * 从链接学习品牌风格。
     *
     * @param request 链接风格学习请求
     * @return 链接风格学习结果
     */
    @Operation(summary = "从链接学习品牌风格")
    @PostMapping("/style/link")
    public BaseResult<BrandStyleLinkLearnVO> learnStyleLink(@RequestBody(required = false) @Valid BrandStyleLinkLearnForm request) {
        return BaseResultFactory.creatSuccessResult(brandStyleService.learnStyleLink(requireContext(), request));
    }

    private WorkspaceRequestContext requireContext() {
        WorkspaceRequestContext context = workspaceContextService.resolveCurrent("web");
        return context;
    }
}
