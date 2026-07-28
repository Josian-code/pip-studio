package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 热点行业人工修正更新请求。
 */
@Value
@Builder
public class HotspotItemIndustryCorrectionUpdate {

    List<String> industryKeys;

    Long operatorUserId;
}
