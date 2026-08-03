package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

/**
 * 资讯选题后台渠道结构分项。
 */
@Value
@Builder
public class InspirationAdminOverviewBreakdownVO {

    String dimension;
    String segment;
    Long channelCount;
}
