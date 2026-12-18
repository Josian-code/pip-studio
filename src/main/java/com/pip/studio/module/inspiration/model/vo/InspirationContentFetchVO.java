package com.pip.studio.module.inspiration.model.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 订阅Feed 内容状态。
 */
@Value
@Builder
public class InspirationContentFetchVO {

    Long itemId;
    Long jobId;
    String contentStatus;
    Boolean existingContent;
    Boolean reusedJob;
    Integer retryAfterSeconds;
}
