package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * OPML 预览确认和异步导入请求。
 */
@Data
@Schema(name = "InspirationOpmlImportForm", description = "OPML 预览确认和异步导入请求")
public class InspirationOpmlImportForm {

    @Schema(description = "OPML 预览令牌")
    private String previewToken;

    @Schema(description = "选中的预览条目 key，至少选择一个")
    private List<String> selectedKeys = List.of();

    @Schema(description = "统一导入到的灵感类型：article、social、image、audio、video")
    private String inspirationType = "article";
    private java.util.Map<String, String> typeOverrides = java.util.Map.of();
}
