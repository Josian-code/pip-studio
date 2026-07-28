package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 文章小节重写请求。
 */
@Data
@Schema(name = "ArticleSectionRegenerateForm", description = "文章小节重写请求")
public class ArticleSectionRegenerateForm {

    @Schema(description = "小节标题")
    private String sectionHeading;

    @Schema(description = "额外重写要求")
    private String instruction;
}
