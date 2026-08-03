package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

/**
 * 灵感资讯后台批量治理影响统计行。
 */
@Data
public class InspirationAdminBatchImpactRow {

    private Long affectedSubscriptionCount;
    private Long affectedWorkspaceCount;
}
