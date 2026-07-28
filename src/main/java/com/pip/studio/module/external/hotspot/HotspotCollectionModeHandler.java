package com.pip.studio.module.external.hotspot;

import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;

/**
 * 热点采集协议 SPI。每种外部采集模式独立声明可执行性并完成抓取。
 */
public interface HotspotCollectionModeHandler {

    /**
     * 处理器负责的标准采集模式。
     */
    String collectMode();

    /**
     * 当前渠道配置是否具备该模式所需的可执行入口。
     */
    boolean hasExecutableEndpoint(HotspotFetchChannelDTO channel);

    /**
     * 执行协议抓取并返回外部层标准结果。
     *
     * @param limit 条目数上限；小于等于 0 表示完整保留当前响应及渠道明确配置的分页范围
     */
    HotspotFetchResult fetch(HotspotFetchChannelDTO channel, int limit);
}
