package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 用户网页转 RSS 预览和创建请求。
 */
@Data
@Schema(name = "InspirationHtmlSubscriptionForm", description = "网页转 RSS 配方")
@lombok.EqualsAndHashCode(callSuper = true)
public class InspirationHtmlSubscriptionForm extends InspirationSubscriptionSettingsForm {

    @Schema(description = "公开列表页地址")
    private String url;

    @Schema(description = "频道名称，可为空")
    private String name;

    @Schema(description = "灵感类型：article、social、image、audio、video")
    private String inspirationType = "article";

    @Schema(description = "条目容器 CSS selector；为空时由系统自动建议")
    private String itemSelector;

    @Schema(description = "标题 CSS selector；为空时自动建议")
    private String titleSelector;
    private String titleAttribute;

    @Schema(description = "链接 CSS selector；为空时自动建议")
    private String linkSelector;

    @Schema(description = "链接属性，默认 href")
    private String linkAttribute = "href";

    @Schema(description = "摘要 CSS selector，可为空")
    private String summarySelector;
    private String summaryAttribute;
    private String contentSelector;
    private String encoding;

    @Schema(description = "发布时间 CSS selector，可为空")
    private String publishedTimeSelector;

    @Schema(description = "发布时间属性；为空时读取文本")
    private String publishedTimeAttribute;

    @Schema(description = "图片 CSS selector，可为空")
    private String imageSelector;

    @Schema(description = "图片属性；为空时由图片解析器识别")
    private String imageAttribute;
}
