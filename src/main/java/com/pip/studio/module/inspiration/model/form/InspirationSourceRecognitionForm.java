package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 用户新增 RSS 来源识别请求。
 */
@Data
@Schema(name = "InspirationSourceRecognitionForm", description = "RSS、网站或模板地址识别请求")
public class InspirationSourceRecognitionForm {

    @Schema(description = "RSS、Atom、JSON Feed 或普通网站地址")
    private String url;

    @Schema(description = "订阅名称，可为空")
    private String name;

    @Schema(description = "灵感类型：article、social、image、audio、video")
    private String inspirationType = "article";
}
