package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 文章生成任务提交响应。
 */
@Value
@Builder
@Schema(name = "ArticleGenerationTaskVO", description = "文章生成任务提交响应")
public class ArticleGenerationTaskVO {

    Boolean ok;
    Long taskId;
    Long commandId;
    String message;
}
