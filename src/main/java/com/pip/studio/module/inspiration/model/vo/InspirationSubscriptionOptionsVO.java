package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/** 前台新增来源需要的最小公开配置，不暴露管理台参数和凭据。 */
public record InspirationSubscriptionOptionsVO(
        @Schema(description = "是否允许前台通过地址、模板、网页及 OPML 新增渠道") boolean sourceCreationEnabled,
        @Schema(description = "是否允许前台 OPML 导入，已合并新增总开关") boolean opmlImportEnabled,
        @Schema(description = "是否允许用户网页转 RSS") boolean htmlToRssEnabled,
        @Schema(description = "单次 OPML 来源上限，1 至 5000") int opmlMaxFeeds
) {
}
