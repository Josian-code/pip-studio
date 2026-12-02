package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 网页转 RSS 预览结果。
 */
@Value
@Builder
@Schema(name = "InspirationHtmlSubscriptionPreviewVO", description = "网页转 RSS 预览结果")
public class InspirationHtmlSubscriptionPreviewVO {

    String normalizedUrl;
    String feedUrl;
    String suggestedName;
    String itemSelector;
    String titleSelector;
    String titleAttribute;
    String linkSelector;
    String linkAttribute;
    String summarySelector;
    String summaryAttribute;
    String contentSelector;
    String encoding;
    String publishedTimeSelector;
    String publishedTimeAttribute;
    String imageSelector;
    String imageAttribute;
    Integer sampleCount;

    @Builder.Default
    List<InspirationSourceSampleVO> samples = List.of();
}
