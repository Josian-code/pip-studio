package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.util.List;

/**
 * 热点行业人工修正结果。
 */
@Value
@Builder
public class HotspotItemIndustryCorrectionDTO {

    Long itemId;

    List<Industry> industries;

    /**
     * 热点行业分类结果。
     */
    @Value
    @Builder
    public static class Industry {

        String key;

        String label;

        BigDecimal confidence;

        String evidence;

        String classifierVersion;

        String classifiedBy;

        Boolean manualCorrected;
    }
}
