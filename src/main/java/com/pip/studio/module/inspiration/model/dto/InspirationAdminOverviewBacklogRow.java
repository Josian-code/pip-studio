package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

/**
 * 资讯选题后台当前采集积压聚合行。
 */
@Data
public class InspirationAdminOverviewBacklogRow {

    private Long currentBacklogCount;
    private Long overdueBacklogCount;
}
