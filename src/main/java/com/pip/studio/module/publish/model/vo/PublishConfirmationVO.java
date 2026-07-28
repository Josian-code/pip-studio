package com.pip.studio.module.publish.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 发布确认页响应。
 */
@Value
@Builder
@Schema(name = "PublishConfirmationVO", description = "发布确认页响应")
public class PublishConfirmationVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "会话摘要")
    JsonNode session;

    @Schema(description = "当前账号")
    JsonNode account;

    @Schema(description = "内容摘要")
    JsonNode article;

    @Schema(description = "发布前置条件")
    JsonNode publishRequirements;

    @Schema(description = "预览 HTML")
    String previewDoc;

    @Schema(description = "封面访问地址")
    String coverUrl;

    @Schema(description = "标题候选")
    List<String> titleCandidates;

    @Schema(description = "发布包摘要")
    JsonNode publishPackage;

    @Schema(description = "提示文案")
    String message;
}
