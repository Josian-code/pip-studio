package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 热点失败证据离线回放结果。
 */
@Value
@Builder
public class HotspotFailureReplayDTO {

    Long collectRecordId;

    String channelKey;

    String collectMode;

    String parserVersion;

    Boolean success;

    Integer itemCount;

    List<String> sampleTitles;

    String diagnosticJson;

    Integer errorCode;

    String errorMessage;

    Boolean networkAccessed;
}
