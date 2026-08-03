package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

/**
 * 资讯选题后台渠道结构聚合行。
 */
@Data
public class InspirationAdminOverviewBreakdownRow {

    private String dimension;
    private String segment;
    private Long channelCount;
}
