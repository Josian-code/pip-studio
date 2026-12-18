package com.pip.studio.module.inspiration.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 批量预览时冻结的渠道目标及版本。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class InspirationAdminBatchTarget {

    private Long channelId;
    private String channelKey;
    private Long version;
    private String recoveryAction;
}
