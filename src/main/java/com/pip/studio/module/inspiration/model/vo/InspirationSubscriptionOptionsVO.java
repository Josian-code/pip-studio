package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 前台新增来源需要的最小公开配置，不暴露管理台参数和凭据。 */
public record InspirationSubscriptionOptionsVO(
        @Schema(description = "是否允许前台通过RSSHub 地址、模板及 OPML 新增渠道") boolean sourceCreationEnabled,
        @Schema(description = "是否允许前台 OPML 导入，已合并新增总开关") boolean opmlImportEnabled,
        @Schema(description = "单次 OPML 来源上限，1 至 5000") int opmlMaxFeeds,
        @Schema(description = "部署环境已声明 RSSHub 允许网页转换") boolean webTransformEnabled
) {
}
