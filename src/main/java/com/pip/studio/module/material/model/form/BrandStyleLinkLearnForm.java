package com.pip.studio.module.material.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 链接风格学习请求。
 */
@Data
@Schema(name = "BrandStyleLinkLearnForm", description = "链接风格学习请求")
public class BrandStyleLinkLearnForm {

    @Schema(description = "风格名称")
    private String name;

    @Schema(description = "风格来源链接")
    private String sourceUrl;
}
