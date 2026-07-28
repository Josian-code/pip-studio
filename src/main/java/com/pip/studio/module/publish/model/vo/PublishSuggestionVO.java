package com.pip.studio.module.publish.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 发布建议响应。
 */
@Value
@Builder
@Schema(name = "PublishSuggestionVO", description = "发布建议响应")
public class PublishSuggestionVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "标题候选")
    List<String> titleCandidates;

    @Schema(description = "发布摘要")
    String summary;

    @Schema(description = "提示文案")
    String message;
}
