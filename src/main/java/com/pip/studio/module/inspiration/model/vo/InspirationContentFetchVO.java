package com.pip.studio.module.inspiration.model.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 订阅原文补齐提交结果。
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
