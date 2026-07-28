package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 热点拓展选题引用参数。
 */
@Value
@Builder
@Schema(name = "HotspotExpansionCreatePayloadVO", description = "热点拓展选题引用参数")
public class HotspotExpansionCreatePayloadVO {

    @Schema(description = "来源类型，固定为 hotspot_expansion")
    String sourceType;

    @Schema(description = "热点条目 ID")
    Long hotspotItemId;

    @Schema(description = "建议标题")
    String title;

    @Schema(description = "内容形式")
    String contentForm;

    @Schema(description = "大纲")
    List<String> outline;

    @Schema(description = "核心观点")
    String coreViewpoint;

    @Schema(description = "引用链接")
    List<String> referenceLinks;

    @Schema(description = "风险提示")
    List<String> riskTips;

    @Schema(description = "目标账号 ID")
    Long targetAccountId;

    @Schema(description = "目标平台 key")
    String targetPlatformKey;
}
