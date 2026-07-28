package com.pip.studio.module.operation.model.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 选题评分响应。
 */
@Value
@Builder
@Schema(name = "TopicScoreVO", description = "选题评分响应")
public class TopicScoreVO {

    Long topicScoreId;
    Long workspaceId;
    Long topicIdeaId;
    String scoreType;
    BigDecimal scoreValue;
    String scoreJson;
    String evidenceJson;
    String status;
    String traceId;
    String metaJson;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    LocalDateTime updateTime;
}
