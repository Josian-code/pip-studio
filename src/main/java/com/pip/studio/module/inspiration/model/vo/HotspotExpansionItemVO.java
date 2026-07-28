package com.pip.studio.module.inspiration.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 热点拓展选题包。
 */
@Value
@Builder
@Schema(name = "HotspotExpansionItemVO", description = "热点拓展选题包")
public class HotspotExpansionItemVO {

    @Schema(description = "选题包 ID")
    Long id;

    @Schema(description = "临时 session 选题包 ID；未固化前使用")
    Long sessionItemId;

    @Schema(description = "选题标题")
    String topicTitle;

    @Schema(description = "角度类型")
    String angleType;

    @Schema(description = "推荐平台 key")
    String recommendedPlatformKey;

    @Schema(description = "内容形式")
    String contentForm;

    @Schema(description = "目标受众")
    String targetAudience;

    @Schema(description = "核心观点")
    String coreViewpoint;

    @Schema(description = "大纲")
    List<String> outline;

    @Schema(description = "引用参考")
    JsonNode reference;

    @Schema(description = "风险提示")
    List<String> riskTips;

    @Schema(description = "选题引用参数")
    HotspotExpansionCreatePayloadVO createPayload;

    @Schema(description = "排序权重")
    Integer sortWeight;

    @Schema(description = "是否已选择")
    Boolean selected;
}
