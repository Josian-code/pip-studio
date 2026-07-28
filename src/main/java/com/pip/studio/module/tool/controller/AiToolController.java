package com.pip.studio.module.tool.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.tool.model.vo.AiToolCatalogVO;
import com.pip.studio.module.tool.service.AiToolCatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 工具目录接口。
 */
@Tag(name = "AI 工具目录", description = "AI 工具分类、菜单和工具卡片接口")
@RestController
@RequestMapping("/ai/tools")
@RequiredArgsConstructor
public class AiToolController {

    private final AiToolCatalogService aiToolCatalogService;

    /**
     * 查询 AI 工具目录。
     *
     * @return AI 工具目录响应
     */
    @Operation(summary = "查询 AI 工具目录")
    @GetMapping("/catalog")
    public BaseResult<AiToolCatalogVO> catalog() {
        return BaseResultFactory.creatSuccessResult(aiToolCatalogService.getCatalog());
    }
}
