package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

/**
 * RSS 发现订阅类型统计行。
 */
@Data
public class InspirationDiscoveryCategoryRow {

    private String typeKey;
    private String typeLabel;
    private Long platformCount;
}
