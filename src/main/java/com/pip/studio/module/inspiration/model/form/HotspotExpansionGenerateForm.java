package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 热点个性化拓展生成请求。
 */
@Data
@Schema(name = "HotspotExpansionGenerateForm", description = "热点个性化拓展生成请求")
public class HotspotExpansionGenerateForm {

    @Schema(description = "热点条目 ID，内部轻量索引 ID")
    private Long itemId;

    @Schema(description = "热点稳定 key")
    private String hotspotKey;

    @Schema(description = "渠道 key")
    private String channelKey;

    @Schema(description = "原文 URL")
    private String url;

    @Schema(description = "目标平台账号 ID，可为空")
    private Long targetAccountId;

    @Schema(description = "目标平台 key，可为空")
    private String targetPlatformKey;

    @Schema(description = "期望内容形式，例如图文、短视频脚本、长文、清单、观点")
    private String contentForm;

    @Schema(description = "生成选题数量，默认 6，最大 12")
    private Integer angleCount;

    @Schema(description = "是否强制重新生成")
    private Boolean force;
}
