package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 用户新增 RSS 来源识别结果。
 */
@Value
@Builder
@Schema(name = "InspirationSourceRecognitionVO", description = "RSSHub 路由识别结果")
public class InspirationSourceRecognitionVO {

    String status;
    @Builder.Default
    List<String> feedChoices = List.of();
    String normalizedUrl;
    String suggestedName;
    Integer sampleCount;
    String message;
    String description;
    String homeUrl;
    String iconUrl;
    String recommendedType;
    @Builder.Default
    List<InspirationSourceSampleVO> samples = List.of();
}
