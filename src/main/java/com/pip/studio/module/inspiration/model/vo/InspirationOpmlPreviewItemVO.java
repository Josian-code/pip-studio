package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * OPML 预览条目。
 */
@Value
@Builder
@Schema(name = "InspirationOpmlPreviewItemVO", description = "OPML 预览条目")
public class InspirationOpmlPreviewItemVO {

    String itemKey;
    String folderPath;
    String title;
    String feedUrl;
    String homeUrl;
    String status;
    String reason;
    String inspirationType;
    Long existingChannelId;
}
